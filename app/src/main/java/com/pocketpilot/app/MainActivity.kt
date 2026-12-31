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
                    onRefreshTablet = viewModel::refreshTabletCapability,
                    onRefreshTv = viewModel::refreshTvCapability,
                    onRefreshCast = viewModel::refreshCastCapability,
                    onBluetoothPermissionGranted = viewModel::onBluetoothPermissionGranted,
                    onBluetoothPermissionDenied = viewModel::onBluetoothPermissionDenied,
                    onThemeModeSelected = viewModel::setThemeMode,
                    onDevicePickerOpenChange = viewModel::setDevicePickerOpen,
                    onThemeSheetOpenChange = viewModel::setThemeSheetOpen,
                    onSelectDevice = viewModel::selectDevice,
                )
            }
        }
    }
}
