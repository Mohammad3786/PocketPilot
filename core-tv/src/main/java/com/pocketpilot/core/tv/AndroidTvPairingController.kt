package com.pocketpilot.core.tv

import com.pocketpilot.core.data.security.DeviceKeyStore
import com.pocketpilot.core.tv.protocol.AndroidTvProtocol
import com.pocketpilot.core.tv.protocol.PairingSecret
import com.pocketpilot.core.tv.protocol.ParsedPairingMessage
import com.pocketpilot.core.tv.protocol.ProtoFormatException
import com.pocketpilot.core.tv.protocol.ProtoWire
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket

/**
 * Android TV Remote v2 ("Polo") TLS pairing controller on port 6467.
 *
 * Security invariants:
 * - Client private key stays exclusively in Android Keystore via [DeviceKeyStore].
 * - Pairing codes and derived secrets are never logged or included in error messages.
 * - TV TLS certificate SHA-256 fingerprint is pinned only after `PairingSecretAck(STATUS_OK)`.
 */
@Singleton
class AndroidTvPairingController @Inject constructor(
    private val deviceKeyStore: DeviceKeyStore,
    private val tlsFactory: AndroidTvTlsFactory,
) : TvPairingController {

    private class PairingSession(
        val generation: Long,
        val tv: DiscoveredTv,
        val socket: SSLSocket,
        val input: InputStream,
        val output: OutputStream,
        val clientCertificate: X509Certificate,
        val serverCertificate: X509Certificate,
    ) {
        fun closeQuietly() {
            try {
                socket.close()
            } catch (_: IOException) {
            }
        }
    }

    private val mutex = Mutex()
    private val generationCounter = AtomicLong(0L)
    private val activeSession = AtomicReference<PairingSession?>(null)
    private val pendingSocket = AtomicReference<SSLSocket?>(null)

    private val _pairingState = MutableStateFlow<TvPairingState>(TvPairingState.Idle)
    override val pairingState: StateFlow<TvPairingState> = _pairingState.asStateFlow()

    override suspend fun beginPairing(tv: DiscoveredTv): Result<Unit> = withContext(Dispatchers.IO) {
        val myGeneration = generationCounter.incrementAndGet()
        closeCurrentResources()

        val cleanHost = tv.host.trim()
        if (cleanHost.isEmpty()) {
            return@withContext fail(
                myGeneration,
                "This TV doesn't have a valid network address.",
                "Rescan for TVs on your Wi-Fi or enter the TV's IP address manually.",
            )
        }

        _pairingState.value = TvPairingState.Connecting(tv.name)

        mutex.withLock {
            if (isCancelled(myGeneration)) {
                return@withContext Result.failure(CancellationException("Pairing cancelled."))
            }

            val clientCert = deviceKeyStore.getOrCreateClientCertificate(
                AndroidTvTlsFactory.CLIENT_CERT_ALIAS,
            )
            if (clientCert == null) {
                return@withContext fail(
                    myGeneration,
                    "Couldn't create a secure pairing certificate on this phone.",
                    "Restart the app and try pairing again. If the issue persists, check that your device screen lock is enabled.",
                )
            }

            val capturedServerCert = AtomicReference<X509Certificate?>(null)
            val sslContext = tlsFactory.createSslContext(
                clientAlias = AndroidTvTlsFactory.CLIENT_CERT_ALIAS,
                expectedFingerprint = null,
                onServerCertificate = { cert -> capturedServerCert.set(cert) },
            ).getOrElse { error ->
                return@withContext fail(
                    myGeneration,
                    error.message ?: "Couldn't initialize secure pairing on this phone.",
                    "Restart PocketPilot and try again.",
                )
            }

            val socket = try {
                (sslContext.socketFactory.createSocket() as SSLSocket).also { s ->
                    pendingSocket.set(s)
                    s.connect(
                        InetSocketAddress(cleanHost, AndroidTvProtocol.PAIRING_PORT),
                        CONNECT_TIMEOUT_MS,
                    )
                    s.soTimeout = HANDSHAKE_READ_TIMEOUT_MS
                    s.startHandshake()
                }
            } catch (e: CancellationException) {
                closePendingSocket()
                throw e
            } catch (e: Throwable) {
                closePendingSocket()
                if (isCancelled(myGeneration)) {
                    return@withContext Result.failure(CancellationException("Pairing cancelled."))
                }
                val (reason, nextStep) = describePairingError(e)
                return@withContext fail(myGeneration, reason, nextStep, e)
            } finally {
                pendingSocket.set(null)
            }

            val serverCert = capturedServerCert.get()
                ?: (socket.session.peerCertificates.firstOrNull() as? X509Certificate)
            if (serverCert == null) {
                closeQuietly(socket)
                return@withContext fail(
                    myGeneration,
                    "The TV didn't share a security certificate during pairing.",
                    "Restart the TV and try pairing again.",
                )
            }

            val input = BufferedInputStream(socket.inputStream)
            val output = BufferedOutputStream(socket.outputStream)
            val session = PairingSession(
                generation = myGeneration,
                tv = tv.copy(host = cleanHost),
                socket = socket,
                input = input,
                output = output,
                clientCertificate = clientCert,
                serverCertificate = serverCert,
            )

            try {
                // Step 1: PairingRequest -> PairingRequestAck
                writeFrame(output, AndroidTvProtocol.buildPairingRequest())
                val requestAck = readPairingMessage(input)
                if (requestAck !is ParsedPairingMessage.PairingRequestAck ||
                    requestAck.status != AndroidTvProtocol.STATUS_OK
                ) {
                    session.closeQuietly()
                    return@withContext fail(
                        myGeneration,
                        "The TV rejected the pairing request.",
                        "Make sure Android TV Remote Service is enabled on your TV and try again.",
                    )
                }

                // Step 2: PairingOption -> PairingOption
                writeFrame(output, AndroidTvProtocol.buildPairingOption())
                val optionReply = readPairingMessage(input)
                if (optionReply !is ParsedPairingMessage.PairingOption ||
                    optionReply.status != AndroidTvProtocol.STATUS_OK
                ) {
                    session.closeQuietly()
                    return@withContext fail(
                        myGeneration,
                        "The TV didn't agree on the pairing code format.",
                        "Update Android TV Remote Service on your TV and try again.",
                    )
                }

                // Step 3: PairingConfiguration -> PairingConfigurationAck (TV now shows 6-char hex code)
                writeFrame(output, AndroidTvProtocol.buildPairingConfiguration())
                val configAck = readPairingMessage(input)
                if (configAck !is ParsedPairingMessage.PairingConfigurationAck ||
                    configAck.status != AndroidTvProtocol.STATUS_OK
                ) {
                    session.closeQuietly()
                    return@withContext fail(
                        myGeneration,
                        "The TV couldn't start displaying a pairing code.",
                        "Check that no other phone is currently pairing with the TV and try again.",
                    )
                }

                if (isCancelled(myGeneration)) {
                    session.closeQuietly()
                    return@withContext Result.failure(CancellationException("Pairing cancelled."))
                }

                activeSession.set(session)
                _pairingState.value = TvPairingState.AwaitingCode(session.tv.name, session.tv.host)
                Result.success(Unit)
            } catch (e: CancellationException) {
                session.closeQuietly()
                throw e
            } catch (e: Throwable) {
                session.closeQuietly()
                if (isCancelled(myGeneration)) {
                    return@withContext Result.failure(CancellationException("Pairing cancelled."))
                }
                val (reason, nextStep) = describePairingError(e)
                fail(myGeneration, reason, nextStep, e)
            }
        }
    }

    override suspend fun submitPairingCode(code: String): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanedCode = code.trim()
        mutex.withLock {
            val session = activeSession.get()
            if (session == null || isCancelled(session.generation)) {
                return@withLock Result.failure(
                    IllegalStateException(
                        "Pairing is no longer active. Start pairing again to get a new code on your TV.",
                    ),
                )
            }

            _pairingState.value = TvPairingState.Verifying(session.tv.name)

            val clientKey = session.clientCertificate.publicKey as? RSAPublicKey
            val serverKey = session.serverCertificate.publicKey as? RSAPublicKey
            if (clientKey == null || serverKey == null) {
                closeAndClear(session)
                return@withLock fail(
                    session.generation,
                    "Pairing requires RSA certificates, which weren't available for this session.",
                    "Start pairing again. If the TV still fails, restart the TV.",
                )
            }

            // Compute and locally verify the Polo SHA-256 secret (never logs cleanedCode).
            val secret = PairingSecret.computeSecret(
                clientModulus = clientKey.modulus,
                clientExponent = clientKey.publicExponent,
                serverModulus = serverKey.modulus,
                serverExponent = serverKey.publicExponent,
                hexCode = cleanedCode,
            ).getOrElse { error ->
                closeAndClear(session)
                return@withLock fail(
                    session.generation,
                    error.message ?: PairingSecret.CODE_MISMATCH_MESSAGE,
                    "Tap Pair again and enter the new 6-character code shown on your TV.",
                    error,
                )
            }

            try {
                session.socket.soTimeout = HANDSHAKE_READ_TIMEOUT_MS
                writeFrame(session.output, AndroidTvProtocol.buildPairingSecret(secret))
                val secretAck = readPairingMessage(session.input)

                if (secretAck !is ParsedPairingMessage.PairingSecretAck ||
                    secretAck.status != AndroidTvProtocol.STATUS_OK
                ) {
                    closeAndClear(session)
                    val reason = if (secretAck.status == AndroidTvProtocol.STATUS_BAD_SECRET) {
                        PairingSecret.CODE_MISMATCH_MESSAGE
                    } else {
                        "The TV rejected the pairing confirmation."
                    }
                    return@withLock fail(
                        session.generation,
                        reason,
                        "Tap Pair again and carefully enter the 6 characters shown on your TV.",
                    )
                }

                // Pin TV certificate SHA-256 fingerprint only after mutual secret verification succeeds.
                val serverFingerprint = AndroidTvTlsFactory.fingerprintOf(session.serverCertificate)
                deviceKeyStore.savePinnedServerFingerprint(session.tv.id, serverFingerprint)

                closeAndClear(session)
                if (!isCancelled(session.generation)) {
                    _pairingState.value = TvPairingState.Paired(session.tv)
                }
                Result.success(Unit)
            } catch (e: CancellationException) {
                closeAndClear(session)
                throw e
            } catch (e: Throwable) {
                closeAndClear(session)
                if (isCancelled(session.generation)) {
                    return@withLock Result.failure(CancellationException("Pairing cancelled."))
                }
                val (reason, nextStep) = describePairingError(e)
                fail(session.generation, reason, nextStep, e)
            }
        }
    }

    override fun cancelPairing() {
        generationCounter.incrementAndGet()
        closeCurrentResources()
        _pairingState.value = TvPairingState.Idle
    }

    private fun isCancelled(generation: Long): Boolean = generationCounter.get() != generation

    private fun closeCurrentResources() {
        closePendingSocket()
        activeSession.getAndSet(null)?.closeQuietly()
    }

    private fun closePendingSocket() {
        pendingSocket.getAndSet(null)?.let(::closeQuietly)
    }

    private fun closeAndClear(session: PairingSession) {
        activeSession.compareAndSet(session, null)
        session.closeQuietly()
    }

    private fun closeQuietly(socket: SSLSocket) {
        try {
            socket.close()
        } catch (_: IOException) {
        }
    }

    private fun writeFrame(output: OutputStream, payload: ByteArray) {
        output.write(ProtoWire.encodeDelimited(payload))
        output.flush()
    }

    private fun readPairingMessage(input: InputStream): ParsedPairingMessage {
        val frame = ProtoWire.readDelimited(input)
        return AndroidTvProtocol.parsePairingMessage(frame)
    }

    private fun fail(
        generation: Long,
        reason: String,
        nextStep: String,
        cause: Throwable? = null,
    ): Result<Unit> {
        if (!isCancelled(generation)) {
            _pairingState.value = TvPairingState.Failed(reason = reason, nextStep = nextStep)
        }
        return Result.failure(cause ?: IllegalStateException(reason))
    }

    private fun describePairingError(error: Throwable): Pair<String, String> = when (error) {
        is UnknownHostException ->
            "Couldn't find that TV address on your network." to
                "Confirm your phone and TV are on the same home Wi-Fi and rescan."

        is ConnectException ->
            "The TV refused the pairing connection on port ${AndroidTvProtocol.PAIRING_PORT}." to
                "Make sure the TV is turned on and supports Android TV Remote v2, then try again."

        is SocketTimeoutException ->
            "The TV took too long to respond during pairing." to
                "Check that the TV is awake on the same Wi-Fi network and try pairing again."

        is EOFException ->
            "The TV closed the pairing connection unexpectedly." to
                "Wait a few seconds, make sure the TV screen is awake, and start pairing again."

        is ProtoFormatException ->
            "Received an unexpected pairing response from the TV." to
                "Confirm you selected an Android TV or Google TV device and try again."

        is SSLException ->
            "Couldn't establish a secure TLS connection with the TV." to
                "Restart the TV and confirm your phone is on the same home Wi-Fi network."

        else ->
            "Pairing failed due to a network connection error." to
                "Check that both devices are on the same home Wi-Fi and try again."
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 8_000
        const val HANDSHAKE_READ_TIMEOUT_MS = 15_000
    }
}
