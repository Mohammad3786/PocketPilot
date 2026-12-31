package com.pocketpilot.core.tv

import com.pocketpilot.core.data.model.SavedDevice
import com.pocketpilot.core.data.security.DeviceKeyStore
import com.pocketpilot.core.tv.protocol.AndroidTvProtocol
import com.pocketpilot.core.tv.protocol.ParsedRemoteMessage
import com.pocketpilot.core.tv.protocol.ProtoFormatException
import com.pocketpilot.core.tv.protocol.ProtoWire
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.OutputStream
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.cert.CertificateException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket

/**
 * Android TV Remote v2 control client over pinned mutual TLS (port 6466).
 *
 * Security & privacy invariants:
 * - Strictly verifies the TV's pinned SHA-256 certificate fingerprint on every connection
 *   via [AndroidTvTlsFactory]. Any mismatch transitions to [TvConnectionState.NeedsPairing].
 * - Never logs typed text, keys, certificates, fingerprints, or raw protobuf payloads.
 * - Reports honest plain-language `reason` + `nextStep` on every failure; zero fake success.
 * - Answers `RemotePingRequest` immediately so the TV never drops idle sessions.
 */
@Singleton
class AndroidTvController @Inject constructor(
    private val deviceKeyStore: DeviceKeyStore,
    private val tlsFactory: AndroidTvTlsFactory,
) : TvController {

    internal data class ParsedEndpoint(val host: String, val port: Int)

    private class ActiveSession(
        val generation: Long,
        val device: SavedDevice,
        val endpoint: ParsedEndpoint,
        val socket: SSLSocket,
        val output: OutputStream,
        val ready: CompletableDeferred<Result<Unit>> = CompletableDeferred(),
    ) {
        val writeMutex = Mutex()
        val negotiatedFeatures = AtomicInteger(AndroidTvProtocol.REMOTE_FEATURES)
        val imeCounter = AtomicInteger(0)
        val fieldCounter = AtomicInteger(0)
        val lastFieldLength = AtomicInteger(0)

        @Volatile
        var reachedConnected = false

        fun closeQuietly() {
            try {
                socket.close()
            } catch (_: IOException) {
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lifecycleMutex = Mutex()
    private val generationCounter = AtomicLong(0L)
    private val activeSession = AtomicReference<ActiveSession?>(null)
    private val pendingSocket = AtomicReference<SSLSocket?>(null)
    private var sessionJob: Job? = null

    private val _connectionState = MutableStateFlow<TvConnectionState>(TvConnectionState.Disconnected)
    override val connectionState: StateFlow<TvConnectionState> = _connectionState.asStateFlow()

    private val _deviceStatus = MutableStateFlow(TvDeviceStatus())
    override val deviceStatus: StateFlow<TvDeviceStatus> = _deviceStatus.asStateFlow()

    override suspend fun connect(device: SavedDevice): Result<Unit> = withContext(Dispatchers.IO) {
        val myGeneration = generationCounter.incrementAndGet()
        lifecycleMutex.withLock {
            stopCurrentSessionLocked()
            _deviceStatus.value = TvDeviceStatus()

            val endpoint = parseAddressHint(device.addressHint)
            if (endpoint == null) {
                val reason = "The saved network address for ${device.name} isn't valid."
                val nextStep = "Remove this TV and pair it again from Wi-Fi discovery."
                _connectionState.value = TvConnectionState.Error(reason, nextStep)
                return@withLock Result.failure(IllegalArgumentException(reason))
            }

            val pinnedFingerprint = deviceKeyStore.getPinnedServerFingerprint(device.id)
            if (pinnedFingerprint == null) {
                val reason = "This TV hasn't been securely paired yet. Pair it to start controlling it."
                _connectionState.value = TvConnectionState.NeedsPairing(device.name, reason)
                return@withLock Result.failure(IllegalStateException(reason))
            }

            _connectionState.value = TvConnectionState.Connecting
            openAndAwaitReadyLocked(
                generation = myGeneration,
                device = device,
                endpoint = endpoint,
                pinnedFingerprint = pinnedFingerprint,
            )
        }
    }

    override suspend fun disconnect() {
        generationCounter.incrementAndGet()
        lifecycleMutex.withLock {
            stopCurrentSessionLocked()
            _deviceStatus.value = TvDeviceStatus()
            _connectionState.value = TvConnectionState.Disconnected
        }
    }

    override suspend fun sendKey(key: TvKey): Result<Unit> = withContext(Dispatchers.IO) {
        val session = activeSession.get()
        if (session == null || !session.reachedConnected || isStale(session.generation)) {
            return@withContext Result.failure(
                IllegalStateException("Not connected to a TV. Connect to a paired TV first."),
            )
        }

        val frame = ProtoWire.encodeDelimited(
            AndroidTvProtocol.buildRemoteKeyInject(
                key = key,
                direction = AndroidTvProtocol.DIRECTION_SHORT,
            ),
        )
        sendFrame(session, frame)
    }

    /**
     * Sends text to the active TV text field using `RemoteImeBatchEdit`.
     * Never logs [text].
     */
    override suspend fun sendText(text: String): Result<Unit> = withContext(Dispatchers.IO) {
        val session = activeSession.get()
        if (session == null || !session.reachedConnected || isStale(session.generation)) {
            return@withContext Result.failure(
                IllegalStateException("Not connected to a TV. Connect to a paired TV first."),
            )
        }

        // Replace [0, lastFieldLength) with text. Note: some TV apps require focusing a search field first.
        val payload = AndroidTvProtocol.buildRemoteImeBatchEdit(
            imeCounter = session.imeCounter.get(),
            fieldCounter = session.fieldCounter.get(),
            text = text,
            start = 0,
            end = session.lastFieldLength.get(),
            insert = 1,
        )
        val result = sendFrame(session, ProtoWire.encodeDelimited(payload))
        if (result.isSuccess) {
            session.lastFieldLength.set(text.length)
        }
        result
    }

    private suspend fun openAndAwaitReadyLocked(
        generation: Long,
        device: SavedDevice,
        endpoint: ParsedEndpoint,
        pinnedFingerprint: String,
    ): Result<Unit> {
        val sslContext = tlsFactory.createSslContext(
            clientAlias = AndroidTvTlsFactory.CLIENT_CERT_ALIAS,
            expectedFingerprint = pinnedFingerprint,
            onServerCertificate = null,
        ).getOrElse { error ->
            val reason = error.message ?: "Couldn't initialize secure TV connection on this phone."
            val nextStep = "Restart PocketPilot and try reconnecting."
            if (!isStale(generation)) {
                _connectionState.value = TvConnectionState.Error(reason, nextStep)
            }
            return Result.failure(error)
        }

        val socket = try {
            (sslContext.socketFactory.createSocket() as SSLSocket).also { s ->
                pendingSocket.set(s)
                s.connect(InetSocketAddress(endpoint.host, endpoint.port), CONNECT_TIMEOUT_MS)
                s.soTimeout = HANDSHAKE_TIMEOUT_MS
                s.startHandshake()
                // Clear read timeout so the reader loop waits indefinitely for TV pings/state updates.
                s.soTimeout = 0
            }
        } catch (e: CancellationException) {
            closePendingSocket()
            throw e
        } catch (e: Throwable) {
            closePendingSocket()
            return handleConnectionFailure(generation, device, e, duringHandshake = true)
        } finally {
            pendingSocket.set(null)
        }

        if (isStale(generation)) {
            closeQuietly(socket)
            return Result.failure(CancellationException("Connection cancelled."))
        }

        val session = ActiveSession(
            generation = generation,
            device = device,
            endpoint = endpoint,
            socket = socket,
            output = BufferedOutputStream(socket.outputStream),
        )
        activeSession.set(session)

        sessionJob = scope.launch {
            runReaderLoop(session, pinnedFingerprint)
        }

        val readyResult = withTimeoutOrNull(READY_TIMEOUT_MS) {
            session.ready.await()
        }

        if (readyResult == null) {
            activeSession.compareAndSet(session, null)
            session.closeQuietly()
            if (isStale(generation)) {
                return Result.failure(CancellationException("Connection cancelled."))
            }
            val reason = "${device.name} didn't respond to the remote control handshake."
            val nextStep = "Make sure the TV is awake on your home Wi-Fi and try again."
            _connectionState.value = TvConnectionState.Error(reason, nextStep)
            return Result.failure(SocketTimeoutException(reason))
        }

        return readyResult
    }

    private suspend fun runReaderLoop(session: ActiveSession, pinnedFingerprint: String) {
        var dropCause: Throwable? = null
        try {
            val input = BufferedInputStream(session.socket.inputStream)
            while (!isStale(session.generation)) {
                val frame = ProtoWire.readDelimited(input)
                val message = AndroidTvProtocol.parseRemoteMessage(frame)
                handleIncomingMessage(session, message)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            dropCause = e
        } finally {
            session.closeQuietly()
            activeSession.compareAndSet(session, null)
        }

        if (isStale(session.generation) || dropCause == null) {
            return
        }

        if (!session.reachedConnected) {
            val failure = handleConnectionFailure(
                generation = session.generation,
                device = session.device,
                error = dropCause,
                duringHandshake = true,
            )
            session.ready.complete(failure)
            return
        }

        // Unexpected drop on an already-connected session -> bounded exponential backoff reconnect.
        attemptReconnect(
            generation = session.generation,
            device = session.device,
            endpoint = session.endpoint,
            pinnedFingerprint = pinnedFingerprint,
            initialCause = dropCause,
        )
    }

    private suspend fun handleIncomingMessage(
        session: ActiveSession,
        message: ParsedRemoteMessage,
    ) {
        when (message) {
            is ParsedRemoteMessage.RemoteConfigure -> {
                val negotiated = if (message.code1 != 0) {
                    (message.code1 and AndroidTvProtocol.REMOTE_FEATURES)
                        .takeIf { it != 0 } ?: AndroidTvProtocol.REMOTE_FEATURES
                } else {
                    AndroidTvProtocol.REMOTE_FEATURES
                }
                session.negotiatedFeatures.set(negotiated)
                sendFrame(
                    session,
                    ProtoWire.encodeDelimited(
                        AndroidTvProtocol.buildRemoteConfigure(features = negotiated),
                    ),
                )
            }

            is ParsedRemoteMessage.RemoteSetActive -> {
                sendFrame(
                    session,
                    ProtoWire.encodeDelimited(
                        AndroidTvProtocol.buildRemoteSetActive(
                            active = session.negotiatedFeatures.get(),
                        ),
                    ),
                )
                markConnectedIfReady(session)
            }

            is ParsedRemoteMessage.RemotePingRequest -> {
                // Must respond immediately so the TV never drops idle connections.
                sendFrame(
                    session,
                    ProtoWire.encodeDelimited(
                        AndroidTvProtocol.buildRemotePingResponse(message.val1),
                    ),
                )
                markConnectedIfReady(session)
            }

            is ParsedRemoteMessage.RemoteStart -> {
                _deviceStatus.update { it.copy(isPoweredOn = message.started) }
                markConnectedIfReady(session)
            }

            is ParsedRemoteMessage.RemoteSetVolumeLevel -> {
                _deviceStatus.update {
                    it.copy(
                        volumeLevel = message.volumeLevel,
                        volumeMax = message.volumeMax,
                        isMuted = message.isMuted,
                    )
                }
            }

            is ParsedRemoteMessage.RemoteImeKeyInject -> {
                message.imeCounter?.let { session.imeCounter.set(it) }
                message.fieldCounter?.let { session.fieldCounter.set(it) }
                session.lastFieldLength.set(message.fieldValueLength)
                if (message.fieldCounter != null) {
                    _deviceStatus.update { it.copy(isTextFieldActive = true) }
                }
            }

            is ParsedRemoteMessage.RemoteImeShowRequest -> {
                message.fieldCounter?.let { session.fieldCounter.set(it) }
                session.lastFieldLength.set(message.fieldValueLength)
                _deviceStatus.update { it.copy(isTextFieldActive = true) }
            }

            is ParsedRemoteMessage.RemoteError,
            is ParsedRemoteMessage.Unknown,
            -> {
                // Ignore unsupported or diagnostic frames safely without logging payloads.
            }
        }
    }

    private fun markConnectedIfReady(session: ActiveSession) {
        if (isStale(session.generation)) return
        if (!session.reachedConnected) {
            session.reachedConnected = true
            _connectionState.value = TvConnectionState.Connected(session.device.name)
            session.ready.complete(Result.success(Unit))
        }
    }

    private suspend fun attemptReconnect(
        generation: Long,
        device: SavedDevice,
        endpoint: ParsedEndpoint,
        pinnedFingerprint: String,
        initialCause: Throwable,
    ) {
        var lastError: Throwable = initialCause
        var attempt = 1

        while (attempt <= MAX_RECONNECT_ATTEMPTS && !isStale(generation)) {
            _connectionState.value = TvConnectionState.Reconnecting(device.name, attempt)
            delay(RECONNECT_BACKOFF_MS[attempt - 1])
            if (isStale(generation)) return

            val outcome = runReconnectAttempt(generation, device, endpoint, pinnedFingerprint)
            when (outcome) {
                is ReconnectOutcome.Cancelled -> return
                is ReconnectOutcome.NeedsPairing -> return
                is ReconnectOutcome.ConnectedThenDropped -> {
                    // Fresh backoff budget after a reconnect actually succeeded and later dropped.
                    lastError = outcome.cause
                    attempt = 1
                }

                is ReconnectOutcome.FailedBeforeConnect -> {
                    lastError = outcome.cause
                    attempt++
                }
            }
        }

        if (!isStale(generation)) {
            val (reason, nextStep) = describeControlError(device.name, lastError)
            _connectionState.value = TvConnectionState.Error(reason, nextStep)
        }
    }

    private sealed interface ReconnectOutcome {
        data object Cancelled : ReconnectOutcome
        data object NeedsPairing : ReconnectOutcome
        data class ConnectedThenDropped(val cause: Throwable) : ReconnectOutcome
        data class FailedBeforeConnect(val cause: Throwable) : ReconnectOutcome
    }

    private suspend fun runReconnectAttempt(
        generation: Long,
        device: SavedDevice,
        endpoint: ParsedEndpoint,
        pinnedFingerprint: String,
    ): ReconnectOutcome {
        val sslContext = tlsFactory.createSslContext(
            clientAlias = AndroidTvTlsFactory.CLIENT_CERT_ALIAS,
            expectedFingerprint = pinnedFingerprint,
            onServerCertificate = null,
        ).getOrElse { error ->
            return ReconnectOutcome.FailedBeforeConnect(error)
        }

        val socket = try {
            (sslContext.socketFactory.createSocket() as SSLSocket).also { s ->
                pendingSocket.set(s)
                s.connect(InetSocketAddress(endpoint.host, endpoint.port), CONNECT_TIMEOUT_MS)
                s.soTimeout = HANDSHAKE_TIMEOUT_MS
                s.startHandshake()
                s.soTimeout = 0
            }
        } catch (e: CancellationException) {
            closePendingSocket()
            throw e
        } catch (e: Throwable) {
            closePendingSocket()
            if (isStale(generation)) return ReconnectOutcome.Cancelled
            if (isPairingRequiredError(e, duringHandshake = true)) {
                handleConnectionFailure(generation, device, e, duringHandshake = true)
                return ReconnectOutcome.NeedsPairing
            }
            return ReconnectOutcome.FailedBeforeConnect(e)
        } finally {
            pendingSocket.set(null)
        }

        if (isStale(generation)) {
            closeQuietly(socket)
            return ReconnectOutcome.Cancelled
        }

        val session = ActiveSession(
            generation = generation,
            device = device,
            endpoint = endpoint,
            socket = socket,
            output = BufferedOutputStream(socket.outputStream),
        )
        activeSession.set(session)

        val input = BufferedInputStream(socket.inputStream)
        val readyWaitJob = scope.launch {
            val result = withTimeoutOrNull(READY_TIMEOUT_MS) { session.ready.await() }
            if (result == null && activeSession.get() === session) {
                session.closeQuietly()
            }
        }

        var dropCause: Throwable? = null
        try {
            while (!isStale(generation)) {
                val frame = ProtoWire.readDelimited(input)
                val message = AndroidTvProtocol.parseRemoteMessage(frame)
                handleIncomingMessage(session, message)
            }
        } catch (e: CancellationException) {
            readyWaitJob.cancel()
            throw e
        } catch (e: Throwable) {
            dropCause = e
        } finally {
            readyWaitJob.cancel()
            session.closeQuietly()
            activeSession.compareAndSet(session, null)
        }

        if (isStale(generation)) {
            return ReconnectOutcome.Cancelled
        }

        val error = dropCause ?: IOException("Connection closed.")
        if (session.reachedConnected) {
            return ReconnectOutcome.ConnectedThenDropped(error)
        }
        if (isPairingRequiredError(error, duringHandshake = true)) {
            handleConnectionFailure(generation, device, error, duringHandshake = true)
            return ReconnectOutcome.NeedsPairing
        }
        return ReconnectOutcome.FailedBeforeConnect(error)
    }

    private suspend fun sendFrame(session: ActiveSession, frame: ByteArray): Result<Unit> =
        try {
            session.writeMutex.withLock {
                if (isStale(session.generation)) {
                    return Result.failure(CancellationException("Connection closed."))
                }
                session.output.write(frame)
                session.output.flush()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            session.closeQuietly()
            Result.failure(
                IOException(
                    "Couldn't send that command to ${session.device.name}. Reconnecting if available.",
                    e,
                ),
            )
        }

    private fun handleConnectionFailure(
        generation: Long,
        device: SavedDevice,
        error: Throwable,
        duringHandshake: Boolean,
    ): Result<Unit> {
        if (isStale(generation)) {
            return Result.failure(CancellationException("Connection cancelled."))
        }

        if (isPairingRequiredError(error, duringHandshake)) {
            val reason = when (error) {
                is TvCertificatePinMismatchException ->
                    error.message
                        ?: "The TV's security certificate changed. Re-pair with this TV to continue safely."
                is CertificateException ->
                    "The TV's security certificate couldn't be verified. Pair with ${device.name} again."
                else ->
                    "${device.name} no longer recognizes this phone's pairing certificate. Pair again to continue."
            }
            _connectionState.value = TvConnectionState.NeedsPairing(device.name, reason)
            return Result.failure(error)
        }

        val (reason, nextStep) = describeControlError(device.name, error)
        _connectionState.value = TvConnectionState.Error(reason, nextStep)
        return Result.failure(error)
    }

    private fun isPairingRequiredError(error: Throwable, duringHandshake: Boolean): Boolean {
        if (error is TvCertificatePinMismatchException || error is CertificateException) {
            return true
        }
        if (error.cause is TvCertificatePinMismatchException || error.cause is CertificateException) {
            return true
        }
        if (error is SSLException) {
            return true
        }
        if (duringHandshake && (error is EOFException || error is SocketException)) {
            // Android TV Remote v2 often resets or closes the socket immediately when it doesn't recognize the client cert.
            return true
        }
        return false
    }

    private fun describeControlError(deviceName: String, error: Throwable): Pair<String, String> =
        when (error) {
            is UnknownHostException ->
                "Couldn't find $deviceName on your network." to
                    "Make sure your phone and TV are on the same home Wi-Fi network."

            is ConnectException ->
                "$deviceName refused the remote control connection." to
                    "Turn the TV on (or wake it from standby) and try connecting again."

            is SocketTimeoutException ->
                "$deviceName took too long to respond." to
                    "Check your Wi-Fi signal and make sure the TV is awake, then try again."

            is ProtoFormatException ->
                "Received an unexpected response from $deviceName." to
                    "Try reconnecting, or remove and re-pair the TV."

            else ->
                "Lost connection to $deviceName." to
                    "Check that your phone and TV are on the same home Wi-Fi, then reconnect."
        }

    private fun stopCurrentSessionLocked() {
        closePendingSocket()
        activeSession.getAndSet(null)?.let { session ->
            session.ready.complete(Result.failure(CancellationException("Connection cancelled.")))
            session.closeQuietly()
        }
        sessionJob?.cancel()
        sessionJob = null
    }

    private fun closePendingSocket() {
        pendingSocket.getAndSet(null)?.let(::closeQuietly)
    }

    private fun closeQuietly(socket: SSLSocket) {
        try {
            socket.close()
        } catch (_: IOException) {
        }
    }

    private fun isStale(generation: Long): Boolean = generationCounter.get() != generation

    internal companion object {
        const val CONNECT_TIMEOUT_MS = 8_000
        const val HANDSHAKE_TIMEOUT_MS = 10_000
        const val READY_TIMEOUT_MS = 6_000L
        const val MAX_RECONNECT_ATTEMPTS = 3
        val RECONNECT_BACKOFF_MS = longArrayOf(1_000L, 2_000L, 4_000L)

        internal fun parseAddressHint(addressHint: String): ParsedEndpoint? {
            val raw = addressHint.trim()
            if (raw.isEmpty()) return null

            // Bracketed IPv6 literal: [fe80::1]:6466 or [fe80::1]
            if (raw.startsWith("[")) {
                val closeIdx = raw.indexOf(']')
                if (closeIdx <= 1) return null
                val host = raw.substring(1, closeIdx)
                val remainder = raw.substring(closeIdx + 1)
                val port = when {
                    remainder.isEmpty() -> AndroidTvProtocol.REMOTE_PORT
                    remainder.startsWith(":") -> parsePort(remainder.substring(1)) ?: return null
                    else -> return null
                }
                return ParsedEndpoint(host, port)
            }

            val firstColon = raw.indexOf(':')
            val lastColon = raw.lastIndexOf(':')
            return if (firstColon != -1 && firstColon == lastColon) {
                val host = raw.substring(0, firstColon).trim()
                val port = parsePort(raw.substring(firstColon + 1)) ?: return null
                if (host.isEmpty()) null else ParsedEndpoint(host, port)
            } else {
                // Plain hostname, IPv4, or unbracketed IPv6.
                ParsedEndpoint(raw, AndroidTvProtocol.REMOTE_PORT)
            }
        }

        private fun parsePort(rawPort: String): Int? {
            val value = rawPort.trim().toIntOrNull() ?: return null
            return value.takeIf { it in 1..65535 }
        }
    }
}
