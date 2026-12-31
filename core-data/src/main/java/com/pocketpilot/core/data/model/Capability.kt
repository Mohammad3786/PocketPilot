package com.pocketpilot.core.data.model

/**
 * Result classification for hardware and platform capability checks.
 */
enum class CapabilitySupport {
    SUPPORTED,
    UNSUPPORTED,
    DISABLED,
    PERMISSION_REQUIRED,
    UNKNOWN,
}

/**
 * Plain-language capability status shown to the user (aligned with PRD F8 error guidance).
 */
data class CapabilityReport(
    val id: String,
    val label: String,
    val support: CapabilitySupport,
    val reason: String,
    val nextStep: String,
)
