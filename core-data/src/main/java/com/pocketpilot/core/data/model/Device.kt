package com.pocketpilot.core.data.model

enum class DeviceType {
    TABLET,
    TV,
}

/**
 * Non-secret device metadata persisted in DataStore.
 * Pairing keys/certificates belong exclusively in Android Keystore via DeviceKeyStore.
 */
data class SavedDevice(
    val id: String,
    val name: String,
    val type: DeviceType,
    val addressHint: String,
)
