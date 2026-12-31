package com.pocketpilot.core.data.security

import java.io.IOException
import java.security.KeyStore
import java.security.KeyStoreException
import java.security.NoSuchAlgorithmException
import java.security.cert.CertificateException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android Keystore-backed implementation of [DeviceKeyStore].
 *
 * Scoped to Milestone 0 operations (`hasKey`, `deleteKey`) with no plaintext fallback.
 * Key aliases and cryptographic material are never logged.
 * Key generation and TV TLS pairing certificate storage arrive in Milestone 2.
 */
@Singleton
class AndroidDeviceKeyStore internal constructor(
    private val keyStoreProvider: () -> KeyStore,
) : DeviceKeyStore {

    @Inject
    constructor() : this(
        keyStoreProvider = {
            KeyStore.getInstance(ANDROID_KEYSTORE_PROVIDER).apply { load(null) }
        },
    )

    override fun hasKey(alias: String): Boolean {
        if (alias.isBlank()) return false
        return try {
            keyStoreProvider().containsAlias(alias)
        } catch (_: KeyStoreException) {
            false
        } catch (_: NoSuchAlgorithmException) {
            false
        } catch (_: CertificateException) {
            false
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    override fun deleteKey(alias: String) {
        if (alias.isBlank()) return
        try {
            val keyStore = keyStoreProvider()
            if (keyStore.containsAlias(alias)) {
                keyStore.deleteEntry(alias)
            }
        } catch (_: KeyStoreException) {
            // Do not crash or fall back to plaintext storage if Keystore is unavailable.
        } catch (_: NoSuchAlgorithmException) {
        } catch (_: CertificateException) {
        } catch (_: IOException) {
        } catch (_: SecurityException) {
        }
    }

    companion object {
        const val ANDROID_KEYSTORE_PROVIDER: String = "AndroidKeyStore"
    }
}
