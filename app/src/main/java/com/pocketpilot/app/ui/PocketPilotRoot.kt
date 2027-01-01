package com.pocketpilot.app.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.pocketpilot.app.ui.components.DevicePickerSheet
import com.pocketpilot.app.ui.components.ThemePickerSheet
import com.pocketpilot.app.ui.components.TopDeviceBar
import com.pocketpilot.app.ui.screens.CastScreen
import com.pocketpilot.app.ui.screens.TabletScreen
import com.pocketpilot.app.ui.screens.TvScreen
import com.pocketpilot.core.data.model.SavedDevice
import com.pocketpilot.core.data.model.ThemeMode
import com.pocketpilot.core.hid.BondedHidHost
import com.pocketpilot.core.hid.HidMouseButton
import com.pocketpilot.core.hid.HidShortcut
import com.pocketpilot.core.hid.HidSpecialKey
import com.pocketpilot.core.hid.HidState
import com.pocketpilot.core.tv.DiscoveredTv
import com.pocketpilot.core.tv.TvConnectionState
import com.pocketpilot.core.tv.TvKey

private const val TRANSITION_DURATION_MS = 200

@Composable
fun PocketPilotRoot(
    uiState: MainUiState,
    onResumeRefresh: () -> Unit,
    onRefreshTablet: () -> Unit,
    onRefreshTv: () -> Unit,
    onRefreshCast: () -> Unit,
    onBluetoothPermissionGranted: () -> Unit,
    onBluetoothPermissionDenied: () -> Unit,
    onDiscoverableDenied: () -> Unit,
    onDiscoverableFailed: () -> Unit,
    onOpenSettingsFailed: () -> Unit,
    onStartHid: () -> Unit,
    onStopHid: () -> Unit,
    onRefreshBondedDevices: () -> Unit,
    onConnectTablet: (BondedHidHost) -> Unit,
    onConnectSavedTablet: (SavedDevice, currentRoute: String?) -> Unit,
    onDisconnectTablet: () -> Unit,
    onStartTvDiscovery: () -> Unit,
    onStopTvDiscovery: () -> Unit,
    onAddTvByIpOpenChange: (Boolean) -> Unit,
    onBeginManualTvPairing: (name: String, host: String) -> Unit,
    onBeginTvPairing: (DiscoveredTv) -> Unit,
    onRepairActiveTv: () -> Unit,
    onSubmitTvPairingCode: (String) -> Unit,
    onRetryTvPairing: () -> Unit,
    onCancelTvPairing: () -> Unit,
    onConnectTv: (SavedDevice, fromDevicePicker: Boolean, currentRoute: String?) -> Unit,
    onDisconnectTv: () -> Unit,
    onSendTvKey: (TvKey) -> Unit,
    onSendTvText: (String) -> Unit,
    onDismissTvFeedback: () -> Unit,
    onStartCastDiscovery: () -> Unit,
    onStopCastDiscovery: () -> Unit,
    onSelectCastDevice: (String) -> Unit,
    onDisconnectCastDevice: () -> Unit,
    onCastSelectedMedia: (String) -> Unit,
    onCastPickerUnavailable: () -> Unit,
    onToggleCastPlayPause: () -> Unit,
    onSeekCastTo: (Long) -> Unit,
    onStopCastPlayback: () -> Unit,
    onClearCastFeedback: () -> Unit,
    onDismissSnackbar: () -> Unit,
    onRenameDevice: (String, String) -> Unit,
    onForgetDevice: (String) -> Unit,
    onInputModeChange: (TabletInputMode) -> Unit,
    onDismissFeedback: () -> Unit,
    onSendText: (String) -> Unit,
    onSendKey: (HidSpecialKey) -> Unit,
    onSendShortcut: (HidShortcut) -> Unit,
    onMouseMove: (Int, Int) -> Unit,
    onMouseClick: (HidMouseButton) -> Unit,
    onMouseScroll: (Int) -> Unit,
    onDragLockChange: (Boolean) -> Unit,
    onThemeModeSelected: (ThemeMode) -> Unit,
    onDevicePickerOpenChange: (Boolean) -> Unit,
    onThemeSheetOpenChange: (Boolean) -> Unit,
    onSelectDevice: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val currentRoute = currentDestination?.route
    val haptic = LocalHapticFeedback.current
    val snackbarHostState = remember { SnackbarHostState() }

    val navigateToRoute: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    // M1-OBS-03: Surface transient connect hints when user triggers Connect from another tab.
    LaunchedEffect(uiState.snackbarMessage?.id) {
        val pending = uiState.snackbarMessage ?: return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = pending.message,
            actionLabel = pending.actionLabel,
            withDismissAction = pending.actionLabel == null,
            duration = SnackbarDuration.Short,
        )
        if (result == SnackbarResult.ActionPerformed && pending.targetRoute != null) {
            navigateToRoute(pending.targetRoute)
        }
        onDismissSnackbar()
    }

    // BUG-07: Refresh capabilities and paired devices when returning from system settings.
    var hasResumedOnce by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (hasResumedOnce) {
            onResumeRefresh()
        } else {
            hasResumedOnce = true
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopDeviceBar(
                selectedDevice = uiState.selectedDevice,
                themeMode = uiState.themeMode,
                onDevicePickerClick = { onDevicePickerOpenChange(true) },
                onThemeClick = { onThemeSheetOpenChange(true) },
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                PocketPilotDestination.entries.forEach { destination ->
                    val selected = currentDestination?.hierarchy?.any {
                        it.route == destination.route
                    } == true
                    val label = stringResource(destination.labelRes)
                    val description = stringResource(destination.contentDescriptionRes)

                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            navigateToRoute(destination.route)
                        },
                        icon = {
                            Icon(
                                imageVector = if (selected) {
                                    destination.selectedIcon
                                } else {
                                    destination.unselectedIcon
                                },
                                contentDescription = null,
                            )
                        },
                        label = {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        },
                        modifier = Modifier.semantics {
                            contentDescription = description
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedTextColor = MaterialTheme.colorScheme.onSurface,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    )
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = PocketPilotDestination.TABLET.route,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            enterTransition = { fadeIn(animationSpec = tween(TRANSITION_DURATION_MS)) },
            exitTransition = { fadeOut(animationSpec = tween(TRANSITION_DURATION_MS)) },
            popEnterTransition = { fadeIn(animationSpec = tween(TRANSITION_DURATION_MS)) },
            popExitTransition = { fadeOut(animationSpec = tween(TRANSITION_DURATION_MS)) },
        ) {
            composable(PocketPilotDestination.TABLET.route) {
                val connectedHid = uiState.hidState as? HidState.Connected
                val tabletDisplayName = connectedHid?.let {
                    uiState.displayNameFor(it.deviceAddress, it.deviceName)
                }
                TabletScreen(
                    capabilityState = uiState.tabletCapability,
                    bluetoothPermissionDenied = uiState.bluetoothPermissionDenied,
                    hidState = uiState.hidState,
                    connectedDeviceName = tabletDisplayName,
                    bondedDevices = uiState.bondedDevices,
                    tabletInputMode = uiState.tabletInputMode,
                    tabletFeedback = uiState.tabletFeedback,
                    isDragLocked = uiState.isDragLocked,
                    isSendingText = uiState.isSendingText,
                    textSendSuccessVersion = uiState.textSendSuccessVersion,
                    onRecheck = onRefreshTablet,
                    onPermissionGranted = onBluetoothPermissionGranted,
                    onPermissionDenied = onBluetoothPermissionDenied,
                    onDiscoverableDenied = onDiscoverableDenied,
                    onDiscoverableFailed = onDiscoverableFailed,
                    onOpenSettingsFailed = onOpenSettingsFailed,
                    onStartHid = onStartHid,
                    onStopHid = onStopHid,
                    onRefreshBondedDevices = onRefreshBondedDevices,
                    onConnectTablet = onConnectTablet,
                    onDisconnectTablet = onDisconnectTablet,
                    onInputModeChange = onInputModeChange,
                    onDismissFeedback = onDismissFeedback,
                    onSendText = onSendText,
                    onSendKey = onSendKey,
                    onSendShortcut = onSendShortcut,
                    onMouseMove = onMouseMove,
                    onMouseClick = onMouseClick,
                    onMouseScroll = onMouseScroll,
                    onDragLockChange = onDragLockChange,
                )
            }
            composable(PocketPilotDestination.TV.route) {
                val tvFallbackName = when (val s = uiState.tvConnectionState) {
                    is TvConnectionState.Connected -> s.deviceName
                    is TvConnectionState.Reconnecting -> s.deviceName
                    else -> null
                }
                val tvDisplayName = tvFallbackName?.let { fallback ->
                    uiState.displayNameFor(uiState.activeTvDeviceId.orEmpty(), fallback)
                }
                TvScreen(
                    capabilityState = uiState.tvCapability,
                    tvConnectionState = uiState.tvConnectionState,
                    tvDeviceStatus = uiState.tvDeviceStatus,
                    connectedDisplayName = tvDisplayName,
                    discoveredTvs = uiState.discoveredTvs,
                    savedTvs = uiState.savedTvs,
                    isScanning = uiState.isTvScanning,
                    discoveryError = uiState.tvDiscoveryError,
                    pairingState = uiState.tvPairingState,
                    isAddByIpOpen = uiState.isAddTvByIpOpen,
                    tvFeedback = uiState.tvFeedback,
                    isSendingText = uiState.isSendingTvText,
                    textSendSuccessVersion = uiState.tvTextSendSuccessVersion,
                    onRecheck = onRefreshTv,
                    onStartScan = onStartTvDiscovery,
                    onStopScan = onStopTvDiscovery,
                    onOpenAddByIp = { onAddTvByIpOpenChange(true) },
                    onDismissAddByIp = { onAddTvByIpOpenChange(false) },
                    onConfirmAddByIp = onBeginManualTvPairing,
                    onPairTv = onBeginTvPairing,
                    onRepairTv = onRepairActiveTv,
                    onSubmitPairingCode = onSubmitTvPairingCode,
                    onRetryPairing = onRetryTvPairing,
                    onCancelPairing = onCancelTvPairing,
                    onConnectSavedTv = { device -> onConnectTv(device, false, currentRoute) },
                    onDisconnectTv = onDisconnectTv,
                    onSendKey = onSendTvKey,
                    onSendText = onSendTvText,
                    onDismissFeedback = onDismissTvFeedback,
                )
            }
            composable(PocketPilotDestination.CAST.route) {
                val castLifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(castLifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_START -> onStartCastDiscovery()
                            Lifecycle.Event.ON_STOP -> onStopCastDiscovery()
                            else -> Unit
                        }
                    }
                    castLifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        castLifecycleOwner.lifecycle.removeObserver(observer)
                        onStopCastDiscovery()
                    }
                }

                CastScreen(
                    capabilityState = uiState.castCapability,
                    castSessionState = uiState.castSessionState,
                    discoveredDevices = uiState.discoveredCastDevices,
                    selectedDevice = uiState.selectedCastDevice,
                    isScanning = uiState.isCastScanning,
                    isServerRunning = uiState.isCastServerRunning,
                    castFeedback = uiState.castFeedback,
                    onRecheck = onRefreshCast,
                    onStartScan = onStartCastDiscovery,
                    onStopScan = onStopCastDiscovery,
                    onSelectDevice = onSelectCastDevice,
                    onDisconnectDevice = onDisconnectCastDevice,
                    onMediaSelected = onCastSelectedMedia,
                    onPickerUnavailable = onCastPickerUnavailable,
                    onTogglePlayPause = onToggleCastPlayPause,
                    onSeekTo = onSeekCastTo,
                    onStopPlayback = onStopCastPlayback,
                    onClearFeedback = onClearCastFeedback,
                )
            }
        }
    }

    if (uiState.isDevicePickerOpen) {
        val connectedTabletAddress = (uiState.hidState as? HidState.Connected)?.deviceAddress
        DevicePickerSheet(
            savedDevices = uiState.savedDevices,
            selectedDeviceId = uiState.selectedDeviceId,
            connectedTabletAddress = connectedTabletAddress,
            connectedTvId = uiState.connectedTvDeviceId,
            onSelectDevice = onSelectDevice,
            onConnectTablet = { device -> onConnectSavedTablet(device, currentRoute) },
            onDisconnectTablet = onDisconnectTablet,
            onConnectTv = { device -> onConnectTv(device, true, currentRoute) },
            onDisconnectTv = onDisconnectTv,
            onRenameDevice = onRenameDevice,
            onForgetDevice = onForgetDevice,
            onDismiss = { onDevicePickerOpenChange(false) },
        )
    }

    if (uiState.isThemeSheetOpen) {
        ThemePickerSheet(
            currentThemeMode = uiState.themeMode,
            onSelectTheme = onThemeModeSelected,
            onDismiss = { onThemeSheetOpenChange(false) },
        )
    }
}
