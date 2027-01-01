package com.pocketpilot.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cast
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pocketpilot.app.R
import com.pocketpilot.app.ui.CapabilityUiState
import com.pocketpilot.app.ui.CastFeedback
import com.pocketpilot.app.ui.components.CapabilityCard
import com.pocketpilot.app.ui.components.CastDeviceCard
import com.pocketpilot.app.ui.components.CastErrorBanner
import com.pocketpilot.app.ui.components.CastFeedbackBanner
import com.pocketpilot.app.ui.components.CastMediaPickerCard
import com.pocketpilot.app.ui.components.CastNowPlayingCard
import com.pocketpilot.app.ui.components.ScreenMirrorCard
import com.pocketpilot.core.cast.CastDeviceInfo
import com.pocketpilot.core.cast.CastSessionState

private const val CAST_SECTION_TRANSITION_MS = 200

@Composable
fun CastScreen(
    capabilityState: CapabilityUiState,
    castSessionState: CastSessionState,
    discoveredDevices: List<CastDeviceInfo>,
    selectedDevice: CastDeviceInfo?,
    isScanning: Boolean,
    isServerRunning: Boolean,
    castFeedback: CastFeedback?,
    onRecheck: () -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onSelectDevice: (String) -> Unit,
    onDisconnectDevice: () -> Unit,
    onMediaSelected: (uriString: String) -> Unit,
    onPickerUnavailable: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (positionMs: Long) -> Unit,
    onStopPlayback: () -> Unit,
    onClearFeedback: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val showMediaPicker = selectedDevice != null ||
        castSessionState is CastSessionState.Connected ||
        castSessionState is CastSessionState.Preparing ||
        castSessionState is CastSessionState.Playing
    val showNowPlaying = castSessionState is CastSessionState.Preparing ||
        castSessionState is CastSessionState.Playing
    val sessionError = castSessionState as? CastSessionState.Error

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ScreenHeader(
            title = stringResource(R.string.cast_header_title),
            subtitle = stringResource(R.string.cast_header_subtitle),
            sectionLabel = stringResource(R.string.cast_m3_section_label),
        )

        CapabilityCard(
            title = stringResource(R.string.cast_check_title),
            icon = Icons.Outlined.Cast,
            state = capabilityState,
            onRecheck = onRecheck,
        )

        if (castFeedback != null) {
            CastFeedbackBanner(
                feedback = castFeedback,
                onDismiss = onClearFeedback,
            )
        }

        if (sessionError != null && (castFeedback == null || castFeedback.message != sessionError.reason)) {
            CastErrorBanner(
                reason = sessionError.reason,
                nextStep = sessionError.nextStep,
            )
        }

        CastDeviceCard(
            sessionState = castSessionState,
            discoveredDevices = discoveredDevices,
            selectedDevice = selectedDevice,
            isScanning = isScanning,
            isServerRunning = isServerRunning,
            onStartScan = onStartScan,
            onStopScan = onStopScan,
            onSelectDevice = onSelectDevice,
            onDisconnect = onDisconnectDevice,
        )

        AnimatedVisibility(
            visible = showNowPlaying,
            enter = fadeIn(animationSpec = tween(CAST_SECTION_TRANSITION_MS)),
            exit = fadeOut(animationSpec = tween(CAST_SECTION_TRANSITION_MS)),
        ) {
            CastNowPlayingCard(
                sessionState = castSessionState,
                onTogglePlayPause = onTogglePlayPause,
                onSeekTo = onSeekTo,
                onStop = onStopPlayback,
            )
        }

        AnimatedVisibility(
            visible = showMediaPicker,
            enter = fadeIn(animationSpec = tween(CAST_SECTION_TRANSITION_MS)),
            exit = fadeOut(animationSpec = tween(CAST_SECTION_TRANSITION_MS)),
        ) {
            CastMediaPickerCard(
                onMediaSelected = onMediaSelected,
                onPickerUnavailable = onPickerUnavailable,
            )
        }

        ScreenMirrorCard()

        Spacer(modifier = Modifier.height(8.dp))
    }
}
