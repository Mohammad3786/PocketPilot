package com.pocketpilot.core.tv

import android.annotation.SuppressLint
import com.pocketpilot.core.data.security.DeviceKeyStore
import com.pocketpilot.core.tv.protocol.AndroidTvProtocol
import java.net.Socket
import java.security.KeyStore
import java.security.MessageDigest
import java.security.Principal
import java.security.PrivateKey
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.KeyManager
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.TrustManager
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509KeyManager
import javax.net.ssl.X509TrustManager

/**
 * Exception thrown when a TV presents a TLS certificate that does not match the pinned SHA-256 fingerprint.
 */
class TvCertificatePinMismatchException(message: String) : CertificateException(message)

/**
 * Constructs TLS contexts backed by Android Keystore client certificates for Android TV Remote v2.
 *
 * Security model:
 * Android TV devices on a home LAN use self-signed certificates that cannot be validated against
 * public Certificate Authorities. PocketPilot therefore uses Trust-On-First-Use (TOFU) with
 * Polo out-of-band authentication:
 * 1. During **pairing** (`expectedFingerprint == null`), the TV's self-signed certificate is
 *    accepted temporarily solely to complete the TLS channel; the 6-character hex code displayed
 *    on the TV proves both peers share the exact RSA parameters via SHA-256. The TV's certificate
 *    SHA-256 fingerprint is pinned only after `PairingSecretAck(STATUS_OK)`.
 * 2. During **control reconnect** (`expectedFingerprint != null`), the TV's leaf certificate
 *    SHA-256 fingerprint is strictly verified using constant-time [MessageDigest.isEqual]. Any
 *    mismatch throws [TvCertificatePinMismatchException] immediately to block impostor devices.
 *
 * Certificates, keys, and fingerprints are never logged.
 */
@Singleton
class AndroidTvTlsFactory @Inject constructor(
    private val deviceKeyStore: DeviceKeyStore,
) {

    fun createSslContext(
        clientAlias: String = CLIENT_CERT_ALIAS,
        expectedFingerprint: String? = null,
        onServerCertificate: ((X509Certificate) -> Unit)? = null,
    ): Result<SSLContext> = runCatching {
        val cert = deviceKeyStore.getOrCreateClientCertificate(clientAlias)
            ?: throw IllegalStateException(
                "Could not prepare this phone's secure TV pairing certificate in Android Keystore.",
            )
        val keyStore = deviceKeyStore.loadKeyStore()
            ?: throw IllegalStateException(
                "Android Keystore is temporarily unavailable on this phone.",
            )

        val keyManagers = buildKeyManagers(keyStore, clientAlias)
        val trustManager = buildTrustManager(
            expectedFingerprint = expectedFingerprint,
            onServerCertificate = onServerCertificate,
        )

        // Ensure cert reference is retained solely to confirm key entry creation succeeded.
        check(cert.publicKey != null) { "Client certificate public key is missing." }

        SSLContext.getInstance(TLS_PROTOCOL).apply {
            init(keyManagers, arrayOf<TrustManager>(trustManager), null)
        }
    }

    private fun buildKeyManagers(keyStore: KeyStore, preferredAlias: String): Array<KeyManager> {
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        // AndroidKeyStore entries have no per-key password; pass null.
        kmf.init(keyStore, null)
        return kmf.keyManagers.map { km ->
            when (km) {
                is X509ExtendedKeyManager -> PreferredAliasExtendedKeyManager(km, preferredAlias)
                is X509KeyManager -> PreferredAliasKeyManager(km, preferredAlias)
                else -> km
            }
        }.toTypedArray()
    }

    @SuppressLint("CustomX509TrustManager")
    internal fun buildTrustManager(
        expectedFingerprint: String?,
        onServerCertificate: ((X509Certificate) -> Unit)?,
    ): X509TrustManager {
        val expectedBytes = expectedFingerprint?.let { pin ->
            decodeSha256Hex(pin)
                ?: throw TvCertificatePinMismatchException(
                    "Saved certificate fingerprint for this TV is invalid. Please pair again.",
                )
        }

        return object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                throw CertificateException("Client trust verification is not supported.")
            }

            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                val leaf = chain?.firstOrNull()
                    ?: throw CertificateException("The TV did not present a TLS certificate.")

                if (expectedBytes != null) {
                    val actualBytes = MessageDigest.getInstance("SHA-256").digest(leaf.encoded)
                    if (!MessageDigest.isEqual(actualBytes, expectedBytes)) {
                        throw TvCertificatePinMismatchException(
                            "The TV's security certificate changed. Re-pair with this TV to continue safely.",
                        )
                    }
                } else {
                    // Pairing mode: LAN TVs use self-signed certificates verified via Polo 6-char hex code.
                    onServerCertificate?.invoke(leaf)
                }
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
    }

    private class PreferredAliasExtendedKeyManager(
        private val delegate: X509ExtendedKeyManager,
        private val preferredAlias: String,
    ) : X509ExtendedKeyManager() {
        override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?): Array<String>? =
            delegate.getClientAliases(keyType, issuers)

        override fun chooseClientAlias(
            keyType: Array<out String>?,
            issuers: Array<out Principal>?,
            socket: Socket?,
        ): String? = if (delegate.getCertificateChain(preferredAlias) != null) {
            preferredAlias
        } else {
            delegate.chooseClientAlias(keyType, issuers, socket)
        }

        override fun chooseEngineClientAlias(
            keyType: Array<out String>?,
            issuers: Array<out Principal>?,
            engine: SSLEngine?,
        ): String? = if (delegate.getCertificateChain(preferredAlias) != null) {
            preferredAlias
        } else {
            delegate.chooseEngineClientAlias(keyType, issuers, engine)
        }

        override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?): Array<String>? =
            delegate.getServerAliases(keyType, issuers)

        override fun chooseServerAlias(
            keyType: String?,
            issuers: Array<out Principal>?,
            socket: Socket?,
        ): String? = delegate.chooseServerAlias(keyType, issuers, socket)

        override fun chooseEngineServerAlias(
            keyType: String?,
            issuers: Array<out Principal>?,
            engine: SSLEngine?,
        ): String? = delegate.chooseEngineServerAlias(keyType, issuers, engine)

        override fun getCertificateChain(alias: String?): Array<X509Certificate>? =
            delegate.getCertificateChain(alias)

        override fun getPrivateKey(alias: String?): PrivateKey? =
            delegate.getPrivateKey(alias)
    }

    private class PreferredAliasKeyManager(
        private val delegate: X509KeyManager,
        private val preferredAlias: String,
    ) : X509KeyManager {
        override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?): Array<String>? =
            delegate.getClientAliases(keyType, issuers)

        override fun chooseClientAlias(
            keyType: Array<out String>?,
            issuers: Array<out Principal>?,
            socket: Socket?,
        ): String? = if (delegate.getCertificateChain(preferredAlias) != null) {
            preferredAlias
        } else {
            delegate.chooseClientAlias(keyType, issuers, socket)
        }

        override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?): Array<String>? =
            delegate.getServerAliases(keyType, issuers)

        override fun chooseServerAlias(
            keyType: String?,
            issuers: Array<out Principal>?,
            socket: Socket?,
        ): String? = delegate.chooseServerAlias(keyType, issuers, socket)

        override fun getCertificateChain(alias: String?): Array<X509Certificate>? =
            delegate.getCertificateChain(alias)

        override fun getPrivateKey(alias: String?): PrivateKey? =
            delegate.getPrivateKey(alias)
    }

    companion object {
        const val CLIENT_CERT_ALIAS = "pocketpilot_tv_client_cert"
        private const val TLS_PROTOCOL = "TLS"

        internal fun decodeSha256Hex(raw: String): ByteArray? {
            val cleaned = raw.trim().replace(":", "").lowercase()
            if (cleaned.length != 64) return null
            val out = ByteArray(32)
            for (i in out.indices) {
                val hi = Character.digit(cleaned[i * 2], 16)
                val lo = Character.digit(cleaned[i * 2 + 1], 16)
                if (hi < 0 || lo < 0) return null
                out[i] = ((hi shl 4) or lo).toByte()
            }
            return out
        }

        fun fingerprintOf(certificate: X509Certificate): String =
            AndroidTvProtocol.certificateSha256Hex(certificate.encoded)
    }
}
