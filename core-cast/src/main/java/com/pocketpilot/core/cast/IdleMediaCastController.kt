package com.pocketpilot.core.cast

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Honest Milestone 0 implementation of [MediaCastController].
 * Always stays [CastSessionState.Idle]: no HTTP server is started and no files are exposed.
 */
@Singleton
class IdleMediaCastController @Inject constructor() : MediaCastController {

    private val _sessionState = MutableStateFlow<CastSessionState>(CastSessionState.Idle)
    override val sessionState: StateFlow<CastSessionState> = _sessionState.asStateFlow()

    override suspend fun stop() {
        _sessionState.value = CastSessionState.Idle
    }
}
