package com.pocketpilot.core.hid

import com.pocketpilot.core.data.model.CapabilityReport

/**
 * Checks whether this Android device supports acting as a Bluetooth HID keyboard/mouse.
 */
interface HidCapabilityChecker {
    fun checkBluetoothAndHid(): CapabilityReport
}
