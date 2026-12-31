package com.pocketpilot.core.hid

import com.pocketpilot.core.data.model.CapabilitySupport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HidCapabilityEvaluatorTest {

    @Test
    fun missingBluetoothHardwareReturnsUnsupported() {
        val report = evaluateHidCapability(
            apiLevel = 34,
            hasBluetoothHardware = false,
            hasBluetoothConnectPermission = true,
            hasAdapter = false,
            isBluetoothEnabled = null,
        )

        assertEquals("bluetooth_hid", report.id)
        assertEquals("Bluetooth keyboard & mouse (HID)", report.label)
        assertEquals(CapabilitySupport.UNSUPPORTED, report.support)
        assertTrue(report.reason.isNotBlank())
        assertTrue(report.nextStep.isNotBlank())
    }

    @Test
    fun missingBluetoothConnectOnApi31PlusReturnsPermissionRequired() {
        val report = evaluateHidCapability(
            apiLevel = 31,
            hasBluetoothHardware = true,
            hasBluetoothConnectPermission = false,
            hasAdapter = true,
            isBluetoothEnabled = true,
        )

        assertEquals("bluetooth_hid", report.id)
        assertEquals(CapabilitySupport.PERMISSION_REQUIRED, report.support)
        assertTrue(report.reason.contains("permission", ignoreCase = true))
        assertTrue(report.nextStep.isNotBlank())
    }

    @Test
    fun api29WithoutApi31PermissionDoesNotRequireBluetoothConnect() {
        val report = evaluateHidCapability(
            apiLevel = 29,
            hasBluetoothHardware = true,
            hasBluetoothConnectPermission = false,
            hasAdapter = true,
            isBluetoothEnabled = true,
        )

        assertEquals(CapabilitySupport.SUPPORTED, report.support)
        assertTrue(report.reason.contains("Milestone 1", ignoreCase = true))
    }

    @Test
    fun securityExceptionReturnsPermissionRequired() {
        val report = evaluateHidCapability(
            apiLevel = 34,
            hasBluetoothHardware = true,
            hasBluetoothConnectPermission = true,
            hasAdapter = false,
            isBluetoothEnabled = null,
            securityExceptionThrown = true,
        )

        assertEquals("bluetooth_hid", report.id)
        assertEquals(CapabilitySupport.PERMISSION_REQUIRED, report.support)
        assertTrue(report.nextStep.contains("settings", ignoreCase = true))
    }

    @Test
    fun nullAdapterReturnsUnsupported() {
        val report = evaluateHidCapability(
            apiLevel = 34,
            hasBluetoothHardware = true,
            hasBluetoothConnectPermission = true,
            hasAdapter = false,
            isBluetoothEnabled = null,
        )

        assertEquals("bluetooth_hid", report.id)
        assertEquals(CapabilitySupport.UNSUPPORTED, report.support)
        assertTrue(report.reason.contains("adapter", ignoreCase = true))
    }

    @Test
    fun unreadableBluetoothStateReturnsUnknown() {
        val report = evaluateHidCapability(
            apiLevel = 34,
            hasBluetoothHardware = true,
            hasBluetoothConnectPermission = true,
            hasAdapter = true,
            isBluetoothEnabled = null,
        )

        assertEquals("bluetooth_hid", report.id)
        assertEquals(CapabilitySupport.UNKNOWN, report.support)
        assertTrue(report.reason.isNotBlank())
        assertTrue(report.nextStep.isNotBlank())
    }

    @Test
    fun bluetoothDisabledReturnsDisabled() {
        val report = evaluateHidCapability(
            apiLevel = 34,
            hasBluetoothHardware = true,
            hasBluetoothConnectPermission = true,
            hasAdapter = true,
            isBluetoothEnabled = false,
        )

        assertEquals("bluetooth_hid", report.id)
        assertEquals(CapabilitySupport.DISABLED, report.support)
        assertTrue(report.nextStep.contains("Turn on Bluetooth", ignoreCase = true))
    }

    @Test
    fun apiBelow28ReturnsUnsupported() {
        val report = evaluateHidCapability(
            apiLevel = 27,
            hasBluetoothHardware = true,
            hasBluetoothConnectPermission = true,
            hasAdapter = true,
            isBluetoothEnabled = true,
        )

        assertEquals("bluetooth_hid", report.id)
        assertEquals(CapabilitySupport.UNSUPPORTED, report.support)
        assertTrue(report.reason.contains("API 28") || report.reason.contains("Android 9"))
    }

    @Test
    fun enabledOnApi28PlusReturnsSupportedWithHonestMilestone1Note() {
        val report = evaluateHidCapability(
            apiLevel = 28,
            hasBluetoothHardware = true,
            hasBluetoothConnectPermission = true,
            hasAdapter = true,
            isBluetoothEnabled = true,
        )

        assertEquals("bluetooth_hid", report.id)
        assertEquals("Bluetooth keyboard & mouse (HID)", report.label)
        assertEquals(CapabilitySupport.SUPPORTED, report.support)
        assertTrue(report.reason.contains("Milestone 1", ignoreCase = true))
        assertTrue(report.reason.contains("HID profile host", ignoreCase = true))
        assertTrue(report.nextStep.isNotBlank())
    }
}
