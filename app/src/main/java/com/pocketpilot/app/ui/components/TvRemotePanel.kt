package com.pocketpilot.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.VolumeDown
import androidx.compose.material.icons.automirrored.outlined.VolumeMute
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pocketpilot.app.R
import com.pocketpilot.app.ui.theme.PocketPilotTheme
import com.pocketpilot.core.tv.TvDeviceStatus
import com.pocketpilot.core.tv.TvKey

/**
 * F3 Android TV remote panel. Shown only when connected (or disabled during brief reconnect).
 */
@Composable
fun TvRemotePanel(
    enabled: Boolean,
    deviceStatus: TvDeviceStatus,
    onSendKey: (TvKey) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val semantic = PocketPilotTheme.semanticColors

    val sendWithHaptic: (TvKey) -> Unit = { key ->
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onSendKey(key)
    }

    val volumeReadout: String? = when {
        deviceStatus.isMuted == true -> stringResource(R.string.tv_remote_muted)
        deviceStatus.volumeLevel != null && deviceStatus.volumeMax != null && deviceStatus.volumeMax!! > 0 ->
            stringResource(
                R.string.tv_remote_volume_readout,
                deviceStatus.volumeLevel!!,
                deviceStatus.volumeMax!!,
            )
        deviceStatus.volumeLevel != null ->
            stringResource(R.string.tv_remote_volume_level, deviceStatus.volumeLevel!!)
        else -> null
    }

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
            verticalArrangement = Arrangement.spacedBy(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.tv_remote_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
                if (volumeReadout != null) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (deviceStatus.isMuted == true) {
                            semantic.warningContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        contentColor = if (deviceStatus.isMuted == true) {
                            semantic.onWarningContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    ) {
                        Text(
                            text = volumeReadout,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            // Spacious circular D-pad with electric violet OK center
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 1.dp,
            ) {
                Box(
                    modifier = Modifier
                        .size(220.dp)
                        .padding(12.dp),
                ) {
                    DPadButton(
                        icon = Icons.Outlined.KeyboardArrowUp,
                        contentDescription = stringResource(R.string.tv_remote_up_cd),
                        enabled = enabled,
                        onClick = { sendWithHaptic(TvKey.UP) },
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                    DPadButton(
                        icon = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                        contentDescription = stringResource(R.string.tv_remote_left_cd),
                        enabled = enabled,
                        onClick = { sendWithHaptic(TvKey.LEFT) },
                        modifier = Modifier.align(Alignment.CenterStart),
                    )
                    DPadButton(
                        icon = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = stringResource(R.string.tv_remote_right_cd),
                        enabled = enabled,
                        onClick = { sendWithHaptic(TvKey.RIGHT) },
                        modifier = Modifier.align(Alignment.CenterEnd),
                    )
                    DPadButton(
                        icon = Icons.Outlined.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.tv_remote_down_cd),
                        enabled = enabled,
                        onClick = { sendWithHaptic(TvKey.DOWN) },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )

                    val okCd = stringResource(R.string.tv_remote_ok_cd)
                    Button(
                        onClick = { sendWithHaptic(TvKey.OK) },
                        enabled = enabled,
                        shape = CircleShape,
                        contentPadding = PaddingValues(0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = Modifier
                            .size(72.dp)
                            .align(Alignment.Center)
                            .semantics { contentDescription = okCd },
                    ) {
                        Text(
                            text = stringResource(R.string.tv_remote_ok),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                            ),
                        )
                    }
                }
            }

            // Back / Home / Power
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                RemoteActionButton(
                    icon = Icons.AutoMirrored.Outlined.ArrowBack,
                    label = stringResource(R.string.tv_remote_back),
                    enabled = enabled,
                    onClick = { sendWithHaptic(TvKey.BACK) },
                    modifier = Modifier.weight(1f),
                )
                RemoteActionButton(
                    icon = Icons.Outlined.Home,
                    label = stringResource(R.string.tv_remote_home),
                    enabled = enabled,
                    onClick = { sendWithHaptic(TvKey.HOME) },
                    modifier = Modifier.weight(1f),
                )
                RemoteActionButton(
                    icon = Icons.Outlined.PowerSettingsNew,
                    label = stringResource(R.string.tv_remote_power),
                    enabled = enabled,
                    isDestructiveTint = true,
                    onClick = { sendWithHaptic(TvKey.POWER) },
                    modifier = Modifier.weight(1f),
                )
            }

            // Vol - / Mute / Vol +
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val volDownCd = stringResource(R.string.tv_remote_vol_down_cd)
                val volUpCd = stringResource(R.string.tv_remote_vol_up_cd)
                RemoteActionButton(
                    icon = Icons.AutoMirrored.Outlined.VolumeDown,
                    label = stringResource(R.string.tv_remote_vol_down),
                    contentDescription = volDownCd,
                    enabled = enabled,
                    onClick = { sendWithHaptic(TvKey.VOLUME_DOWN) },
                    modifier = Modifier.weight(1f),
                )
                RemoteActionButton(
                    icon = if (deviceStatus.isMuted == true) {
                        Icons.AutoMirrored.Outlined.VolumeOff
                    } else {
                        Icons.AutoMirrored.Outlined.VolumeMute
                    },
                    label = stringResource(R.string.tv_remote_mute),
                    enabled = enabled,
                    isActiveTint = deviceStatus.isMuted == true,
                    onClick = { sendWithHaptic(TvKey.MUTE) },
                    modifier = Modifier.weight(1f),
                )
                RemoteActionButton(
                    icon = Icons.AutoMirrored.Outlined.VolumeUp,
                    label = stringResource(R.string.tv_remote_vol_up),
                    contentDescription = volUpCd,
                    enabled = enabled,
                    onClick = { sendWithHaptic(TvKey.VOLUME_UP) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun DPadButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilledTonalIconButton(
        onClick = onClick,
        enabled = enabled,
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        modifier = modifier.size(56.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(30.dp),
        )
    }
}

@Composable
private fun RemoteActionButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    isDestructiveTint: Boolean = false,
    isActiveTint: Boolean = false,
) {
    val semantic = PocketPilotTheme.semanticColors
    val colors = when {
        isDestructiveTint -> ButtonDefaults.filledTonalButtonColors(
            containerColor = semantic.errorContainer,
            contentColor = semantic.onErrorContainer,
        )
        isActiveTint -> ButtonDefaults.filledTonalButtonColors(
            containerColor = semantic.warningContainer,
            contentColor = semantic.onWarningContainer,
        )
        else -> ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
        )
    }

    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        colors = colors,
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
        modifier = modifier
            .heightIn(min = 52.dp)
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                },
            ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
        )
    }
}
