package com.pocketpilot.core.cast

import com.pocketpilot.core.data.model.CapabilityReport

/**
 * Checks whether this phone is connected to a local network suitable for casting media.
 */
interface CastCapabilityChecker {
    fun checkCastReadiness(): CapabilityReport
}
