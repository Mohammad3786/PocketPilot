package com.pocketpilot.app.ui

import androidx.compose.runtime.Immutable
import com.pocketpilot.core.data.model.CapabilityReport

@Immutable
sealed interface CapabilityUiState {
    data object Loading : CapabilityUiState

    data class Ready(
        val report: CapabilityReport,
    ) : CapabilityUiState

    data class Error(
        val reason: String,
        val nextStep: String,
    ) : CapabilityUiState
}
