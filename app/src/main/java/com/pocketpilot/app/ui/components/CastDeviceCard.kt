package com.pocketpilot.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cast
import androidx.compose.material.icons.outlined.CastConnected
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pocketpilot.app.R
import com.pocketpilot.app.ui.CastFeedback
import com.pocketpilot.app.ui.CastFeedbackKind
import com.pocketpilot.app.ui.theme.PocketPilotTheme
import com.pocketpilot.core.cast.CastDeviceInfo
import com.pocketpilot.core.cast.CastSessionState

private const val CAST_STATE_TRANSITION_MS = 200

@Composable
fun CastDeviceCard(
    sessionState: CastSessionState,
    discoveredDevices: List<CastDeviceInfo>,
    selectedDevice: CastDeviceInfo?,
    isScanning: Boolean,
    isServerRunning: Boolean,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onSelectDevice: (String) -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val semantic = PocketPilotTheme.semanticColors

    val badge = when (sessionState) {
        CastSessionState.Idle -> CastBadgeSpec(
            label = stringResource(R.string.cast_badge_idle),
            container = semantic.neutralContainer,
            content = semantic.onNeutralContainer,
            icon = Icons.Outlined.Cast,
        )
        is CastSessionState.Connecting -> CastBadgeSpec(
            label = stringResource(R.string.cast_badge_connecting),
            container = semantic.infoContainer,
            content = semantic.onInfoContainer,
            icon = Icons.Outlined.Cast,
        )
        is CastSessionState.Connected -> CastBadgeSpec(
            label = stringResource(R.string.cast_badge_connected),
            container = semantic.successContainer,
            content = semantic.onSuccessContainer,
            icon = Icons.Outlined.CastConnected,
        )
        is CastSessionState.Preparing -> CastBadgeSpec(
            label = stringResource(R.string.cast_badge_preparing),
            container = semantic.infoContainer,
            content = semantic.onInfoContainer,
            icon = Icons.Outlined.CastConnected,
        )
        is CastSessionState.Playing -> CastBadgeSpec(
            label = stringResource(R.string.cast_badge_playing),
            container = semantic.successContainer,
            content = semantic.onSuccessContainer,
            icon = Icons.Outlined.CastConnected,
        )
        is CastSessionState.Error -> CastBadgeSpec(
            label = stringResource(R.string.cast_badge_error),
            container = semantic.errorContainer,
            content = semantic.onErrorContainer,
            icon = Icons.Outlined.ErrorOutline,
        )
    }

    val statusCd = stringResource(R.string.cast_status_cd, badge.label)
    val isSessionActive = sessionState is CastSessionState.Connected ||
        sessionState is CastSessionState.Preparing ||
        sessionState is CastSessionState.Playing ||
        sessionState is CastSessionState.Connecting

    ElevatedCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) {
                        contentDescription = statusCd
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    Icon(
                        imageVector = badge.icon,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(10.dp)
                            .size(22.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.cast_devices_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                )
                CastStatusBadge(spec = badge)
            }

            // Privacy transparency chip: visible ONLY while the single-file local HTTP server runs.
            AnimatedVisibility(
                visible = isServerRunning,
                enter = fadeIn(animationSpec = tween(CAST_STATE_TRANSITION_MS)),
                exit = fadeOut(animationSpec = tween(CAST_STATE_TRANSITION_MS)),
            ) {
                val activeCd = stringResource(R.string.cast_local_server_active_cd)
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = semantic.infoContainer,
                    contentColor = semantic.onInfoContainer,
                    modifier = Modifier.semantics(mergeDescendants = true) {
                        contentDescription = activeCd
                        liveRegion = LiveRegionMode.Polite
                    },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Sensors,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(R.string.cast_local_server_active),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }

            // Active / selected Cast TV summary
            AnimatedContent(
                targetState = sessionState,
                transitionSpec = {
                    fadeIn(animationSpec = tween(CAST_STATE_TRANSITION_MS)) togetherWith
                        fadeOut(animationSpec = tween(CAST_STATE_TRANSITION_MS))
                },
                label = "castSessionSummary",
            ) { state ->
                val activeName = when (state) {
                    is CastSessionState.Connecting -> state.deviceName
                    is CastSessionState.Connected -> state.deviceName
                    is CastSessionState.Preparing,
                    is CastSessionState.Playing,
                    -> selectedDevice?.name
                    CastSessionState.Idle,
                    is CastSessionState.Error,
                    -> selectedDevice?.takeIf { it.isConnected }?.name
                }

                if (activeName != null && (isSessionActive || selectedDevice?.isConnected == true)) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (state is CastSessionState.Connecting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.5.dp,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.CastConnected,
                                    contentDescription = null,
                                    tint = semantic.onSuccessContainer,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = activeName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (state is CastSessionState.Connecting) {
                                        stringResource(R.string.cast_connecting_message, activeName)
                                    } else {
                                        stringResource(R.string.cast_connected_subtitle)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onDisconnect()
                                },
                                modifier = Modifier.heightIn(min = 48.dp),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.LinkOff,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.cast_action_disconnect),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }
                    }
                }
            }

            // Scan / Refresh and Stop scan controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (isScanning) {
                    FilledTonalButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onStopScan()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.cast_action_stop_scan),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                } else {
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onStartScan()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(
                            imageVector = if (discoveredDevices.isEmpty()) {
                                Icons.Outlined.Search
                            } else {
                                Icons.Outlined.Refresh
                            },
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(
                                if (discoveredDevices.isEmpty()) {
                                    R.string.cast_action_scan
                                } else {
                                    R.string.cast_action_refresh
                                },
                            ),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            if (discoveredDevices.isEmpty()) {
                Text(
                    text = stringResource(
                        if (isScanning) {
                            R.string.cast_devices_scanning
                        } else {
                            R.string.cast_devices_empty
                        },
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    discoveredDevices.forEach { device ->
                        val isCurrentConnected = device.isConnected ||
                            (selectedDevice?.id == device.id && isSessionActive)
                        val connectCd = stringResource(R.string.cast_action_connect_cd, device.name)

                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Tv,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = device.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (device.description.isNotBlank()) {
                                        Text(
                                            text = device.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                if (isCurrentConnected) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = semantic.successContainer,
                                        contentColor = semantic.onSuccessContainer,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.cast_badge_connected),
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        )
                                    }
                                } else {
                                    FilledTonalButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onSelectDevice(device.id)
                                        },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .semantics { contentDescription = connectCd },
                                        shape = RoundedCornerShape(12.dp),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.cast_action_connect),
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CastErrorBanner(
    reason: String,
    nextStep: String?,
    modifier: Modifier = Modifier,
    onDismiss: (() -> Unit)? = null,
    isWarning: Boolean = false,
) {
    val semantic = PocketPilotTheme.semanticColors
    val container = if (isWarning) semantic.warningContainer else semantic.errorContainer
    val content = if (isWarning) semantic.onWarningContainer else semantic.onErrorContainer
    val icon = if (isWarning) Icons.Outlined.WarningAmber else Icons.Outlined.ErrorOutline

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(16.dp),
        color = container,
        contentColor = content,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 16.dp,
                    top = 12.dp,
                    bottom = 12.dp,
                    end = if (onDismiss != null) 4.dp else 16.dp,
                ),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(20.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = reason,
                    style = MaterialTheme.typography.titleSmall,
                )
                if (!nextStep.isNullOrBlank()) {
                    Text(
                        text = nextStep,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            if (onDismiss != null) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.action_dismiss),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun CastFeedbackBanner(
    feedback: CastFeedback,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CastErrorBanner(
        reason = feedback.message,
        nextStep = feedback.nextStep,
        onDismiss = onDismiss,
        isWarning = feedback.kind == CastFeedbackKind.WARNING,
        modifier = modifier,
    )
}

@Composable
private fun CastStatusBadge(spec: CastBadgeSpec) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = spec.container,
        contentColor = spec.content,
    ) {
        Text(
            text = spec.label,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

private data class CastBadgeSpec(
    val label: String,
    val container: Color,
    val content: Color,
    val icon: ImageVector,
)
