package com.pocketpilot.core.data.security

import android.content.SharedPreferences
import androidx.core.content.edit
import java.util.Locale

/**
 * Synchronous storage abstraction for paired TV TLS certificate SHA-256 fingerprints.
 *
 * Only public certificate hashes are stored here — never private keys, pairing codes, or secrets.
 * Synchronous access fits Android's `javax.net.ssl.X509TrustManager` handshake callbacks.
 */
internal interface FingerprintStore {
    fun save(deviceId: String, normalizedSha256Hex: String)
    fun get(deviceId: String): String?
    fun remove(deviceId: String)
}

/**
 * App-private [SharedPreferences]-backed [FingerprintStore].
 *
 * SHA-256 certificate fingerprints are **public hashes**, NOT secrets.
 */
internal class SharedPreferencesFingerprintStore(
    private val preferences: SharedPreferences,
) : FingerprintStore {
    override fun save(deviceId: String, normalizedSha256Hex: String) {
        preferences.edit { putString(deviceId, normalizedSha256Hex) }
    }

    override fun get(deviceId: String): String? =
        preferences.getString(deviceId, null)

    override fun remove(deviceId: String) {
        preferences.edit { remove(deviceId) }
    }
}

private const val SHA256_HEX_LENGTH = 64

/**
 * Normalizes a SHA-256 certificate fingerprint hex string by stripping colons and whitespace,
 * lowercasing, and validating that exactly 64 hexadecimal characters remain.
 *
 * Returns `null` if [raw] is not a valid SHA-256 hex digest.
 */
fun normalizeSha256Hex(raw: String): String? {
    val cleaned = buildString(raw.length) {
        for (ch in raw) {
            if (ch != ':' && !ch.isWhitespace()) {
                append(ch)
            }
        }
    }.lowercase(Locale.ROOT)

    if (cleaned.length != SHA256_HEX_LENGTH) return null
    if (!cleaned.all { it in '0'..'9' || it in 'a'..'f' }) return null
    return cleaned
}
