package com.pocketpilot.core.tv

import com.pocketpilot.core.data.model.CapabilityReport

/**
 * Checks whether local Wi-Fi and Network Service Discovery (NSD) are ready for TV discovery.
 */
interface TvNetworkCapabilityChecker {
    fun checkWifiAndNsd(): CapabilityReport
}
