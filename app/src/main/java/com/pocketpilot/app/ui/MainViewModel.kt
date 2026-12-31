package com.pocketpilot.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pocketpilot.core.cast.CastCapabilityChecker
import com.pocketpilot.core.data.model.CapabilityReport
import com.pocketpilot.core.data.model.CapabilitySupport
import com.pocketpilot.core.data.model.ThemeMode
import com.pocketpilot.core.data.repository.DeviceRepository
import com.pocketpilot.core.data.repository.SettingsRepository
import com.pocketpilot.core.hid.HidCapabilityChecker
import com.pocketpilot.core.tv.TvNetworkCapabilityChecker
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class MainViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val deviceRepository: DeviceRepository,
    private val hidCapabilityChecker: HidCapabilityChecker,
    private val tvNetworkCapabilityChecker: TvNetworkCapabilityChecker,
    private val castCapabilityChecker: CastCapabilityChecker,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        observeSettings()
        observeDevices()
        refreshCapabilities()
    }

    private fun observeSettings() {
        viewModelScope.launch {
            settingsRepository.themeMode
                .catch { emit(ThemeMode.DARK) }
                .collect { mode ->
                    _uiState.update { it.copy(themeMode = mode) }
                }
        }
    }

    private fun observeDevices() {
        viewModelScope.launch {
            deviceRepository.savedDevices
                .catch { emit(emptyList()) }
                .collect { devices ->
                    _uiState.update { state ->
                        val validSelection = state.selectedDeviceId?.takeIf { selectedId ->
                            devices.any { it.id == selectedId }
                        }
                        state.copy(
                            savedDevices = devices,
                            selectedDeviceId = validSelection,
                        )
                    }
                }
        }
    }

    fun refreshCapabilities() {
        refreshTabletCapability()
        refreshTvCapability()
        refreshCastCapability()
    }

    fun refreshTabletCapability() {
        _uiState.update { it.copy(tabletCapability = CapabilityUiState.Loading) }
        viewModelScope.launch {
            val result = runCapabilityCheck { hidCapabilityChecker.checkBluetoothAndHid() }
            _uiState.update { state ->
                val clearDeniedBanner = result is CapabilityUiState.Ready &&
                    result.report.support != CapabilitySupport.PERMISSION_REQUIRED
                state.copy(
                    tabletCapability = result,
                    bluetoothPermissionDenied = if (clearDeniedBanner) false else state.bluetoothPermissionDenied,
                )
            }
        }
    }

    fun refreshTvCapability() {
        _uiState.update { it.copy(tvCapability = CapabilityUiState.Loading) }
        viewModelScope.launch {
            val result = runCapabilityCheck { tvNetworkCapabilityChecker.checkWifiAndNsd() }
            _uiState.update { it.copy(tvCapability = result) }
        }
    }

    fun refreshCastCapability() {
        _uiState.update { it.copy(castCapability = CapabilityUiState.Loading) }
        viewModelScope.launch {
            val result = runCapabilityCheck { castCapabilityChecker.checkCastReadiness() }
            _uiState.update { it.copy(castCapability = result) }
        }
    }

    fun onBluetoothPermissionDenied() {
        _uiState.update { it.copy(bluetoothPermissionDenied = true) }
        refreshTabletCapability()
    }

    fun onBluetoothPermissionGranted() {
        _uiState.update { it.copy(bluetoothPermissionDenied = false) }
        refreshTabletCapability()
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            try {
                settingsRepository.setThemeMode(mode)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep UI responsive even if storage write unexpectedly fails.
                _uiState.update { it.copy(themeMode = mode) }
            }
        }
    }

    fun setDevicePickerOpen(open: Boolean) {
        _uiState.update { it.copy(isDevicePickerOpen = open) }
    }

    fun setThemeSheetOpen(open: Boolean) {
        _uiState.update { it.copy(isThemeSheetOpen = open) }
    }

    fun selectDevice(deviceId: String?) {
        _uiState.update { state ->
            val validId = deviceId?.takeIf { id -> state.savedDevices.any { it.id == id } }
            state.copy(
                selectedDeviceId = validId,
                isDevicePickerOpen = false,
            )
        }
    }

    private fun runCapabilityCheck(check: () -> CapabilityReport): CapabilityUiState {
        return try {
            CapabilityUiState.Ready(check())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CapabilityUiState.Error(
                reason = e.message?.takeIf { it.isNotBlank() }
                    ?: DEFAULT_ERROR_REASON,
                nextStep = DEFAULT_ERROR_NEXT_STEP,
            )
        }
    }

    companion object {
        const val DEFAULT_ERROR_REASON =
            "Could not complete the capability check because of an unexpected system error."
        const val DEFAULT_ERROR_NEXT_STEP =
            "Tap Re-check to try again. If this keeps happening, check your phone settings and restart the app."
    }
}
