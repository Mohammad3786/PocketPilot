package com.pocketpilot.core.cast

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Honest idle implementation of [MediaCastController] kept for Milestone 0 unit tests.
 * Always stays [CastSessionState.Idle]: no HTTP server is started and no files are exposed.
 */
@Singleton
class IdleMediaCastController @Inject constructor() : MediaCastController {

    private val _sessionState = MutableStateFlow<CastSessionState>(CastSessionState.Idle)
    override val sessionState: StateFlow<CastSessionState> = _sessionState.asStateFlow()

    private val _discoveredDevices = MutableStateFlow<List<CastDeviceInfo>>(emptyList())
    override val discoveredDevices: StateFlow<List<CastDeviceInfo>> = _discoveredDevices.asStateFlow()

    private val _selectedDevice = MutableStateFlow<CastDeviceInfo?>(null)
    override val selectedDevice: StateFlow<CastDeviceInfo?> = _selectedDevice.asStateFlow()

    private val _isServerRunning = MutableStateFlow(false)
    override val isServerRunning: StateFlow<Boolean> = _isServerRunning.asStateFlow()

    override fun startDeviceDiscovery() = Unit

    override fun stopDeviceDiscovery() = Unit

    override fun selectDevice(deviceId: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("Cast playback is disabled in idle mode."))

    override fun disconnectDevice() {
        _selectedDevice.value = null
        _sessionState.value = CastSessionState.Idle
    }

    override suspend fun castLocalMedia(uriString: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("Cast playback is disabled in idle mode."))

    override suspend fun togglePlayPause(): Result<Unit> =
        Result.failure(IllegalStateException("Nothing is currently playing."))

    override suspend fun seekTo(positionMs: Long): Result<Unit> =
        Result.failure(IllegalStateException("Nothing is currently playing."))

    override suspend fun stop() {
        _isServerRunning.value = false
        _sessionState.value = CastSessionState.Idle
    }
}
