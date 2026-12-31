package com.pocketpilot.core.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.math.BigInteger
import java.security.InvalidAlgorithmParameterException
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.KeyStoreException
import java.security.NoSuchAlgorithmException
import java.security.NoSuchProviderException
import java.security.ProviderException
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.CertificateExpiredException
import java.security.cert.CertificateNotYetValidException
import java.security.cert.X509Certificate
import java.util.Calendar
import javax.inject.Inject
import javax.inject.Singleton
import javax.security.auth.x500.X500Principal

/**
 * Android Keystore-backed implementation of [DeviceKeyStore].
 *
 * Private keys are generated and retained exclusively inside `AndroidKeyStore` with zero
 * plaintext fallback. Only public SHA-256 fingerprints of paired TV certificates are persisted
 * in app-private [android.content.SharedPreferences] for synchronous mTLS handshake verification
 * (SHA-256 certificate fingerprints are public hashes, NOT secrets).
 *
 * Key aliases, certificates, fingerprints, and cryptographic material are never logged.
 */
@Singleton
class AndroidDeviceKeyStore internal constructor(
    private val keyStoreProvider: () -> KeyStore,
    private val certificateGenerator: (alias: String, commonName: String) -> X509Certificate?,
    private val fingerprintStore: FingerprintStore,
) : DeviceKeyStore {

    private val keyStoreLock = Any()

    @Inject
    constructor(@ApplicationContext context: Context) : this(
        keyStoreProvider = {
            KeyStore.getInstance(ANDROID_KEYSTORE_PROVIDER).apply { load(null) }
        },
        certificateGenerator = { alias, commonName ->
            generateAndroidKeyStoreCertificate(alias, commonName)
        },
        fingerprintStore = SharedPreferencesFingerprintStore(
            // SHA-256 certificate fingerprints are public hashes, NOT secrets or private keys.
            context.getSharedPreferences(PIN_PREFS_NAME, Context.MODE_PRIVATE),
        ),
    )

    override fun hasKey(alias: String): Boolean {
        if (alias.isBlank()) return false
        return loadKeyStore()?.let { keyStore ->
            try {
                keyStore.containsAlias(alias)
            } catch (_: KeyStoreException) {
                false
            } catch (_: SecurityException) {
                false
            } catch (_: ProviderException) {
                false
            }
        } ?: false
    }

    override fun deleteKey(alias: String) {
        if (alias.isBlank()) return
        synchronized(keyStoreLock) {
            try {
                val keyStore = keyStoreProvider()
                if (keyStore.containsAlias(alias)) {
                    keyStore.deleteEntry(alias)
                }
            } catch (_: KeyStoreException) {
                // Fail closed: do not crash or fall back to plaintext storage.
            } catch (_: NoSuchAlgorithmException) {
            } catch (_: CertificateException) {
            } catch (_: IOException) {
            } catch (_: SecurityException) {
            } catch (_: ProviderException) {
            }
        }
    }

    override fun loadKeyStore(): KeyStore? =
        try {
            keyStoreProvider()
        } catch (_: KeyStoreException) {
            null
        } catch (_: NoSuchAlgorithmException) {
            null
        } catch (_: CertificateException) {
            null
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        } catch (_: ProviderException) {
            null
        }

    override fun getOrCreateClientCertificate(
        alias: String,
        commonName: String,
    ): X509Certificate? {
        if (alias.isBlank()) return null
        val safeCommonName = sanitizeCommonName(commonName)
        synchronized(keyStoreLock) {
            return try {
                val keyStore = loadKeyStore() ?: return null
                if (keyStore.containsAlias(alias)) {
                    val existing = keyStore.getCertificate(alias) as? X509Certificate
                    if (existing != null && isCertificateValid(existing)) {
                        return existing
                    }
                    // Stale, non-X.509, or expired entry: remove before regenerating.
                    keyStore.deleteEntry(alias)
                }
                certificateGenerator(alias, safeCommonName)
            } catch (_: KeyStoreException) {
                null
            } catch (_: NoSuchAlgorithmException) {
                null
            } catch (_: NoSuchProviderException) {
                null
            } catch (_: InvalidAlgorithmParameterException) {
                null
            } catch (_: CertificateException) {
                null
            } catch (_: IOException) {
                null
            } catch (_: SecurityException) {
                null
            } catch (_: ProviderException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }

    override fun savePinnedServerFingerprint(deviceId: String, sha256Hex: String) {
        if (deviceId.isBlank()) return
        val normalized = normalizeSha256Hex(sha256Hex) ?: return
        fingerprintStore.save(deviceId, normalized)
    }

    override fun getPinnedServerFingerprint(deviceId: String): String? {
        if (deviceId.isBlank()) return null
        val stored = fingerprintStore.get(deviceId) ?: return null
        return normalizeSha256Hex(stored)
    }

    override fun removePinnedServerFingerprint(deviceId: String) {
        if (deviceId.isBlank()) return
        fingerprintStore.remove(deviceId)
    }

    private fun isCertificateValid(certificate: X509Certificate): Boolean =
        try {
            certificate.checkValidity()
            true
        } catch (_: CertificateExpiredException) {
            false
        } catch (_: CertificateNotYetValidException) {
            false
        }

    companion object {
        const val ANDROID_KEYSTORE_PROVIDER: String = "AndroidKeyStore"
        const val PIN_PREFS_NAME: String = "pocketpilot_tv_pins"

        private const val DEFAULT_COMMON_NAME = "PocketPilot"
        private const val RSA_KEY_SIZE = 2048
        private const val CERT_VALIDITY_YEARS = 20

        internal fun sanitizeCommonName(commonName: String): String =
            commonName
                .trim()
                .filterNot { it in ",+\"\\<>;=\r\n" }
                .trim()
                .ifBlank { DEFAULT_COMMON_NAME }

        private fun generateAndroidKeyStoreCertificate(
            alias: String,
            commonName: String,
        ): X509Certificate? {
            val notBefore = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, -1)
            }.time
            val notAfter = Calendar.getInstance().apply {
                add(Calendar.YEAR, CERT_VALIDITY_YEARS)
            }.time
            val serialNumber = BigInteger(63, SecureRandom()).add(BigInteger.ONE)

            val spec = KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY,
            )
                .setKeySize(RSA_KEY_SIZE)
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                .setCertificateSubject(X500Principal("CN=$commonName"))
                .setCertificateSerialNumber(serialNumber)
                .setCertificateNotBefore(notBefore)
                .setCertificateNotAfter(notAfter)
                .build()

            val keyPairGenerator = KeyPairGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_RSA,
                ANDROID_KEYSTORE_PROVIDER,
            )
            keyPairGenerator.initialize(spec)
            keyPairGenerator.generateKeyPair()

            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE_PROVIDER).apply { load(null) }
            return keyStore.getCertificate(alias) as? X509Certificate
        }
    }
}
