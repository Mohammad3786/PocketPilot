package com.pocketpilot.app.ui.components

import androidx.compose.animation.AnimatedContent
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
import androidx.compose.material.icons.automirrored.outlined.BluetoothSearching
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.BluetoothConnected
import androidx.compose.material.icons.outlined.BluetoothDisabled
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.TabletAndroid
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.pocketpilot.app.ui.TabletFeedback
import com.pocketpilot.app.ui.TabletFeedbackKind
import com.pocketpilot.app.ui.theme.PocketPilotTheme
import com.pocketpilot.core.hid.BondedHidHost
import com.pocketpilot.core.hid.HidState

@Composable
fun TabletHidStatusCard(
    hidState: HidState,
    canStartHid: Boolean,
    bondedDevices: List<BondedHidHost>,
    onStartHid: () -> Unit,
    onStopHid: () -> Unit,
    onMakeDiscoverable: () -> Unit,
    onRefreshBondedDevices: () -> Unit,
    onConnectTablet: (BondedHidHost) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val semantic = PocketPilotTheme.semanticColors

    val badge = when (hidState) {
        HidState.Idle -> HidBadgeSpec(
            label = stringResource(R.string.hid_badge_idle),
            container = semantic.neutralContainer,
            content = semantic.onNeutralContainer,
            icon = Icons.Outlined.Bluetooth,
        )
        HidState.Registering -> HidBadgeSpec(
            label = stringResource(R.string.hid_badge_registering),
            container = semantic.infoContainer,
            content = semantic.onInfoContainer,
            icon = Icons.AutoMirrored.Outlined.BluetoothSearching,
        )
        HidState.Ready -> HidBadgeSpec(
            label = stringResource(R.string.hid_badge_ready),
            container = semantic.successContainer,
            content = semantic.onSuccessContainer,
            icon = Icons.Outlined.Bluetooth,
        )
        is HidState.Connecting -> HidBadgeSpec(
            label = stringResource(R.string.hid_badge_connecting),
            container = semantic.infoContainer,
            content = semantic.onInfoContainer,
            icon = Icons.AutoMirrored.Outlined.BluetoothSearching,
        )
        is HidState.Connected -> HidBadgeSpec(
            label = stringResource(R.string.hid_badge_connected),
            container = semantic.successContainer,
            content = semantic.onSuccessContainer,
            icon = Icons.Outlined.BluetoothConnected,
        )
        is HidState.Unavailable -> HidBadgeSpec(
            label = stringResource(R.string.hid_badge_unavailable),
            container = semantic.warningContainer,
            content = semantic.onWarningContainer,
            icon = Icons.Outlined.BluetoothDisabled,
        )
        is HidState.Error -> HidBadgeSpec(
            label = stringResource(R.string.hid_badge_error),
            container = semantic.errorContainer,
            content = semantic.onErrorContainer,
            icon = Icons.Outlined.ErrorOutline,
        )
    }

    val statusCd = stringResource(R.string.hid_status_cd, badge.label)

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
                        heading()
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

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.hid_status_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    HidStatusBadge(spec = badge)
                }
            }

            AnimatedContent(
                targetState = hidState,
                transitionSpec = {
                    fadeIn(animationSpec = tween(200)) togetherWith
                        fadeOut(animationSpec = tween(200))
                },
                label = "hidState",
            ) { current ->
                when (current) {
                    HidState.Idle -> HidDetailBox(
                        reason = stringResource(R.string.hid_idle_reason),
                        nextStep = stringResource(R.string.hid_idle_next_step),
                    )
                    HidState.Registering -> HidProgressRow(
                        message = stringResource(R.string.hid_registering_message),
                    )
                    HidState.Ready -> HidDetailBox(
                        reason = stringResource(R.string.hid_ready_reason),
                        nextStep = stringResource(R.string.hid_ready_next_step),
                    )
                    is HidState.Connecting -> HidProgressRow(
                        message = stringResource(R.string.hid_connecting_message, current.deviceName),
                    )
                    is HidState.Connected -> Unit
                    is HidState.Unavailable -> HidDetailBox(
                        reason = current.reason,
                        nextStep = current.nextStep,
                        isLiveRegion = true,
                    )
                    is HidState.Error -> HidDetailBox(
                        reason = current.reason,
                        nextStep = current.nextStep,
                        isLiveRegion = true,
                    )
                }
            }

            when (hidState) {
                HidState.Idle,
                is HidState.Unavailable,
                is HidState.Error,
                -> {
                    if (canStartHid) {
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onStartHid()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.hid_action_start),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
                HidState.Registering,
                HidState.Ready,
                is HidState.Connecting,
                -> {
                    OutlinedButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onStopHid()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.StopCircle,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.hid_action_stop),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
                is HidState.Connected -> Unit
            }

            if (canStartHid && (hidState is HidState.Ready || hidState is HidState.Idle)) {
                FilledTonalButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onMakeDiscoverable()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Visibility,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.hid_action_discoverable),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }

                PairedDevicesSection(
                    devices = bondedDevices,
                    canConnect = hidState is HidState.Ready,
                    onRefresh = onRefreshBondedDevices,
                    onConnect = onConnectTablet,
                )
            }
        }
    }
}

@Composable
private fun PairedDevicesSection(
    devices: List<BondedHidHost>,
    canConnect: Boolean,
    onRefresh: () -> Unit,
    onConnect: (BondedHidHost) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val refreshCd = stringResource(R.string.hid_paired_refresh_cd)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.hid_paired_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            TextButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onRefresh()
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = refreshCd },
            ) {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.hid_paired_refresh),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }

        if (!canConnect && devices.isNotEmpty()) {
            Text(
                text = stringResource(R.string.hid_paired_start_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (devices.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.hid_paired_empty_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.hid_paired_empty_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                devices.forEach { host ->
                    val connectCd = stringResource(R.string.hid_paired_connect_cd, host.name)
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
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.TabletAndroid,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = host.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = host.address.takeLast(5),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Button(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onConnect(host)
                                },
                                enabled = canConnect,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .semantics { contentDescription = connectCd },
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.device_action_connect),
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

@Composable
fun ConnectedTabletBanner(
    deviceName: String,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val semantic = PocketPilotTheme.semanticColors

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = semantic.successContainer,
                contentColor = semantic.onSuccessContainer,
            ) {
                Icon(
                    imageVector = Icons.Outlined.BluetoothConnected,
                    contentDescription = null,
                    modifier = Modifier
                        .padding(10.dp)
                        .size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.hid_connected_banner_title, deviceName),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.hid_connected_banner_subtitle),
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
                    text = stringResource(R.string.hid_action_disconnect),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
fun TabletFeedbackBanner(
    feedback: TabletFeedback,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = PocketPilotTheme.semanticColors
    val isError = feedback.kind == TabletFeedbackKind.ERROR
    val container = if (isError) semantic.errorContainer else semantic.warningContainer
    val content = if (isError) semantic.onErrorContainer else semantic.onWarningContainer
    val icon = if (isError) Icons.Outlined.ErrorOutline else Icons.Outlined.WarningAmber

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(14.dp),
        color = container,
        contentColor = content,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = feedback.message,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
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

@Composable
private fun HidDetailBox(
    reason: String,
    nextStep: String,
    isLiveRegion: Boolean = false,
) {
    Column(
        modifier = if (isLiveRegion) {
            Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        } else {
            Modifier
        },
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = reason,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.capability_next_step_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = nextStep,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun HidProgressRow(message: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(vertical = 6.dp),
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(20.dp),
            strokeWidth = 2.5.dp,
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun HidStatusBadge(spec: HidBadgeSpec) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = spec.container,
        contentColor = spec.content,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = spec.icon,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = spec.label,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

private data class HidBadgeSpec(
    val label: String,
    val container: Color,
    val content: Color,
    val icon: ImageVector,
)
