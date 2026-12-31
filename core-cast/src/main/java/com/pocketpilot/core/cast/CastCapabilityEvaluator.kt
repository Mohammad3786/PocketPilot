package com.pocketpilot.core.cast

import com.pocketpilot.core.data.model.CapabilityReport
import com.pocketpilot.core.data.model.CapabilitySupport

const val CAST_READINESS_CAPABILITY_ID = "cast_readiness"
const val CAST_READINESS_CAPABILITY_LABEL = "Local media Cast readiness"

/**
 * Pure JVM evaluator for local network readiness required by Cast media playback.
 * Note: Milestone 0 performs only a read-only network check; no HTTP server runs and no files are exposed.
 */
fun evaluateCastCapability(
    hasConnectivityService: Boolean,
    hasActiveNetwork: Boolean,
    hasWifiTransport: Boolean,
    hasEthernetTransport: Boolean,
): CapabilityReport {
    if (!hasConnectivityService) {
        return CapabilityReport(
            id = CAST_READINESS_CAPABILITY_ID,
            label = CAST_READINESS_CAPABILITY_LABEL,
            support = CapabilitySupport.UNSUPPORTED,
            reason = "Network connectivity service is unavailable on this phone.",
            nextStep = "Casting local media requires an Android phone with local network connectivity support.",
        )
    }

    if (!hasActiveNetwork) {
        return CapabilityReport(
            id = CAST_READINESS_CAPABILITY_ID,
            label = CAST_READINESS_CAPABILITY_LABEL,
            support = CapabilitySupport.DISABLED,
            reason = "No active network connection was detected.",
            nextStep = "Turn on Wi-Fi and connect your phone to your home Wi-Fi network, then check again.",
        )
    }

    if (!hasWifiTransport && !hasEthernetTransport) {
        return CapabilityReport(
            id = CAST_READINESS_CAPABILITY_ID,
            label = CAST_READINESS_CAPABILITY_LABEL,
            support = CapabilitySupport.DISABLED,
            reason = "Cast devices live on your home network, not on cellular or other external networks.",
            nextStep = "Connect your phone to the same home Wi-Fi network as your TV, then check again.",
        )
    }

    val transportLabel = when {
        hasWifiTransport && hasEthernetTransport -> "Wi-Fi and Ethernet are"
        hasWifiTransport -> "Wi-Fi is"
        else -> "Ethernet is"
    }

    return CapabilityReport(
        id = CAST_READINESS_CAPABILITY_ID,
        label = CAST_READINESS_CAPABILITY_LABEL,
        support = CapabilitySupport.SUPPORTED,
        reason = "$transportLabel connected and ready for local network casting. Local media casting and the system screen-mirroring shortcut arrive in Milestone 3; no local server runs in Milestone 0.",
        nextStep = "No action needed right now; casting controls will be enabled in Milestone 3.",
    )
}
