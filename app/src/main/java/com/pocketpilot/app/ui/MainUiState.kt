package com.pocketpilot.app.ui

import androidx.compose.runtime.Immutable
import com.pocketpilot.core.data.model.SavedDevice
import com.pocketpilot.core.data.model.ThemeMode
import com.pocketpilot.core.hid.BondedHidHost
import com.pocketpilot.core.hid.HidState

enum class TabletInputMode {
    KEYBOARD,
    TOUCHPAD,
}

enum class TabletFeedbackKind {
    WARNING,
    ERROR,
}

@Immutable
data class TabletFeedback(
    val kind: TabletFeedbackKind,
    val message: String,
)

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
    val hidState: HidState = HidState.Idle,
    val bondedDevices: List<BondedHidHost> = emptyList(),
    val tabletInputMode: TabletInputMode = TabletInputMode.KEYBOARD,
    val tabletFeedback: TabletFeedback? = null,
    val isDragLocked: Boolean = false,
    val isSendingText: Boolean = false,
    val textSendSuccessVersion: Int = 0,
) {
    val selectedDevice: SavedDevice?
        get() = savedDevices.firstOrNull { it.id == selectedDeviceId }
}
