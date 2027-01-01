package com.pocketpilot.core.cast

import kotlinx.coroutines.flow.StateFlow

/**
 * Discovered Google Cast target on the local home network.
 */
data class CastDeviceInfo(
    val id: String,
    val name: String,
    val description: String = "",
    val isConnected: Boolean = false,
)

/**
 * Supported local media types for the Google Cast Default Media Receiver.
 */
enum class CastMediaKind {
    PHOTO,
    VIDEO,
    AUDIO,
}

/**
 * User-selected local media item metadata (no file path leakage or plaintext URL secrets).
 */
data class CastMediaItem(
    val uriString: String,
    val title: String,
    val mimeType: String,
    val kind: CastMediaKind,
    val sizeBytes: Long? = null,
)

sealed interface CastSessionState {
    data object Idle : CastSessionState
    data class Connecting(val deviceName: String) : CastSessionState
    data class Connected(val deviceName: String) : CastSessionState
    data class Preparing(val title: String) : CastSessionState
    data class Playing(
        val title: String,
        val kind: CastMediaKind,
        val isPaused: Boolean,
        val positionMs: Long = 0L,
        val durationMs: Long = 0L,
    ) : CastSessionState
    data class Error(val reason: String, val nextStep: String) : CastSessionState
}

/**
 * Contract for local media casting via Google Cast Default Media Receiver (PRD F5).
 *
 * Security invariants:
 * - Local HTTP server runs ONLY while casting media.
 * - Serves ONLY the single user-selected file through an unguessable random URL token.
 * - Shuts down immediately when casting stops, disconnects, or fails.
 */
interface MediaCastController {
    val sessionState: StateFlow<CastSessionState>
    val discoveredDevices: StateFlow<List<CastDeviceInfo>>
    val selectedDevice: StateFlow<CastDeviceInfo?>
    val isServerRunning: StateFlow<Boolean>

    fun startDeviceDiscovery()
    fun stopDeviceDiscovery()

    fun selectDevice(deviceId: String): Result<Unit>
    fun disconnectDevice()

    suspend fun castLocalMedia(uriString: String): Result<Unit>
    suspend fun togglePlayPause(): Result<Unit>
    suspend fun seekTo(positionMs: Long): Result<Unit>
    suspend fun stop()
}
