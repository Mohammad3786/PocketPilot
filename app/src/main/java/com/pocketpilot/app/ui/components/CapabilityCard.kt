package com.pocketpilot.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.PowerOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import com.pocketpilot.app.R
import com.pocketpilot.app.ui.CapabilityUiState
import com.pocketpilot.app.ui.theme.PocketPilotTheme
import com.pocketpilot.core.data.model.CapabilitySupport

@Composable
fun CapabilityCard(
    title: String,
    icon: ImageVector,
    state: CapabilityUiState,
    onRecheck: () -> Unit,
    modifier: Modifier = Modifier,
    permissionActionLabel: String? = null,
    onRequestPermission: (() -> Unit)? = null,
) {
    val haptic = LocalHapticFeedback.current
    val semantic = PocketPilotTheme.semanticColors

    val badgeSpec = when (state) {
        CapabilityUiState.Loading -> BadgeSpec(
            label = stringResource(R.string.capability_badge_loading),
            container = semantic.neutralContainer,
            content = semantic.onNeutralContainer,
            icon = null,
        )
        is CapabilityUiState.Error -> BadgeSpec(
            label = stringResource(R.string.capability_badge_error),
            container = semantic.errorContainer,
            content = semantic.onErrorContainer,
            icon = Icons.Outlined.ErrorOutline,
        )
        is CapabilityUiState.Ready -> when (state.report.support) {
            CapabilitySupport.SUPPORTED -> BadgeSpec(
                label = stringResource(R.string.capability_badge_supported),
                container = semantic.successContainer,
                content = semantic.onSuccessContainer,
                icon = Icons.Outlined.CheckCircle,
            )
            CapabilitySupport.DISABLED -> BadgeSpec(
                label = stringResource(R.string.capability_badge_disabled),
                container = semantic.warningContainer,
                content = semantic.onWarningContainer,
                icon = Icons.Outlined.PowerOff,
            )
            CapabilitySupport.PERMISSION_REQUIRED -> BadgeSpec(
                label = stringResource(R.string.capability_badge_permission),
                container = semantic.infoContainer,
                content = semantic.onInfoContainer,
                icon = Icons.Outlined.LockOpen,
            )
            CapabilitySupport.UNSUPPORTED -> BadgeSpec(
                label = stringResource(R.string.capability_badge_unsupported),
                container = semantic.errorContainer,
                content = semantic.onErrorContainer,
                icon = Icons.Outlined.WarningAmber,
            )
            CapabilitySupport.UNKNOWN -> BadgeSpec(
                label = stringResource(R.string.capability_badge_unknown),
                container = semantic.neutralContainer,
                content = semantic.onNeutralContainer,
                icon = Icons.AutoMirrored.Outlined.HelpOutline,
            )
        }
    }

    val statusCd = stringResource(R.string.capability_status_cd, title, badgeSpec.label)
    val shouldRequestPermission = state is CapabilityUiState.Ready &&
        state.report.support == CapabilitySupport.PERMISSION_REQUIRED &&
        onRequestPermission != null &&
        permissionActionLabel != null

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
                        imageVector = icon,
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
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    StatusBadge(spec = badgeSpec)
                }
            }

            AnimatedContent(
                targetState = state,
                transitionSpec = {
                    fadeIn(animationSpec = tween(200)) togetherWith
                        fadeOut(animationSpec = tween(200))
                },
                label = "capabilityState",
            ) { current ->
                when (current) {
                    CapabilityUiState.Loading -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(vertical = 8.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.5.dp,
                            )
                            Text(
                                text = stringResource(R.string.capability_checking),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    is CapabilityUiState.Ready -> {
                        CapabilityDetailBody(
                            reason = current.report.reason,
                            nextStep = current.report.nextStep,
                        )
                    }
                    is CapabilityUiState.Error -> {
                        CapabilityDetailBody(
                            reason = current.reason,
                            nextStep = current.nextStep,
                            isError = true,
                        )
                    }
                }
            }

            Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (shouldRequestPermission) {
                        onRequestPermission?.invoke()
                    } else {
                        onRecheck()
                    }
                },
                enabled = state !is CapabilityUiState.Loading,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Icon(
                    imageVector = if (shouldRequestPermission) {
                        Icons.Outlined.LockOpen
                    } else {
                        Icons.Outlined.Refresh
                    },
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (shouldRequestPermission) {
                        permissionActionLabel ?: stringResource(R.string.capability_action_recheck)
                    } else {
                        stringResource(R.string.capability_action_recheck)
                    },
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun CapabilityDetailBody(
    reason: String,
    nextStep: String,
    isError: Boolean = false,
) {
    Column(
        modifier = if (isError) {
            Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        } else {
            Modifier
        },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = reason,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.capability_next_step_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = nextStep,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun StatusBadge(spec: BadgeSpec) {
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
            if (spec.icon != null) {
                Icon(
                    imageVector = spec.icon,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = spec.label,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

private data class BadgeSpec(
    val label: String,
    val container: Color,
    val content: Color,
    val icon: ImageVector?,
)
