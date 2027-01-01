package com.pocketpilot.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pocketpilot.app.ui.MainViewModel
import com.pocketpilot.app.ui.PocketPilotRoot
import com.pocketpilot.app.ui.theme.PocketPilotTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            PocketPilotTheme(themeMode = uiState.themeMode) {
                PocketPilotRoot(
                    uiState = uiState,
                    onResumeRefresh = {
                        viewModel.refreshCapabilities()
                        viewModel.refreshBondedDevices()
                    },
                    onRefreshTablet = viewModel::refreshTabletCapability,
                    onRefreshTv = viewModel::refreshTvCapability,
                    onRefreshCast = viewModel::refreshCastCapability,
                    onBluetoothPermissionGranted = viewModel::onBluetoothPermissionGranted,
                    onBluetoothPermissionDenied = viewModel::onBluetoothPermissionDenied,
                    onDiscoverableDenied = viewModel::onBluetoothDiscoverableDenied,
                    onDiscoverableFailed = viewModel::onBluetoothDiscoverableFailed,
                    onOpenSettingsFailed = viewModel::onOpenSettingsFailed,
                    onStartHid = viewModel::startHid,
                    onStopHid = viewModel::stopHid,
                    onRefreshBondedDevices = viewModel::refreshBondedDevices,
                    onConnectTablet = viewModel::connectTablet,
                    onConnectSavedTablet = viewModel::connectSavedTablet,
                    onDisconnectTablet = viewModel::disconnectTablet,
                    onStartTvDiscovery = viewModel::startTvDiscovery,
                    onStopTvDiscovery = viewModel::stopTvDiscovery,
                    onAddTvByIpOpenChange = viewModel::setAddTvByIpOpen,
                    onBeginManualTvPairing = viewModel::beginManualTvPairing,
                    onBeginTvPairing = viewModel::beginTvPairing,
                    onRepairActiveTv = viewModel::repairActiveTv,
                    onSubmitTvPairingCode = viewModel::submitTvPairingCode,
                    onRetryTvPairing = viewModel::retryLastTvPairing,
                    onCancelTvPairing = viewModel::cancelTvPairing,
                    onConnectTv = viewModel::connectTv,
                    onDisconnectTv = viewModel::disconnectTv,
                    onSendTvKey = viewModel::sendTvKey,
                    onSendTvText = viewModel::sendTvText,
                    onDismissTvFeedback = viewModel::dismissTvFeedback,
                    onStartCastDiscovery = viewModel::startCastDiscovery,
                    onStopCastDiscovery = viewModel::stopCastDiscovery,
                    onSelectCastDevice = viewModel::selectCastDevice,
                    onDisconnectCastDevice = viewModel::disconnectCastDevice,
                    onCastSelectedMedia = viewModel::castSelectedMedia,
                    onCastPickerUnavailable = viewModel::onCastPickerUnavailable,
                    onToggleCastPlayPause = viewModel::toggleCastPlayPause,
                    onSeekCastTo = viewModel::seekCastTo,
                    onStopCastPlayback = viewModel::stopCastPlayback,
                    onClearCastFeedback = viewModel::clearCastFeedback,
                    onDismissSnackbar = viewModel::dismissSnackbar,
                    onRenameDevice = viewModel::renameDevice,
                    onForgetDevice = viewModel::forgetDevice,
                    onInputModeChange = viewModel::setTabletInputMode,
                    onDismissFeedback = viewModel::dismissTabletFeedback,
                    onSendText = viewModel::sendTabletText,
                    onSendKey = viewModel::sendTabletKey,
                    onSendShortcut = viewModel::sendTabletShortcut,
                    onMouseMove = viewModel::sendTabletMouseMove,
                    onMouseClick = viewModel::sendTabletMouseClick,
                    onMouseScroll = viewModel::sendTabletMouseScroll,
                    onDragLockChange = viewModel::setDragLock,
                    onThemeModeSelected = viewModel::setThemeMode,
                    onDevicePickerOpenChange = viewModel::setDevicePickerOpen,
                    onThemeSheetOpenChange = viewModel::setThemeSheetOpen,
                    onSelectDevice = viewModel::selectDevice,
                )
            }
        }
    }
}
