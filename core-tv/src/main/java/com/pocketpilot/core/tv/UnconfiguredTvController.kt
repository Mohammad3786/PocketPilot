package com.pocketpilot.core.tv

import com.pocketpilot.core.data.model.SavedDevice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Honest Milestone 0 implementation of [TvController].
 * Remains disconnected, never logs typed text, and never reports fake success.
 */
@Singleton
class UnconfiguredTvController @Inject constructor() : TvController {

    private val _connectionState = MutableStateFlow<TvConnectionState>(TvConnectionState.Disconnected)
    override val connectionState: StateFlow<TvConnectionState> = _connectionState.asStateFlow()

    private val _deviceStatus = MutableStateFlow(TvDeviceStatus())
    override val deviceStatus: StateFlow<TvDeviceStatus> = _deviceStatus.asStateFlow()

    override suspend fun connect(device: SavedDevice): Result<Unit> =
        Result.failure(UnsupportedOperationException(UNAVAILABLE_MESSAGE))

    override suspend fun disconnect() {
        _connectionState.value = TvConnectionState.Disconnected
    }

    override suspend fun sendKey(key: TvKey): Result<Unit> =
        Result.failure(UnsupportedOperationException(UNAVAILABLE_MESSAGE))

    override suspend fun sendText(text: String): Result<Unit> =
        Result.failure(UnsupportedOperationException(UNAVAILABLE_MESSAGE))

    internal companion object {
        const val UNAVAILABLE_MESSAGE = "TV control is not available in Milestone 0."
    }
}
