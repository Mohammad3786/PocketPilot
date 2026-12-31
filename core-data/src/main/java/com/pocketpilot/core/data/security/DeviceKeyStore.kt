package com.pocketpilot.core.data.security

import java.security.KeyStore
import java.security.cert.X509Certificate

/**
 * Contract for hardware-backed pairing keys and TLS client certificates stored in Android Keystore.
 * Secrets (private keys) never leave Android Keystore, are never stored as plain text, and are never logged.
 */
interface DeviceKeyStore {
    fun hasKey(alias: String): Boolean
    fun deleteKey(alias: String)

    /**
     * Returns an existing RSA client certificate in Android Keystore for [alias],
     * or generates a new hardware-backed 2048-bit RSA keypair + self-signed X.509 cert if missing.
     */
    fun getOrCreateClientCertificate(
        alias: String,
        commonName: String = "PocketPilot",
    ): X509Certificate?

    /**
     * Returns the live [KeyStore] containing [alias] for constructing an mTLS [javax.net.ssl.KeyManagerFactory],
     * or null if unavailable.
     */
    fun loadKeyStore(): KeyStore?

    /**
     * Stores the pinned SHA-256 fingerprint (public hash) of a paired TV's TLS certificate.
     */
    fun savePinnedServerFingerprint(deviceId: String, sha256Hex: String)

    fun getPinnedServerFingerprint(deviceId: String): String?

    fun removePinnedServerFingerprint(deviceId: String)
}
