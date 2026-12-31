package com.pocketpilot.core.tv

import kotlinx.coroutines.flow.StateFlow

/**
 * A TV discovered on the local Wi-Fi network via Network Service Discovery (mDNS).
 */
data class DiscoveredTv(
    val id: String,
    val name: String,
    val host: String,
    val port: Int,
)

/**
 * Pairing workflow state for Android TV Remote v2 (port 6467, 6-char hex code shown on TV).
 */
sealed interface TvPairingState {
    data object Idle : TvPairingState
    data class Connecting(val tvName: String) : TvPairingState
    data class AwaitingCode(val tvName: String, val host: String) : TvPairingState
    data class Verifying(val tvName: String) : TvPairingState
    data class Paired(val tv: DiscoveredTv) : TvPairingState
    data class Failed(val reason: String, val nextStep: String) : TvPairingState
}

/**
 * Live state reported back by the TV over Remote v2.
 */
data class TvDeviceStatus(
    val isPoweredOn: Boolean? = null,
    val volumeLevel: Int? = null,
    val volumeMax: Int? = null,
    val isMuted: Boolean? = null,
    val isTextFieldActive: Boolean = false,
)

/**
 * Brand-agnostic TV discovery contract.
 */
interface TvDiscovery {
    val discoveredTvs: StateFlow<List<DiscoveredTv>>
    val isScanning: StateFlow<Boolean>
    val discoveryError: StateFlow<String?>

    fun startDiscovery()
    fun stopDiscovery()
}

/**
 * Brand-agnostic TV pairing contract.
 * Security invariant: pairing codes must never be logged.
 */
interface TvPairingController {
    val pairingState: StateFlow<TvPairingState>

    suspend fun beginPairing(tv: DiscoveredTv): Result<Unit>
    suspend fun submitPairingCode(code: String): Result<Unit>
    fun cancelPairing()
}
