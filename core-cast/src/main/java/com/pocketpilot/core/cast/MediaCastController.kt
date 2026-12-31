package com.pocketpilot.core.cast

import kotlinx.coroutines.flow.StateFlow

sealed interface CastSessionState {
    data object Idle : CastSessionState
    data object Preparing : CastSessionState
    data class Playing(val title: String, val isPaused: Boolean) : CastSessionState
    data class Error(val reason: String, val nextStep: String) : CastSessionState
}

/**
 * Contract for local media casting (implemented in Milestone 3).
 * Security invariant: local HTTP server runs only while casting, serves only the chosen file
 * via an unguessable URL, and shuts down immediately when casting stops.
 */
interface MediaCastController {
    val sessionState: StateFlow<CastSessionState>
    suspend fun stop()
}
