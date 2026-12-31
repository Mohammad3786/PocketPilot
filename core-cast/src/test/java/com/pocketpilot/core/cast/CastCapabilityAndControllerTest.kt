package com.pocketpilot.core.cast

import com.pocketpilot.core.data.model.CapabilitySupport
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CastCapabilityAndControllerTest {

    @Test
    fun missingConnectivityManagerReturnsUnsupported() {
        val report = evaluateCastCapability(
            hasConnectivityService = false,
            hasActiveNetwork = false,
            hasWifiTransport = false,
            hasEthernetTransport = false,
        )

        assertEquals("cast_readiness", report.id)
        assertEquals("Local media Cast readiness", report.label)
        assertEquals(CapabilitySupport.UNSUPPORTED, report.support)
        assertTrue(report.reason.isNotBlank())
        assertTrue(report.nextStep.isNotBlank())
    }

    @Test
    fun noActiveNetworkReturnsDisabledWithHomeWifiNextStep() {
        val report = evaluateCastCapability(
            hasConnectivityService = true,
            hasActiveNetwork = false,
            hasWifiTransport = false,
            hasEthernetTransport = false,
        )

        assertEquals("cast_readiness", report.id)
        assertEquals("Local media Cast readiness", report.label)
        assertEquals(CapabilitySupport.DISABLED, report.support)
        assertTrue(report.reason.isNotBlank())
        assertTrue(report.nextStep.contains("home Wi-Fi", ignoreCase = true))
    }

    @Test
    fun cellularOnlyNetworkReturnsDisabledWithHomeNetworkReason() {
        val report = evaluateCastCapability(
            hasConnectivityService = true,
            hasActiveNetwork = true,
            hasWifiTransport = false,
            hasEthernetTransport = false,
        )

        assertEquals("cast_readiness", report.id)
        assertEquals("Local media Cast readiness", report.label)
        assertEquals(CapabilitySupport.DISABLED, report.support)
        assertTrue(report.reason.contains("Cast devices live on your home network", ignoreCase = true))
        assertTrue(report.nextStep.contains("home Wi-Fi", ignoreCase = true))
    }

    @Test
    fun wifiActiveReturnsSupportedWithHonestMilestone3Note() {
        val report = evaluateCastCapability(
            hasConnectivityService = true,
            hasActiveNetwork = true,
            hasWifiTransport = true,
            hasEthernetTransport = false,
        )

        assertEquals("cast_readiness", report.id)
        assertEquals("Local media Cast readiness", report.label)
        assertEquals(CapabilitySupport.SUPPORTED, report.support)
        assertTrue(report.reason.contains("Wi-Fi", ignoreCase = true))
        assertTrue(report.reason.contains("Milestone 3", ignoreCase = true))
        assertTrue(report.reason.contains("no local server", ignoreCase = true))
        assertTrue(report.nextStep.isNotBlank())
    }

    @Test
    fun ethernetActiveReturnsSupportedWithHonestMilestone3Note() {
        val report = evaluateCastCapability(
            hasConnectivityService = true,
            hasActiveNetwork = true,
            hasWifiTransport = false,
            hasEthernetTransport = true,
        )

        assertEquals("cast_readiness", report.id)
        assertEquals("Local media Cast readiness", report.label)
        assertEquals(CapabilitySupport.SUPPORTED, report.support)
        assertTrue(report.reason.contains("Ethernet", ignoreCase = true))
        assertTrue(report.reason.contains("Milestone 3", ignoreCase = true))
        assertTrue(report.reason.contains("no local server", ignoreCase = true))
        assertTrue(report.nextStep.isNotBlank())
    }

    @Test
    fun wifiAndEthernetActiveReturnsSupported() {
        val report = evaluateCastCapability(
            hasConnectivityService = true,
            hasActiveNetwork = true,
            hasWifiTransport = true,
            hasEthernetTransport = true,
        )

        assertEquals("cast_readiness", report.id)
        assertEquals(CapabilitySupport.SUPPORTED, report.support)
        assertTrue(report.reason.contains("Wi-Fi and Ethernet", ignoreCase = true))
        assertTrue(report.reason.contains("Milestone 3", ignoreCase = true))
    }

    @Test
    fun idleMediaCastControllerStaysIdleOnInitAndStop() = runTest {
        val controller = IdleMediaCastController()

        assertEquals(CastSessionState.Idle, controller.sessionState.value)

        controller.stop()
        assertEquals(CastSessionState.Idle, controller.sessionState.value)

        controller.stop()
        assertEquals(CastSessionState.Idle, controller.sessionState.value)
    }
}
