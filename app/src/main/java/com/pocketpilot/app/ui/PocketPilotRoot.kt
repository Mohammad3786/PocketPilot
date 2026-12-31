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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import com.pocketpilot.core.data.model.ThemeMode

private const val TRANSITION_DURATION_MS = 200

@Composable
fun PocketPilotRoot(
    uiState: MainUiState,
    onRefreshTablet: () -> Unit,
    onRefreshTv: () -> Unit,
    onRefreshCast: () -> Unit,
    onBluetoothPermissionGranted: () -> Unit,
    onBluetoothPermissionDenied: () -> Unit,
    onThemeModeSelected: (ThemeMode) -> Unit,
    onDevicePickerOpenChange: (Boolean) -> Unit,
    onThemeSheetOpenChange: (Boolean) -> Unit,
    onSelectDevice: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val haptic = LocalHapticFeedback.current

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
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
                            navController.navigate(destination.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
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
                TabletScreen(
                    capabilityState = uiState.tabletCapability,
                    bluetoothPermissionDenied = uiState.bluetoothPermissionDenied,
                    onRecheck = onRefreshTablet,
                    onPermissionGranted = onBluetoothPermissionGranted,
                    onPermissionDenied = onBluetoothPermissionDenied,
                )
            }
            composable(PocketPilotDestination.TV.route) {
                TvScreen(
                    capabilityState = uiState.tvCapability,
                    onRecheck = onRefreshTv,
                )
            }
            composable(PocketPilotDestination.CAST.route) {
                CastScreen(
                    capabilityState = uiState.castCapability,
                    onRecheck = onRefreshCast,
                )
            }
        }
    }

    if (uiState.isDevicePickerOpen) {
        DevicePickerSheet(
            savedDevices = uiState.savedDevices,
            selectedDeviceId = uiState.selectedDeviceId,
            onSelectDevice = onSelectDevice,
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
