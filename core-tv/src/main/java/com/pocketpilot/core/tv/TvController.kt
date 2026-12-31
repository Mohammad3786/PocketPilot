package com.pocketpilot.core.tv

import com.pocketpilot.core.data.model.SavedDevice
import kotlinx.coroutines.flow.StateFlow

sealed interface TvConnectionState {
    data object Disconnected : TvConnectionState
    data object Connecting : TvConnectionState
    data class Connected(val deviceName: String) : TvConnectionState
    data class Error(val reason: String, val nextStep: String) : TvConnectionState
}

enum class TvKey {
    UP,
    DOWN,
    LEFT,
    RIGHT,
    OK,
    BACK,
    HOME,
    VOLUME_UP,
    VOLUME_DOWN,
    MUTE,
    POWER,
}

/**
 * Brand-agnostic TV controller contract. Each TV platform implements this interface
 * so new brands can be added without modifying UI screens.
 */
interface TvController {
    val connectionState: StateFlow<TvConnectionState>
    suspend fun connect(device: SavedDevice): Result<Unit>
    suspend fun disconnect()
    suspend fun sendKey(key: TvKey): Result<Unit>

    /** Implementations must never log typed text. */
    suspend fun sendText(text: String): Result<Unit>
}
