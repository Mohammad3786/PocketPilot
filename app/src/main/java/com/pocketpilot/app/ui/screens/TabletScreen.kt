package com.pocketpilot.app.ui.screens

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.pocketpilot.app.R
import com.pocketpilot.app.ui.CapabilityUiState
import com.pocketpilot.app.ui.TabletFeedback
import com.pocketpilot.app.ui.TabletInputMode
import com.pocketpilot.app.ui.components.CapabilityCard
import com.pocketpilot.app.ui.components.ConnectedTabletBanner
import com.pocketpilot.app.ui.components.TabletFeedbackBanner
import com.pocketpilot.app.ui.components.TabletHidStatusCard
import com.pocketpilot.app.ui.components.TabletKeyboardPanel
import com.pocketpilot.app.ui.components.TabletTouchpadPanel
import com.pocketpilot.app.ui.theme.PocketPilotTheme
import com.pocketpilot.app.ui.theme.findActivity
import com.pocketpilot.core.data.model.CapabilitySupport
import com.pocketpilot.core.hid.BondedHidHost
import com.pocketpilot.core.hid.HidMouseButton
import com.pocketpilot.core.hid.HidShortcut
import com.pocketpilot.core.hid.HidSpecialKey
import com.pocketpilot.core.hid.HidState

private const val DISCOVERABLE_DURATION_SECONDS = 120
private const val MODE_TRANSITION_MS = 200

@Composable
fun TabletScreen(
    capabilityState: CapabilityUiState,
    bluetoothPermissionDenied: Boolean,
    hidState: HidState,
    connectedDeviceName: String?,
    bondedDevices: List<BondedHidHost>,
    tabletInputMode: TabletInputMode,
    tabletFeedback: TabletFeedback?,
    isDragLocked: Boolean,
    isSendingText: Boolean,
    textSendSuccessVersion: Int,
    onRecheck: () -> Unit,
    onPermissionGranted: () -> Unit,
    onPermissionDenied: () -> Unit,
    onDiscoverableDenied: () -> Unit,
    onDiscoverableFailed: () -> Unit,
    onOpenSettingsFailed: () -> Unit,
    onStartHid: () -> Unit,
    onStopHid: () -> Unit,
    onRefreshBondedDevices: () -> Unit,
    onConnectTablet: (BondedHidHost) -> Unit,
    onDisconnectTablet: () -> Unit,
    onInputModeChange: (TabletInputMode) -> Unit,
    onDismissFeedback: () -> Unit,
    onSendText: (String) -> Unit,
    onSendKey: (HidSpecialKey) -> Unit,
    onSendShortcut: (HidShortcut) -> Unit,
    onMouseMove: (Int, Int) -> Unit,
    onMouseClick: (HidMouseButton) -> Unit,
    onMouseScroll: (Int) -> Unit,
    onDragLockChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val activity = context.findActivity()

    val connectPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            onPermissionGranted()
        } else {
            onPermissionDenied()
        }
    }

    val discoverableLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        // System discoverable prompt returns RESULT_CANCELED or duration in seconds.
        onRefreshBondedDevices()
    }

    val launchDiscoverable: () -> Unit = {
        val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
            putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, DISCOVERABLE_DURATION_SECONDS)
        }
        try {
            discoverableLauncher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            onDiscoverableFailed()
        } catch (_: Exception) {
            onDiscoverableFailed()
        }
    }

    val advertisePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            launchDiscoverable()
        } else {
            onDiscoverableDenied()
        }
    }

    val onMakeDiscoverable: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val hasAdvertise = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_ADVERTISE,
            ) == PackageManager.PERMISSION_GRANTED
            if (hasAdvertise) {
                launchDiscoverable()
            } else {
                advertisePermissionLauncher.launch(Manifest.permission.BLUETOOTH_ADVERTISE)
            }
        } else {
            launchDiscoverable()
        }
    }

    val openAppSettings: () -> Unit = {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        )
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            onOpenSettingsFailed()
        } catch (_: Exception) {
            onOpenSettingsFailed()
        }
    }

    val requestPermissionAction: (() -> Unit)? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        { connectPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT) }
    } else {
        null
    }

    val isPermanentlyDenied = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        bluetoothPermissionDenied &&
        activity != null &&
        !ActivityCompat.shouldShowRequestPermissionRationale(
            activity,
            Manifest.permission.BLUETOOTH_CONNECT,
        )

    val canStartHid = capabilityState is CapabilityUiState.Ready &&
        capabilityState.report.support == CapabilitySupport.SUPPORTED

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ScreenHeader(
            title = stringResource(R.string.tablet_header_title),
            subtitle = stringResource(R.string.tablet_header_subtitle),
            sectionLabel = stringResource(R.string.tablet_m1_section_label),
        )

        if (hidState is HidState.Connected) {
            ConnectedTabletBanner(
                deviceName = connectedDeviceName ?: hidState.deviceName,
                onDisconnect = onDisconnectTablet,
            )

            if (tabletFeedback != null) {
                TabletFeedbackBanner(
                    feedback = tabletFeedback,
                    onDismiss = onDismissFeedback,
                )
            }

            TabletInputModeSwitcher(
                selectedMode = tabletInputMode,
                onModeSelected = { mode ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onInputModeChange(mode)
                },
            )

            AnimatedContent(
                targetState = tabletInputMode,
                transitionSpec = {
                    fadeIn(animationSpec = tween(MODE_TRANSITION_MS)) togetherWith
                        fadeOut(animationSpec = tween(MODE_TRANSITION_MS))
                },
                label = "tabletInputMode",
            ) { mode ->
                when (mode) {
                    TabletInputMode.KEYBOARD -> TabletKeyboardPanel(
                        isSendingText = isSendingText,
                        sendSuccessVersion = textSendSuccessVersion,
                        onSendText = onSendText,
                        onSendKey = onSendKey,
                        onSendShortcut = onSendShortcut,
                    )
                    TabletInputMode.TOUCHPAD -> TabletTouchpadPanel(
                        isDragLocked = isDragLocked,
                        onMouseMove = onMouseMove,
                        onMouseClick = onMouseClick,
                        onMouseScroll = onMouseScroll,
                        onDragLockChange = onDragLockChange,
                    )
                }
            }
        } else {
            CapabilityCard(
                title = stringResource(R.string.tablet_check_title),
                icon = Icons.Outlined.Bluetooth,
                state = capabilityState,
                onRecheck = onRecheck,
                permissionActionLabel = stringResource(R.string.capability_action_grant_bluetooth),
                onRequestPermission = requestPermissionAction,
            )

            if (bluetoothPermissionDenied) {
                BluetoothPermissionDeniedBanner(
                    isPermanentlyDenied = isPermanentlyDenied,
                    onOpenSettings = openAppSettings,
                )
            }

            if (tabletFeedback != null) {
                TabletFeedbackBanner(
                    feedback = tabletFeedback,
                    onDismiss = onDismissFeedback,
                )
            }

            TabletHidStatusCard(
                hidState = hidState,
                canStartHid = canStartHid,
                bondedDevices = bondedDevices,
                onStartHid = onStartHid,
                onStopHid = onStopHid,
                onMakeDiscoverable = onMakeDiscoverable,
                onRefreshBondedDevices = onRefreshBondedDevices,
                onConnectTablet = onConnectTablet,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun TabletInputModeSwitcher(
    selectedMode: TabletInputMode,
    onModeSelected: (TabletInputMode) -> Unit,
) {
    val options = listOf(
        TabletInputMode.KEYBOARD to Pair(
            stringResource(R.string.tablet_mode_keyboard),
            Icons.Outlined.Keyboard,
        ),
        TabletInputMode.TOUCHPAD to Pair(
            stringResource(R.string.tablet_mode_touchpad),
            Icons.Outlined.TouchApp,
        ),
    )

    SingleChoiceSegmentedButtonRow(
        modifier = Modifier.fillMaxWidth(),
    ) {
        options.forEachIndexed { index, (mode, meta) ->
            val (label, icon) = meta
            SegmentedButton(
                selected = selectedMode == mode,
                onClick = { onModeSelected(mode) },
                shape = SegmentedButtonDefaults.itemShape(
                    index = index,
                    count = options.size,
                ),
                icon = {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
                label = {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                    )
                },
                modifier = Modifier.heightIn(min = 48.dp),
            )
        }
    }
}

@Composable
private fun BluetoothPermissionDeniedBanner(
    isPermanentlyDenied: Boolean,
    onOpenSettings: () -> Unit,
) {
    val semantic = PocketPilotTheme.semanticColors
    val messageRes = if (isPermanentlyDenied) {
        R.string.permission_bt_permanently_denied_note
    } else {
        R.string.permission_bt_denied_note
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(14.dp),
        color = semantic.warningContainer,
        contentColor = semantic.onWarningContainer,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(messageRes),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            OutlinedButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.capability_action_open_settings),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
internal fun ScreenHeader(
    title: String,
    subtitle: String,
    sectionLabel: String = stringResource(R.string.capability_m0_section_label),
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = sectionLabel,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
