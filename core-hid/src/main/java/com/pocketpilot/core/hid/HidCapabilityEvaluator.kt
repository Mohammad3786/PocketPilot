package com.pocketpilot.core.hid

import com.pocketpilot.core.data.model.CapabilityReport
import com.pocketpilot.core.data.model.CapabilitySupport

const val HID_CAPABILITY_ID = "bluetooth_hid"
const val HID_CAPABILITY_LABEL = "Bluetooth keyboard & mouse (HID)"

private const val API_LEVEL_HID_DEVICE = 28 // Android 9 (P) introduced BluetoothHidDevice
private const val API_LEVEL_BLUETOOTH_CONNECT = 31 // Android 12 (S) introduced BLUETOOTH_CONNECT

/**
 * Pure JVM evaluator for Bluetooth HID keyboard/mouse capability.
 */
fun evaluateHidCapability(
    apiLevel: Int,
    hasBluetoothHardware: Boolean,
    hasBluetoothConnectPermission: Boolean,
    hasAdapter: Boolean,
    isBluetoothEnabled: Boolean?,
    securityExceptionThrown: Boolean = false,
): CapabilityReport {
    if (!hasBluetoothHardware) {
        return CapabilityReport(
            id = HID_CAPABILITY_ID,
            label = HID_CAPABILITY_LABEL,
            support = CapabilitySupport.UNSUPPORTED,
            reason = "This phone does not have Bluetooth hardware support.",
            nextStep = "Bluetooth keyboard and mouse control requires a phone with Bluetooth.",
        )
    }

    if (apiLevel >= API_LEVEL_BLUETOOTH_CONNECT && !hasBluetoothConnectPermission) {
        return CapabilityReport(
            id = HID_CAPABILITY_ID,
            label = HID_CAPABILITY_LABEL,
            support = CapabilitySupport.PERMISSION_REQUIRED,
            reason = "Nearby devices (Bluetooth) permission is required to check Bluetooth status.",
            nextStep = "Allow Nearby devices permission when prompted, then check again.",
        )
    }

    if (securityExceptionThrown) {
        return CapabilityReport(
            id = HID_CAPABILITY_ID,
            label = HID_CAPABILITY_LABEL,
            support = CapabilitySupport.PERMISSION_REQUIRED,
            reason = "Android blocked access to Bluetooth state due to missing permission.",
            nextStep = "Enable Nearby devices permission in app settings, then check again.",
        )
    }

    if (!hasAdapter) {
        return CapabilityReport(
            id = HID_CAPABILITY_ID,
            label = HID_CAPABILITY_LABEL,
            support = CapabilitySupport.UNSUPPORTED,
            reason = "No Bluetooth adapter is available on this phone.",
            nextStep = "Bluetooth keyboard and mouse control cannot be used on this device.",
        )
    }

    if (isBluetoothEnabled == null) {
        return CapabilityReport(
            id = HID_CAPABILITY_ID,
            label = HID_CAPABILITY_LABEL,
            support = CapabilitySupport.UNKNOWN,
            reason = "Bluetooth state could not be read right now (it may be turning on or off).",
            nextStep = "Wait a moment, confirm Bluetooth is on in system settings, and check again.",
        )
    }

    if (!isBluetoothEnabled) {
        return CapabilityReport(
            id = HID_CAPABILITY_ID,
            label = HID_CAPABILITY_LABEL,
            support = CapabilitySupport.DISABLED,
            reason = "Bluetooth is turned off.",
            nextStep = "Turn on Bluetooth in system settings, then check again.",
        )
    }

    if (apiLevel < API_LEVEL_HID_DEVICE) {
        return CapabilityReport(
            id = HID_CAPABILITY_ID,
            label = HID_CAPABILITY_LABEL,
            support = CapabilitySupport.UNSUPPORTED,
            reason = "This Android version does not include the Bluetooth HID Device API (requires Android 9 or newer).",
            nextStep = "Use a phone running Android 9 (API 28) or newer for Bluetooth keyboard and mouse control.",
        )
    }

    return CapabilityReport(
        id = HID_CAPABILITY_ID,
        label = HID_CAPABILITY_LABEL,
        support = CapabilitySupport.SUPPORTED,
        reason = "Bluetooth is on and the Android HID Device API is available. Live HID profile host registration will be confirmed on the phone during Milestone 1 pairing.",
        nextStep = "No action needed right now; tablet pairing arrives in Milestone 1.",
    )
}
