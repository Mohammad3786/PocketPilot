package com.pocketpilot.app.ui

import androidx.compose.runtime.Immutable
import com.pocketpilot.core.data.model.SavedDevice
import com.pocketpilot.core.data.model.ThemeMode

@Immutable
data class MainUiState(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val savedDevices: List<SavedDevice> = emptyList(),
    val tabletCapability: CapabilityUiState = CapabilityUiState.Loading,
    val tvCapability: CapabilityUiState = CapabilityUiState.Loading,
    val castCapability: CapabilityUiState = CapabilityUiState.Loading,
    val isDevicePickerOpen: Boolean = false,
    val isThemeSheetOpen: Boolean = false,
    val selectedDeviceId: String? = null,
    val bluetoothPermissionDenied: Boolean = false,
) {
    val selectedDevice: SavedDevice?
        get() = savedDevices.firstOrNull { it.id == selectedDeviceId }
}
