package com.pocketpilot.core.data.security

/**
 * Contract for hardware-backed pairing keys and TLS certificates stored in Android Keystore.
 * Secrets must never be stored as plain text in DataStore or logged.
 * Full implementation arrives with TV TLS pairing in Milestone 2.
 */
interface DeviceKeyStore {
    fun hasKey(alias: String): Boolean
    fun deleteKey(alias: String)
}
