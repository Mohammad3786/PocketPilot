package com.pocketpilot.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pocketpilot.app.R
import com.pocketpilot.app.ui.CapabilityUiState
import com.pocketpilot.app.ui.components.CapabilityCard
import com.pocketpilot.app.ui.components.ConnectionEmptyState

@Composable
fun TvScreen(
    capabilityState: CapabilityUiState,
    onRecheck: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ScreenHeader(
            title = stringResource(R.string.tv_header_title),
            subtitle = stringResource(R.string.tv_header_subtitle),
        )

        CapabilityCard(
            title = stringResource(R.string.tv_check_title),
            icon = Icons.Outlined.Wifi,
            state = capabilityState,
            onRecheck = onRecheck,
        )

        ConnectionEmptyState(
            milestoneLabel = stringResource(R.string.tv_empty_milestone),
            title = stringResource(R.string.tv_empty_title),
            body = stringResource(R.string.tv_empty_body),
        )

        Spacer(modifier = Modifier.height(8.dp))
    }
}
