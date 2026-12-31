package com.pocketpilot.app.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pocketpilot.app.R
import com.pocketpilot.app.ui.CapabilityUiState
import com.pocketpilot.app.ui.components.CapabilityCard
import com.pocketpilot.app.ui.components.ConnectionEmptyState
import com.pocketpilot.app.ui.theme.PocketPilotTheme

@Composable
fun TabletScreen(
    capabilityState: CapabilityUiState,
    bluetoothPermissionDenied: Boolean,
    onRecheck: () -> Unit,
    onPermissionGranted: () -> Unit,
    onPermissionDenied: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            onPermissionGranted()
        } else {
            onPermissionDenied()
        }
    }

    val requestPermissionAction: (() -> Unit)? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        { permissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT) }
    } else {
        null
    }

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
        )

        CapabilityCard(
            title = stringResource(R.string.tablet_check_title),
            icon = Icons.Outlined.Bluetooth,
            state = capabilityState,
            onRecheck = onRecheck,
            permissionActionLabel = stringResource(R.string.capability_action_grant_bluetooth),
            onRequestPermission = requestPermissionAction,
        )

        if (bluetoothPermissionDenied) {
            val semantic = PocketPilotTheme.semanticColors
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = semantic.warningContainer,
                contentColor = semantic.onWarningContainer,
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.permission_bt_denied_note),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }

        ConnectionEmptyState(
            milestoneLabel = stringResource(R.string.tablet_empty_milestone),
            title = stringResource(R.string.tablet_empty_title),
            body = stringResource(R.string.tablet_empty_body),
        )

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
internal fun ScreenHeader(
    title: String,
    subtitle: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.capability_m0_section_label),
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
