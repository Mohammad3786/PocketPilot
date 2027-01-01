package com.pocketpilot.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pocketpilot.app.R
import com.pocketpilot.app.ui.CapabilityUiState
import com.pocketpilot.app.ui.TvFeedback
import com.pocketpilot.app.ui.components.AddTvByIpDialog
import com.pocketpilot.app.ui.components.CapabilityCard
import com.pocketpilot.app.ui.components.ConnectedTvBanner
import com.pocketpilot.app.ui.components.TvConnectionCard
import com.pocketpilot.app.ui.components.TvFeedbackBanner
import com.pocketpilot.app.ui.components.TvPairingDialog
import com.pocketpilot.app.ui.components.TvReconnectingBanner
import com.pocketpilot.app.ui.components.TvRemotePanel
import com.pocketpilot.app.ui.components.TvTypingPanel
import com.pocketpilot.core.data.model.SavedDevice
import com.pocketpilot.core.tv.DiscoveredTv
import com.pocketpilot.core.tv.TvConnectionState
import com.pocketpilot.core.tv.TvDeviceStatus
import com.pocketpilot.core.tv.TvKey
import com.pocketpilot.core.tv.TvPairingState

@Composable
fun TvScreen(
    capabilityState: CapabilityUiState,
    tvConnectionState: TvConnectionState,
    tvDeviceStatus: TvDeviceStatus,
    connectedDisplayName: String?,
    discoveredTvs: List<DiscoveredTv>,
    savedTvs: List<SavedDevice>,
    isScanning: Boolean,
    discoveryError: String?,
    pairingState: TvPairingState,
    isAddByIpOpen: Boolean,
    tvFeedback: TvFeedback?,
    isSendingText: Boolean,
    textSendSuccessVersion: Int,
    onRecheck: () -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onOpenAddByIp: () -> Unit,
    onDismissAddByIp: () -> Unit,
    onConfirmAddByIp: (name: String, host: String) -> Unit,
    onPairTv: (DiscoveredTv) -> Unit,
    onRepairTv: () -> Unit,
    onSubmitPairingCode: (String) -> Unit,
    onRetryPairing: () -> Unit,
    onCancelPairing: () -> Unit,
    onConnectSavedTv: (SavedDevice) -> Unit,
    onDisconnectTv: () -> Unit,
    onSendKey: (TvKey) -> Unit,
    onSendText: (String) -> Unit,
    onDismissFeedback: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ScreenHeader(
            title = stringResource(R.string.tv_header_title),
            subtitle = stringResource(R.string.tv_header_subtitle),
            sectionLabel = stringResource(R.string.tv_m2_section_label),
        )

        when (tvConnectionState) {
            is TvConnectionState.Connected -> {
                ConnectedTvBanner(
                    deviceName = connectedDisplayName ?: tvConnectionState.deviceName,
                    isPoweredOn = tvDeviceStatus.isPoweredOn,
                    onDisconnect = onDisconnectTv,
                )

                if (tvFeedback != null) {
                    TvFeedbackBanner(
                        feedback = tvFeedback,
                        onDismiss = onDismissFeedback,
                    )
                }

                TvRemotePanel(
                    enabled = true,
                    deviceStatus = tvDeviceStatus,
                    onSendKey = onSendKey,
                )

                TvTypingPanel(
                    enabled = true,
                    isSendingText = isSendingText,
                    isTextFieldActive = tvDeviceStatus.isTextFieldActive,
                    sendSuccessVersion = textSendSuccessVersion,
                    onSendText = onSendText,
                    onSendKey = onSendKey,
                )
            }
            is TvConnectionState.Reconnecting -> {
                TvReconnectingBanner(
                    deviceName = connectedDisplayName ?: tvConnectionState.deviceName,
                    attempt = tvConnectionState.attempt,
                    onDisconnect = onDisconnectTv,
                )

                if (tvFeedback != null) {
                    TvFeedbackBanner(
                        feedback = tvFeedback,
                        onDismiss = onDismissFeedback,
                    )
                }

                TvRemotePanel(
                    enabled = false,
                    deviceStatus = tvDeviceStatus,
                    onSendKey = onSendKey,
                )

                TvTypingPanel(
                    enabled = false,
                    isSendingText = false,
                    isTextFieldActive = false,
                    sendSuccessVersion = textSendSuccessVersion,
                    onSendText = onSendText,
                    onSendKey = onSendKey,
                )
            }
            else -> {
                CapabilityCard(
                    title = stringResource(R.string.tv_check_title),
                    icon = Icons.Outlined.Wifi,
                    state = capabilityState,
                    onRecheck = onRecheck,
                )

                if (tvFeedback != null) {
                    TvFeedbackBanner(
                        feedback = tvFeedback,
                        onDismiss = onDismissFeedback,
                    )
                }

                TvConnectionCard(
                    connectionState = tvConnectionState,
                    discoveredTvs = discoveredTvs,
                    savedTvs = savedTvs,
                    isScanning = isScanning,
                    discoveryError = discoveryError,
                    onStartScan = onStartScan,
                    onStopScan = onStopScan,
                    onAddByIp = onOpenAddByIp,
                    onPairTv = onPairTv,
                    onRepairTv = onRepairTv,
                    onConnectSavedTv = onConnectSavedTv,
                    onDisconnect = onDisconnectTv,
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }

    TvPairingDialog(
        pairingState = pairingState,
        onSubmitCode = onSubmitPairingCode,
        onRetry = onRetryPairing,
        onCancel = onCancelPairing,
    )

    if (isAddByIpOpen) {
        AddTvByIpDialog(
            onConfirm = onConfirmAddByIp,
            onDismiss = onDismissAddByIp,
        )
    }
}
