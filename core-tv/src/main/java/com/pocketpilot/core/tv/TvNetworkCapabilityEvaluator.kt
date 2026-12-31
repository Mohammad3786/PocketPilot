package com.pocketpilot.core.tv

import com.pocketpilot.core.data.model.CapabilityReport
import com.pocketpilot.core.data.model.CapabilitySupport

const val TV_WIFI_NSD_CAPABILITY_ID = "tv_wifi_nsd"
const val TV_WIFI_NSD_CAPABILITY_LABEL = "Wi-Fi & TV discovery (NSD)"

/**
 * Pure JVM evaluator for local Wi-Fi and NSD TV discovery capability.
 */
fun evaluateTvNetworkCapability(
    hasConnectivityService: Boolean,
    hasNsdService: Boolean,
    hasActiveNetwork: Boolean,
    hasWifiTransport: Boolean,
): CapabilityReport {
    if (!hasConnectivityService) {
        return CapabilityReport(
            id = TV_WIFI_NSD_CAPABILITY_ID,
            label = TV_WIFI_NSD_CAPABILITY_LABEL,
            support = CapabilitySupport.UNSUPPORTED,
            reason = "Network connectivity service is unavailable on this phone.",
            nextStep = "TV control requires an Android phone with Wi-Fi connectivity support.",
        )
    }

    if (!hasNsdService) {
        return CapabilityReport(
            id = TV_WIFI_NSD_CAPABILITY_ID,
            label = TV_WIFI_NSD_CAPABILITY_LABEL,
            support = CapabilitySupport.UNSUPPORTED,
            reason = "Local network service discovery (NSD) is unavailable on this phone.",
            nextStep = "Automatic TV discovery requires NSD support on this device.",
        )
    }

    if (!hasActiveNetwork) {
        return CapabilityReport(
            id = TV_WIFI_NSD_CAPABILITY_ID,
            label = TV_WIFI_NSD_CAPABILITY_LABEL,
            support = CapabilitySupport.DISABLED,
            reason = "No active network connection was detected.",
            nextStep = "Turn on Wi-Fi and connect your phone to the same home Wi-Fi network as your TV.",
        )
    }

    if (!hasWifiTransport) {
        return CapabilityReport(
            id = TV_WIFI_NSD_CAPABILITY_ID,
            label = TV_WIFI_NSD_CAPABILITY_LABEL,
            support = CapabilitySupport.DISABLED,
            reason = "Your phone must be on home Wi-Fi with the TV (not cellular only).",
            nextStep = "Connect your phone to the same home Wi-Fi network as your TV, then check again.",
        )
    }

    return CapabilityReport(
        id = TV_WIFI_NSD_CAPABILITY_ID,
        label = TV_WIFI_NSD_CAPABILITY_LABEL,
        support = CapabilitySupport.SUPPORTED,
        reason = "Wi-Fi is connected and local network discovery (NSD) is available. TV discovery and TLS pairing arrive in Milestone 2.",
        nextStep = "No action needed right now; TV pairing will be enabled in Milestone 2.",
    )
}
