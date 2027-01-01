package com.pocketpilot.app.ui

import androidx.compose.runtime.Immutable
import com.pocketpilot.core.cast.CastDeviceInfo
import com.pocketpilot.core.cast.CastSessionState
import com.pocketpilot.core.data.model.DeviceType
import com.pocketpilot.core.data.model.SavedDevice
import com.pocketpilot.core.data.model.ThemeMode
import com.pocketpilot.core.hid.BondedHidHost
import com.pocketpilot.core.hid.HidState
import com.pocketpilot.core.tv.DiscoveredTv
import com.pocketpilot.core.tv.TvConnectionState
import com.pocketpilot.core.tv.TvDeviceStatus
import com.pocketpilot.core.tv.TvPairingState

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

enum class TvFeedbackKind {
    WARNING,
    ERROR,
}

@Immutable
data class TvFeedback(
    val kind: TvFeedbackKind,
    val message: String,
)

enum class CastFeedbackKind {
    WARNING,
    ERROR,
}

@Immutable
data class CastFeedback(
    val kind: CastFeedbackKind,
    val message: String,
    val nextStep: String? = null,
)

@Immutable
data class TransientMessage(
    val id: Long,
    val message: String,
    val targetRoute: String? = null,
    val actionLabel: String? = null,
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
    val discoveredTvs: List<DiscoveredTv> = emptyList(),
    val isTvScanning: Boolean = false,
    val tvDiscoveryError: String? = null,
    val tvPairingState: TvPairingState = TvPairingState.Idle,
    val isAddTvByIpOpen: Boolean = false,
    val tvConnectionState: TvConnectionState = TvConnectionState.Disconnected,
    val tvDeviceStatus: TvDeviceStatus = TvDeviceStatus(),
    val activeTvDeviceId: String? = null,
    val tvFeedback: TvFeedback? = null,
    val isSendingTvText: Boolean = false,
    val tvTextSendSuccessVersion: Int = 0,
    val castSessionState: CastSessionState = CastSessionState.Idle,
    val discoveredCastDevices: List<CastDeviceInfo> = emptyList(),
    val selectedCastDevice: CastDeviceInfo? = null,
    val isCastServerRunning: Boolean = false,
    val isCastScanning: Boolean = false,
    val castFeedback: CastFeedback? = null,
    val snackbarMessage: TransientMessage? = null,
) {
    val selectedDevice: SavedDevice?
        get() = savedDevices.firstOrNull { it.id == selectedDeviceId }

    val savedTvs: List<SavedDevice>
        get() = savedDevices.filter { it.type == DeviceType.TV }

    val connectedTvDeviceId: String?
        get() = if (tvConnectionState is TvConnectionState.Connected) activeTvDeviceId else null

    /**
     * Resolves a user-renamed display name from [savedDevices] matching [address] (case-insensitive),
     * falling back to [fallback] if the device is not saved or its stored name is blank.
     */
    fun displayNameFor(address: String, fallback: String): String {
        if (address.isBlank()) return fallback
        val matched = savedDevices.firstOrNull { it.id.equals(address, ignoreCase = true) }
            ?: return fallback
        return matched.name.ifBlank { fallback }
    }
}
