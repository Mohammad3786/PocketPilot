package com.pocketpilot.core.tv

import com.pocketpilot.core.data.model.CapabilitySupport
import com.pocketpilot.core.data.model.DeviceType
import com.pocketpilot.core.data.model.SavedDevice
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TvCapabilityAndControllerTest {

    @Test
    fun missingConnectivityManagerReturnsUnsupported() {
        val report = evaluateTvNetworkCapability(
            hasConnectivityService = false,
            hasNsdService = true,
            hasActiveNetwork = false,
            hasWifiTransport = false,
        )

        assertEquals("tv_wifi_nsd", report.id)
        assertEquals("Wi-Fi & TV discovery (NSD)", report.label)
        assertEquals(CapabilitySupport.UNSUPPORTED, report.support)
        assertTrue(report.reason.isNotBlank())
        assertTrue(report.nextStep.isNotBlank())
    }

    @Test
    fun missingNsdManagerReturnsUnsupported() {
        val report = evaluateTvNetworkCapability(
            hasConnectivityService = true,
            hasNsdService = false,
            hasActiveNetwork = true,
            hasWifiTransport = true,
        )

        assertEquals("tv_wifi_nsd", report.id)
        assertEquals(CapabilitySupport.UNSUPPORTED, report.support)
        assertTrue(report.reason.contains("NSD", ignoreCase = true))
        assertTrue(report.nextStep.isNotBlank())
    }

    @Test
    fun noActiveNetworkReturnsDisabled() {
        val report = evaluateTvNetworkCapability(
            hasConnectivityService = true,
            hasNsdService = true,
            hasActiveNetwork = false,
            hasWifiTransport = false,
        )

        assertEquals("tv_wifi_nsd", report.id)
        assertEquals(CapabilitySupport.DISABLED, report.support)
        assertTrue(report.nextStep.contains("Wi-Fi", ignoreCase = true))
    }

    @Test
    fun activeNetworkWithoutWifiReturnsDisabledWithHomeWifiReason() {
        val report = evaluateTvNetworkCapability(
            hasConnectivityService = true,
            hasNsdService = true,
            hasActiveNetwork = true,
            hasWifiTransport = false,
        )

        assertEquals("tv_wifi_nsd", report.id)
        assertEquals(CapabilitySupport.DISABLED, report.support)
        assertTrue(report.reason.contains("home Wi-Fi", ignoreCase = true))
        assertTrue(report.nextStep.isNotBlank())
    }

    @Test
    fun wifiConnectedWithNsdReturnsSupportedWithHonestMilestone2Note() {
        val report = evaluateTvNetworkCapability(
            hasConnectivityService = true,
            hasNsdService = true,
            hasActiveNetwork = true,
            hasWifiTransport = true,
        )

        assertEquals("tv_wifi_nsd", report.id)
        assertEquals("Wi-Fi & TV discovery (NSD)", report.label)
        assertEquals(CapabilitySupport.SUPPORTED, report.support)
        assertTrue(report.reason.contains("Milestone 2", ignoreCase = true))
        assertTrue(report.reason.contains("TLS", ignoreCase = true))
    }

    @Test
    fun unconfiguredControllerAlwaysFailsHonestlyAndStaysDisconnected() = runTest {
        val controller = UnconfiguredTvController()
        val device = SavedDevice(
            id = "tv-1",
            name = "Living Room TV",
            type = DeviceType.TV,
            addressHint = "192.168.1.50",
        )

        assertEquals(TvConnectionState.Disconnected, controller.connectionState.value)

        val connectResult = controller.connect(device)
        assertTrue(connectResult.isFailure)
        assertTrue(connectResult.exceptionOrNull() is UnsupportedOperationException)
        assertEquals(
            "TV control is not available in Milestone 0.",
            connectResult.exceptionOrNull()?.message,
        )
        assertEquals(TvConnectionState.Disconnected, controller.connectionState.value)

        for (key in TvKey.entries) {
            val keyResult = controller.sendKey(key)
            assertTrue(keyResult.isFailure)
            assertTrue(keyResult.exceptionOrNull() is UnsupportedOperationException)
            assertEquals(
                "TV control is not available in Milestone 0.",
                keyResult.exceptionOrNull()?.message,
            )
        }
        assertEquals(TvConnectionState.Disconnected, controller.connectionState.value)

        val textResult = controller.sendText("sensitive-query-do-not-log")
        assertTrue(textResult.isFailure)
        assertTrue(textResult.exceptionOrNull() is UnsupportedOperationException)
        assertEquals(
            "TV control is not available in Milestone 0.",
            textResult.exceptionOrNull()?.message,
        )
        assertEquals(TvConnectionState.Disconnected, controller.connectionState.value)

        controller.disconnect()
        assertEquals(TvConnectionState.Disconnected, controller.connectionState.value)
    }
}
