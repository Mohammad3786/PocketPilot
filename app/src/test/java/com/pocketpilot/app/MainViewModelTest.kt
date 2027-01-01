package com.pocketpilot.app

import com.pocketpilot.app.ui.CapabilityUiState
import com.pocketpilot.app.ui.CastFeedbackKind
import com.pocketpilot.app.ui.MainUiState
import com.pocketpilot.app.ui.MainViewModel
import com.pocketpilot.app.ui.PocketPilotDestination
import com.pocketpilot.app.ui.TabletFeedbackKind
import com.pocketpilot.app.ui.TabletInputMode
import com.pocketpilot.app.ui.TvFeedbackKind
import com.pocketpilot.app.ui.components.formatMediaDuration
import com.pocketpilot.core.cast.CastCapabilityChecker
import com.pocketpilot.core.cast.CastDeviceInfo
import com.pocketpilot.core.cast.CastMediaKind
import com.pocketpilot.core.cast.CastSessionState
import com.pocketpilot.core.cast.MediaCastController
import com.pocketpilot.core.cast.UnsupportedCastFormatException
import com.pocketpilot.core.data.model.CapabilityReport
import com.pocketpilot.core.data.model.CapabilitySupport
import com.pocketpilot.core.data.model.DeviceType
import com.pocketpilot.core.data.model.SavedDevice
import com.pocketpilot.core.data.model.ThemeMode
import com.pocketpilot.core.data.repository.DeviceRepository
import com.pocketpilot.core.data.repository.SettingsRepository
import com.pocketpilot.core.data.security.DeviceKeyStore
import com.pocketpilot.core.hid.BondedHidHost
import com.pocketpilot.core.hid.HidCapabilityChecker
import com.pocketpilot.core.hid.HidController
import com.pocketpilot.core.hid.HidMouseButton
import com.pocketpilot.core.hid.HidShortcut
import com.pocketpilot.core.hid.HidSpecialKey
import com.pocketpilot.core.hid.HidState
import com.pocketpilot.core.tv.DiscoveredTv
import com.pocketpilot.core.tv.TvConnectionState
import com.pocketpilot.core.tv.TvController
import com.pocketpilot.core.tv.TvDeviceStatus
import com.pocketpilot.core.tv.TvDiscovery
import com.pocketpilot.core.tv.TvKey
import com.pocketpilot.core.tv.TvNetworkCapabilityChecker
import com.pocketpilot.core.tv.TvPairingController
import com.pocketpilot.core.tv.TvPairingState
import java.security.KeyStore
import java.security.cert.X509Certificate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private lateinit var settingsRepo: FakeSettingsRepository
    private lateinit var deviceRepo: FakeDeviceRepository
    private lateinit var hidChecker: FakeHidCapabilityChecker
    private lateinit var tvChecker: FakeTvNetworkCapabilityChecker
    private lateinit var castChecker: FakeCastCapabilityChecker
    private lateinit var hidController: FakeHidController
    private lateinit var tvDiscovery: FakeTvDiscovery
    private lateinit var tvPairingController: FakeTvPairingController
    private lateinit var tvController: FakeTvController
    private lateinit var deviceKeyStore: FakeDeviceKeyStore
    private lateinit var castController: FakeMediaCastController

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        settingsRepo = FakeSettingsRepository()
        deviceRepo = FakeDeviceRepository()
        hidChecker = FakeHidCapabilityChecker()
        tvChecker = FakeTvNetworkCapabilityChecker()
        castChecker = FakeCastCapabilityChecker()
        hidController = FakeHidController()
        tvDiscovery = FakeTvDiscovery()
        tvPairingController = FakeTvPairingController()
        tvController = FakeTvController()
        deviceKeyStore = FakeDeviceKeyStore()
        castController = FakeMediaCastController()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel() = MainViewModel(
        settingsRepository = settingsRepo,
        deviceRepository = deviceRepo,
        hidCapabilityChecker = hidChecker,
        tvNetworkCapabilityChecker = tvChecker,
        castCapabilityChecker = castChecker,
        hidController = hidController,
        tvDiscovery = tvDiscovery,
        tvPairingController = tvPairingController,
        tvController = tvController,
        deviceKeyStore = deviceKeyStore,
        castController = castController,
        ioDispatcher = testDispatcher,
    )

    @Test
    fun initialLoadPopulatesAllCapabilitiesAndDefaultsToDarkTheme() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(ThemeMode.DARK, state.themeMode)
        assertTrue(state.savedDevices.isEmpty())
        assertEquals(HidState.Idle, state.hidState)
        assertEquals(TabletInputMode.KEYBOARD, state.tabletInputMode)
        assertEquals(
            CapabilityUiState.Ready(hidChecker.nextReport),
            state.tabletCapability,
        )
        assertEquals(
            CapabilityUiState.Ready(tvChecker.nextReport),
            state.tvCapability,
        )
        assertEquals(
            CapabilityUiState.Ready(castChecker.nextReport),
            state.castCapability,
        )
    }

    @Test
    fun setThemeModePersistsAndUpdatesState() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.setThemeMode(ThemeMode.LIGHT)
        advanceUntilIdle()
        assertEquals(ThemeMode.LIGHT, viewModel.uiState.value.themeMode)
        assertEquals(ThemeMode.LIGHT, settingsRepo.currentTheme.value)

        viewModel.setThemeMode(ThemeMode.SYSTEM)
        advanceUntilIdle()
        assertEquals(ThemeMode.SYSTEM, viewModel.uiState.value.themeMode)
        assertEquals(ThemeMode.SYSTEM, settingsRepo.currentTheme.value)
    }

    @Test
    fun refreshCapabilitiesUpdatesReportsAfterEnvironmentChanges() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        val updatedHid = CapabilityReport(
            id = "bt_hid",
            label = "Bluetooth HID",
            support = CapabilitySupport.SUPPORTED,
            reason = "Bluetooth is on and HID profile is supported.",
            nextStep = "Ready for Milestone 1 pairing.",
        )
        val updatedTv = CapabilityReport(
            id = "tv_wifi",
            label = "Wi-Fi & NSD",
            support = CapabilitySupport.DISABLED,
            reason = "Wi-Fi is turned off.",
            nextStep = "Turn on Wi-Fi to discover Android TVs.",
        )
        val updatedCast = CapabilityReport(
            id = "cast_net",
            label = "Local network",
            support = CapabilitySupport.DISABLED,
            reason = "Not connected to Wi-Fi.",
            nextStep = "Join the same Wi-Fi network as your TV.",
        )

        hidChecker.nextReport = updatedHid
        tvChecker.nextReport = updatedTv
        castChecker.nextReport = updatedCast

        viewModel.refreshCapabilities()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(CapabilityUiState.Ready(updatedHid), state.tabletCapability)
        assertEquals(CapabilityUiState.Ready(updatedTv), state.tvCapability)
        assertEquals(CapabilityUiState.Ready(updatedCast), state.castCapability)
    }

    @Test
    fun checkerExceptionsMapToPlainLanguageDefaultErrorStateWithoutLeakingRawMessages() = runTest {
        // BUG-05: raw exception details must never leak into UI state.
        hidChecker.failure = IllegalStateException("SECRET_STACK_TRACE_BT")
        tvChecker.failure = RuntimeException("INTERNAL_NPE_DETAIL")
        castChecker.failure = SecurityException("PRIVATE_PERM_DETAIL")

        val viewModel = createViewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value

        val tabletError = state.tabletCapability as CapabilityUiState.Error
        assertEquals(MainViewModel.DEFAULT_ERROR_REASON, tabletError.reason)
        assertEquals(MainViewModel.DEFAULT_ERROR_NEXT_STEP, tabletError.nextStep)
        assertFalse(tabletError.reason.contains("SECRET_STACK_TRACE_BT"))

        val tvError = state.tvCapability as CapabilityUiState.Error
        assertEquals(MainViewModel.DEFAULT_ERROR_REASON, tvError.reason)
        assertEquals(MainViewModel.DEFAULT_ERROR_NEXT_STEP, tvError.nextStep)
        assertFalse(tvError.reason.contains("INTERNAL_NPE_DETAIL"))

        val castError = state.castCapability as CapabilityUiState.Error
        assertEquals(MainViewModel.DEFAULT_ERROR_REASON, castError.reason)
        assertEquals(MainViewModel.DEFAULT_ERROR_NEXT_STEP, castError.nextStep)
        assertFalse(castError.reason.contains("PRIVATE_PERM_DETAIL"))
    }

    @Test
    fun bluetoothPermissionCallbacksUpdateBannerAndRecheck() = runTest {
        hidChecker.nextReport = CapabilityReport(
            id = "bt_hid",
            label = "Bluetooth HID",
            support = CapabilitySupport.PERMISSION_REQUIRED,
            reason = "Bluetooth permission is needed.",
            nextStep = "Grant Bluetooth access.",
        )
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.onBluetoothPermissionDenied()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.bluetoothPermissionDenied)

        hidChecker.nextReport = CapabilityReport(
            id = "bt_hid",
            label = "Bluetooth HID",
            support = CapabilitySupport.SUPPORTED,
            reason = "HID is supported.",
            nextStep = "Ready for M1.",
        )
        viewModel.onBluetoothPermissionGranted()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.bluetoothPermissionDenied)
        assertEquals(
            CapabilityUiState.Ready(hidChecker.nextReport),
            viewModel.uiState.value.tabletCapability,
        )
        assertTrue(hidController.refreshBondedCount >= 2)
    }

    @Test
    fun startConnectAndDisconnectTabletForwardToHidController() = runTest {
        val host = BondedHidHost(name = "Galaxy Tab", address = "AA:BB:CC:DD:EE:FF")
        hidController.bondedFlow.value = listOf(host)

        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.startHid()
        advanceUntilIdle()
        assertEquals(1, hidController.startCount)
        assertEquals(HidState.Ready, viewModel.uiState.value.hidState)

        viewModel.connectTablet(host)
        advanceUntilIdle()
        assertEquals("AA:BB:CC:DD:EE:FF", hidController.lastConnectedAddress)
        assertEquals(
            HidState.Connected("Galaxy Tab", "AA:BB:CC:DD:EE:FF"),
            viewModel.uiState.value.hidState,
        )

        viewModel.setDragLock(true)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isDragLocked)

        viewModel.disconnectTablet()
        advanceUntilIdle()
        assertEquals(1, hidController.disconnectCount)
        assertEquals(0, hidController.lastMouseButtonsMask)
        assertFalse(viewModel.uiState.value.isDragLocked)
        assertEquals(HidState.Ready, viewModel.uiState.value.hidState)
    }

    @Test
    fun connectedTabletAutoSavesMetadataWithoutOverwritingCustomName() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        // First connection saves device metadata.
        hidController.stateFlow.value = HidState.Connected("Galaxy Tab", "11:22:33:44:55:66")
        advanceUntilIdle()

        val saved = deviceRepo.devices.value.single()
        assertEquals("11:22:33:44:55:66", saved.id)
        assertEquals("Galaxy Tab", saved.name)
        assertEquals(DeviceType.TABLET, saved.type)
        assertEquals("55:66", saved.addressHint)
        assertEquals("11:22:33:44:55:66", viewModel.uiState.value.selectedDeviceId)

        // User renames the saved tablet.
        viewModel.renameDevice("11:22:33:44:55:66", "  Study Tablet  ")
        advanceUntilIdle()
        assertEquals("Study Tablet", deviceRepo.devices.value.single().name)

        // Reconnecting with the original Bluetooth name must NOT overwrite custom name.
        hidController.stateFlow.value = HidState.Ready
        advanceUntilIdle()
        hidController.stateFlow.value = HidState.Connected("Galaxy Tab", "11:22:33:44:55:66")
        advanceUntilIdle()
        assertEquals("Study Tablet", deviceRepo.devices.value.single().name)
    }

    @Test
    fun sendTabletTextHandlesSuccessSkippedWarningAndFailureWithoutLeakingRawErrors() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        // Plain ASCII success clears feedback and advances textSendSuccessVersion.
        viewModel.sendTabletText("Hello")
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.textSendSuccessVersion)
        assertNull(viewModel.uiState.value.tabletFeedback)

        // Mixed ASCII + non-ASCII warns honestly about skipped count while advancing version.
        viewModel.sendTabletText("Hi 😀!")
        advanceUntilIdle()
        assertEquals(2, viewModel.uiState.value.textSendSuccessVersion)
        val warning = viewModel.uiState.value.tabletFeedback
        assertNotNull(warning)
        assertEquals(TabletFeedbackKind.WARNING, warning?.kind)
        assertTrue(warning?.message?.contains("2") == true)

        // Failure keeps textSendSuccessVersion unchanged and hides raw exception text.
        hidController.nextTextResult = Result.failure(IllegalStateException("RAW_BT_DETAIL_XYZ"))
        viewModel.sendTabletText("Retry me")
        advanceUntilIdle()
        assertEquals(2, viewModel.uiState.value.textSendSuccessVersion)
        val error = viewModel.uiState.value.tabletFeedback
        assertNotNull(error)
        assertEquals(TabletFeedbackKind.ERROR, error?.kind)
        assertEquals(MainViewModel.HID_NOT_CONNECTED_ERROR_MESSAGE, error?.message)
        assertFalse(error?.message?.contains("RAW_BT_DETAIL_XYZ") == true)

        // All non-ASCII maps to plain-language unsupported text message.
        hidController.nextTextResult = Result.failure(IllegalArgumentException("RAW_ARG_DETAIL"))
        viewModel.sendTabletText("😀")
        advanceUntilIdle()
        assertEquals(2, viewModel.uiState.value.textSendSuccessVersion)
        assertEquals(
            MainViewModel.HID_UNSUPPORTED_TEXT_MESSAGE,
            viewModel.uiState.value.tabletFeedback?.message,
        )
    }

    @Test
    fun shortcutMouseClickAndDragLockForwardAndStayHonestOnFailure() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.sendTabletShortcut(HidShortcut.COPY)
        advanceUntilIdle()
        assertEquals(HidShortcut.COPY, hidController.lastShortcut)

        viewModel.sendTabletKey(HidSpecialKey.ENTER)
        advanceUntilIdle()
        assertEquals(HidSpecialKey.ENTER, hidController.lastSpecialKey)

        viewModel.setDragLock(true)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isDragLocked)
        assertEquals(HidMouseButton.LEFT.bit, hidController.lastMouseButtonsMask)

        // Clicking resets drag lock cleanly on success.
        viewModel.sendTabletMouseClick(HidMouseButton.LEFT)
        advanceUntilIdle()
        assertEquals(HidMouseButton.LEFT, hidController.lastMouseClick)
        assertFalse(viewModel.uiState.value.isDragLocked)

        // Failure on drag lock must not flip UI state to locked.
        hidController.nextMouseButtonStateResult = Result.failure(IllegalStateException("RAW_FAIL"))
        viewModel.setDragLock(true)
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.isDragLocked)
        assertEquals(TabletFeedbackKind.ERROR, viewModel.uiState.value.tabletFeedback?.kind)
    }

    @Test
    fun renameDeviceIgnoresBlankAndForgetDeviceRemovesAndClearsSelection() = runTest {
        val tablet = SavedDevice("tab-1", "Living Room Tablet", DeviceType.TABLET, "AA:BB")
        val tv = SavedDevice("tv-1", "Bedroom TV", DeviceType.TV, "192.168.1.15")
        deviceRepo.devices.value = listOf(tablet, tv)

        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.selectDevice("tab-1")
        viewModel.renameDevice("tab-1", "   ")
        advanceUntilIdle()
        assertEquals("Living Room Tablet", deviceRepo.devices.value.first { it.id == "tab-1" }.name)

        viewModel.renameDevice("tab-1", "Desk Tablet")
        advanceUntilIdle()
        assertEquals("Desk Tablet", deviceRepo.devices.value.first { it.id == "tab-1" }.name)

        viewModel.forgetDevice("tab-1")
        advanceUntilIdle()
        assertEquals(listOf(tv), deviceRepo.devices.value)
        assertNull(viewModel.uiState.value.selectedDeviceId)
    }

    @Test
    fun deviceSelectionAndSheetTogglesWorkAndClearRemovedSelection() = runTest {
        val tablet = SavedDevice("tab-1", "Living Room Tablet", DeviceType.TABLET, "BT")
        val tv = SavedDevice("tv-1", "Bedroom TV", DeviceType.TV, "192.168.1.15")
        deviceRepo.devices.value = listOf(tablet, tv)

        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.setDevicePickerOpen(true)
        assertTrue(viewModel.uiState.value.isDevicePickerOpen)

        viewModel.selectDevice("tv-1")
        assertEquals("tv-1", viewModel.uiState.value.selectedDeviceId)
        assertEquals(tv, viewModel.uiState.value.selectedDevice)
        assertFalse(viewModel.uiState.value.isDevicePickerOpen)

        // Removing the selected device clears selection safely.
        deviceRepo.devices.value = listOf(tablet)
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.selectedDeviceId)
        assertNull(viewModel.uiState.value.selectedDevice)

        viewModel.setThemeSheetOpen(true)
        assertTrue(viewModel.uiState.value.isThemeSheetOpen)
        viewModel.setThemeSheetOpen(false)
        assertFalse(viewModel.uiState.value.isThemeSheetOpen)
    }

    @Test
    fun destinationRoutesMatchSpec() {
        assertEquals(
            listOf("tablet", "tv", "cast"),
            PocketPilotDestination.entries.map { it.route },
        )
    }

    @Test
    fun tvDiscoveryStartStopAndErrorStateFlowToUi() = runTest {
        val tv = DiscoveredTv(id = "tv-abc", name = "Living Room TV", host = "192.168.1.40", port = 6467)
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.startTvDiscovery()
        advanceUntilIdle()
        assertEquals(1, tvDiscovery.startCount)
        assertTrue(viewModel.uiState.value.isTvScanning)

        tvDiscovery.discoveredFlow.value = listOf(tv)
        advanceUntilIdle()
        assertEquals(listOf(tv), viewModel.uiState.value.discoveredTvs)

        tvDiscovery.errorFlow.value = "Discovery failed."
        advanceUntilIdle()
        assertEquals("Discovery failed.", viewModel.uiState.value.tvDiscoveryError)

        viewModel.stopTvDiscovery()
        advanceUntilIdle()
        assertEquals(1, tvDiscovery.stopCount)
        assertFalse(viewModel.uiState.value.isTvScanning)
    }

    @Test
    fun tvPairingSuccessAutoSavesPreservingCustomNameUpdatesIpAndConnects() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        val tvV1 = DiscoveredTv(id = "tv-living", name = "Android TV", host = "192.168.1.10", port = 6467)
        tvPairingController.stateFlow.value = TvPairingState.Paired(tvV1)
        advanceUntilIdle()

        val firstSaved = deviceRepo.devices.value.single()
        assertEquals("tv-living", firstSaved.id)
        assertEquals("Android TV", firstSaved.name)
        assertEquals(DeviceType.TV, firstSaved.type)
        assertEquals("192.168.1.10", firstSaved.addressHint)
        assertEquals("tv-living", tvController.lastConnectedDevice?.id)
        assertEquals(TvConnectionState.Connected("Android TV"), viewModel.uiState.value.tvConnectionState)
        assertEquals(1, tvDiscovery.stopCount)

        // Rename the TV, then re-pair from a new DHCP IP address.
        viewModel.renameDevice("tv-living", "Cinema TV")
        advanceUntilIdle()
        tvPairingController.stateFlow.value = TvPairingState.Idle
        advanceUntilIdle()

        val tvV2 = DiscoveredTv(id = "tv-living", name = "Android TV", host = "192.168.1.99", port = 6467)
        tvPairingController.stateFlow.value = TvPairingState.Paired(tvV2)
        advanceUntilIdle()

        val updated = deviceRepo.devices.value.single()
        assertEquals("Cinema TV", updated.name)
        assertEquals("192.168.1.99", updated.addressHint)
        assertEquals("192.168.1.99", tvController.lastConnectedDevice?.addressHint)
    }

    @Test
    fun manualTvPairingValidatesHostAndReusesSavedTvId() = runTest {
        val existing = SavedDevice("tv-saved", "Den TV", DeviceType.TV, "192.168.1.50")
        deviceRepo.devices.value = listOf(existing)
        tvChecker.nextReport = tvChecker.nextReport.copy(support = CapabilitySupport.DISABLED)

        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.beginManualTvPairing("Bad", "   ")
        advanceUntilIdle()
        assertNull(tvPairingController.lastBegunTv)
        assertEquals(MainViewModel.TV_INVALID_HOST_MESSAGE, viewModel.uiState.value.tvFeedback?.message)

        viewModel.beginManualTvPairing("Bad", "192.168.1.50 extra")
        advanceUntilIdle()
        assertNull(tvPairingController.lastBegunTv)

        viewModel.beginManualTvPairing("", "192.168.1.50")
        advanceUntilIdle()
        val begun = tvPairingController.lastBegunTv
        assertNotNull(begun)
        assertEquals("tv-saved", begun?.id)
        assertEquals("Den TV", begun?.name)
        assertEquals("192.168.1.50", begun?.host)
    }

    @Test
    fun sendTvKeyAndTextUpdateVersionOnlyOnSuccessAndHideRawErrors() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.sendTvKey(TvKey.VOLUME_UP)
        advanceUntilIdle()
        assertEquals(TvKey.VOLUME_UP, tvController.lastKey)
        assertNull(viewModel.uiState.value.tvFeedback)

        tvController.nextKeyResult = Result.failure(IllegalStateException("RAW_SECRET_KEY_ERR"))
        viewModel.sendTvKey(TvKey.OK)
        advanceUntilIdle()
        assertEquals(TvFeedbackKind.ERROR, viewModel.uiState.value.tvFeedback?.kind)
        assertFalse(viewModel.uiState.value.tvFeedback?.message?.contains("RAW_SECRET_KEY_ERR") == true)

        // Text send success advances version and clears prior error feedback.
        viewModel.sendTvText("secret search query")
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.tvTextSendSuccessVersion)
        assertNull(viewModel.uiState.value.tvFeedback)

        // Failure leaves version unchanged and never leaks raw error or typed text.
        tvController.nextTextResult = Result.failure(RuntimeException("RAW_PROTO_FAIL_secret search query"))
        viewModel.sendTvText("another secret")
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.tvTextSendSuccessVersion)
        val err = viewModel.uiState.value.tvFeedback
        assertNotNull(err)
        assertEquals(MainViewModel.TV_SEND_TEXT_ERROR_MESSAGE, err?.message)
        assertFalse(err?.message?.contains("RAW_PROTO_FAIL") == true)
        assertFalse(err?.message?.contains("another secret") == true)
    }

    @Test
    fun forgetActiveTvRemovesPinnedFingerprintAndDisconnects() = runTest {
        val tv = SavedDevice("tv-1", "Living Room TV", DeviceType.TV, "192.168.1.25")
        deviceRepo.devices.value = listOf(tv)

        val viewModel = createViewModel()
        advanceUntilIdle()
        assertEquals(TvConnectionState.Connected("Living Room TV"), viewModel.uiState.value.tvConnectionState)

        viewModel.forgetDevice("tv-1")
        advanceUntilIdle()

        assertTrue(deviceRepo.devices.value.isEmpty())
        assertEquals(listOf("tv-1"), deviceKeyStore.removedFingerprints)
        assertEquals(1, tvController.disconnectCount)
        assertEquals(TvConnectionState.Disconnected, viewModel.uiState.value.tvConnectionState)
    }

    @Test
    fun needsPairingIsSurfacedHonestlyAndRepairTargetsSavedTvId() = runTest {
        val tv = SavedDevice("tv-pin", "Bedroom TV", DeviceType.TV, "192.168.1.33")
        deviceRepo.devices.value = listOf(tv)
        tvChecker.nextReport = tvChecker.nextReport.copy(support = CapabilitySupport.DISABLED)

        val viewModel = createViewModel()
        advanceUntilIdle()

        tvController.stateFlow.value = TvConnectionState.NeedsPairing(
            deviceName = "Bedroom TV",
            reason = "The TV's security certificate changed.",
        )
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.tvConnectionState is TvConnectionState.NeedsPairing)

        viewModel.repairActiveTv()
        advanceUntilIdle()
        assertEquals("tv-pin", tvPairingController.lastBegunTv?.id)
        assertEquals("192.168.1.33", tvPairingController.lastBegunTv?.host)
    }

    @Test
    fun displayNameForReturnsRenamedNameOrFallback() {
        val state = MainUiState(
            savedDevices = listOf(
                SavedDevice("AA:BB:CC:DD:EE:FF", "Study Tablet", DeviceType.TABLET, "EE:FF"),
                SavedDevice("tv-1", "Cinema TV", DeviceType.TV, "192.168.1.10"),
            ),
        )
        assertEquals("Study Tablet", state.displayNameFor("aa:bb:cc:dd:ee:ff", "Galaxy Tab"))
        assertEquals("Cinema TV", state.displayNameFor("tv-1", "Android TV"))
        assertEquals("Unknown Device", state.displayNameFor("missing", "Unknown Device"))
        assertEquals("Fallback Name", state.displayNameFor("", "Fallback Name"))
    }

    @Test
    fun autoReconnectRunsOnceAndRespectsManualDisconnect() = runTest {
        val tv = SavedDevice("tv-auto", "Living Room TV", DeviceType.TV, "192.168.1.20")
        deviceRepo.devices.value = listOf(tv)

        val viewModel = createViewModel()
        advanceUntilIdle()
        assertEquals(1, tvController.connectCount)
        assertEquals("tv-auto", tvController.lastConnectedDevice?.id)

        // Manual disconnect + capability refresh must NOT trigger a second auto-reconnect.
        viewModel.disconnectTv()
        advanceUntilIdle()
        assertEquals(1, tvController.disconnectCount)

        viewModel.refreshTvCapability()
        advanceUntilIdle()
        assertEquals(1, tvController.connectCount)
    }

    @Test
    fun connectSavedTabletFromAnotherTabEmitsSnackbarHint() = runTest {
        val tablet = SavedDevice("AA:BB", "Study Tablet", DeviceType.TABLET, "AA:BB")
        deviceRepo.devices.value = listOf(tablet)

        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.connectSavedTablet(tablet, currentRoute = PocketPilotDestination.TV.route)
        advanceUntilIdle()

        val snackbar = viewModel.uiState.value.snackbarMessage
        assertNotNull(snackbar)
        assertEquals(MainViewModel.HID_START_FIRST_MESSAGE, snackbar?.message)
        assertEquals(PocketPilotDestination.TABLET.route, snackbar?.targetRoute)
        assertEquals(MainViewModel.SNACKBAR_ACTION_OPEN_TABLET, snackbar?.actionLabel)

        viewModel.dismissSnackbar()
        assertNull(viewModel.uiState.value.snackbarMessage)
    }

    @Test
    fun castDiscoveryStartAndStopUpdateStateAndSyncDevices() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isCastScanning)
        assertTrue(viewModel.uiState.value.discoveredCastDevices.isEmpty())

        val livingRoom = CastDeviceInfo(id = "cast-1", name = "Living Room TV", description = "Chromecast")
        castController.devicesFlow.value = listOf(livingRoom)

        viewModel.startCastDiscovery()
        advanceUntilIdle()

        assertEquals(1, castController.startDiscoveryCount)
        assertTrue(viewModel.uiState.value.isCastScanning)
        assertEquals(listOf(livingRoom), viewModel.uiState.value.discoveredCastDevices)

        viewModel.stopCastDiscovery()
        advanceUntilIdle()

        assertEquals(1, castController.stopDiscoveryCount)
        assertFalse(viewModel.uiState.value.isCastScanning)
    }

    @Test
    fun selectAndDisconnectCastDeviceSyncStateAndSurfaceSelectionFailure() = runTest {
        val tv = CastDeviceInfo(id = "cast-1", name = "Living Room TV", description = "Google TV")
        castController.devicesFlow.value = listOf(tv)

        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.selectCastDevice("cast-1")
        advanceUntilIdle()

        assertEquals("cast-1", castController.lastSelectedDeviceId)
        assertEquals("Living Room TV", viewModel.uiState.value.selectedCastDevice?.name)
        assertEquals(CastSessionState.Connected("Living Room TV"), viewModel.uiState.value.castSessionState)
        assertNull(viewModel.uiState.value.castFeedback)

        viewModel.disconnectCastDevice()
        advanceUntilIdle()

        assertEquals(1, castController.disconnectCount)
        assertNull(viewModel.uiState.value.selectedCastDevice)
        assertEquals(CastSessionState.Idle, viewModel.uiState.value.castSessionState)

        castController.nextSelectResult = Result.failure(IllegalArgumentException("Gone"))
        viewModel.selectCastDevice("missing-cast")
        advanceUntilIdle()

        val feedback = viewModel.uiState.value.castFeedback
        assertNotNull(feedback)
        assertEquals(CastFeedbackKind.ERROR, feedback?.kind)
        assertEquals(MainViewModel.CAST_DEVICE_UNAVAILABLE_MESSAGE, feedback?.message)
        assertEquals(MainViewModel.CAST_SELECT_ERROR_NEXT_STEP, feedback?.nextStep)
    }

    @Test
    fun castSelectedMediaSuccessStartsServerAndUnsupportedFormatSurfacesHonestError() = runTest {
        val tv = CastDeviceInfo(id = "cast-1", name = "Living Room TV")
        castController.devicesFlow.value = listOf(tv)

        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.selectCastDevice("cast-1")
        advanceUntilIdle()

        viewModel.castSelectedMedia("content://media/video/42")
        advanceUntilIdle()

        assertEquals("content://media/video/42", castController.lastCastUri)
        assertTrue(viewModel.uiState.value.isCastServerRunning)
        assertTrue(viewModel.uiState.value.castSessionState is CastSessionState.Playing)
        assertNull(viewModel.uiState.value.castFeedback)

        val formatError = UnsupportedCastFormatException(
            reason = "Format not supported for casting.",
            nextStep = "Try converting or picking an MP4 (H.264) or WebM video instead.",
        )
        castController.nextCastMediaResult = Result.failure(formatError)
        viewModel.castSelectedMedia("content://media/video/bad.mkv")
        advanceUntilIdle()

        val feedback = viewModel.uiState.value.castFeedback
        assertNotNull(feedback)
        assertEquals(CastFeedbackKind.ERROR, feedback?.kind)
        assertEquals("Format not supported for casting.", feedback?.message)
        assertEquals(
            "Try converting or picking an MP4 (H.264) or WebM video instead.",
            feedback?.nextStep,
        )

        viewModel.clearCastFeedback()
        assertNull(viewModel.uiState.value.castFeedback)
    }

    @Test
    fun castPlaybackControlsToggleSeekAndStopResetServerIndicator() = runTest {
        val tv = CastDeviceInfo(id = "cast-1", name = "Living Room TV")
        castController.devicesFlow.value = listOf(tv)

        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.selectCastDevice("cast-1")
        viewModel.castSelectedMedia("content://media/audio/7")
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isCastServerRunning)

        viewModel.toggleCastPlayPause()
        advanceUntilIdle()
        val pausedState = viewModel.uiState.value.castSessionState as CastSessionState.Playing
        assertTrue(pausedState.isPaused)

        viewModel.toggleCastPlayPause()
        advanceUntilIdle()
        val resumedState = viewModel.uiState.value.castSessionState as CastSessionState.Playing
        assertFalse(resumedState.isPaused)

        viewModel.seekCastTo(45_000L)
        advanceUntilIdle()
        assertEquals(45_000L, castController.lastSeekPositionMs)

        viewModel.seekCastTo(-5_000L)
        advanceUntilIdle()
        assertEquals(0L, castController.lastSeekPositionMs)

        viewModel.stopCastPlayback()
        advanceUntilIdle()
        assertEquals(1, castController.stopCount)
        assertFalse(viewModel.uiState.value.isCastServerRunning)
        assertEquals(CastSessionState.Connected("Living Room TV"), viewModel.uiState.value.castSessionState)
    }

    @Test
    fun formatMediaDurationFormatsHoursMinutesSecondsAndClampsNegative() {
        assertEquals("0:00", formatMediaDuration(0L))
        assertEquals("0:00", formatMediaDuration(-10_000L))
        assertEquals("0:00", formatMediaDuration(999L))
        assertEquals("1:05", formatMediaDuration(65_000L))
        assertEquals("1:02:03", formatMediaDuration(3_723_000L))
    }

    @Test
    fun m4PlainLanguageErrorsForSettingsPickerAndDisconnectedCast() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.onOpenSettingsFailed()
        assertEquals(
            MainViewModel.OPEN_SETTINGS_FAILED_MESSAGE,
            viewModel.uiState.value.tabletFeedback?.message,
        )

        viewModel.onCastPickerUnavailable()
        val pickerFeedback = viewModel.uiState.value.castFeedback
        assertEquals(MainViewModel.CAST_PICKER_UNAVAILABLE_MESSAGE, pickerFeedback?.message)
        assertEquals(MainViewModel.CAST_PICKER_UNAVAILABLE_NEXT_STEP, pickerFeedback?.nextStep)

        castController.nextCastMediaResult = Result.failure(IllegalStateException("RAW_INTERNAL_STATE"))
        viewModel.castSelectedMedia("content://media/video/1")
        advanceUntilIdle()

        val castFeedback = viewModel.uiState.value.castFeedback
        assertEquals(MainViewModel.CAST_NOT_CONNECTED_ERROR_MESSAGE, castFeedback?.message)
        assertEquals(MainViewModel.CAST_SELECT_ERROR_NEXT_STEP, castFeedback?.nextStep)
    }

    private class FakeSettingsRepository : SettingsRepository {
        val currentTheme = MutableStateFlow(ThemeMode.DARK)
        override val themeMode: Flow<ThemeMode> = currentTheme
        override suspend fun setThemeMode(mode: ThemeMode) {
            currentTheme.value = mode
        }
    }

    private class FakeDeviceRepository : DeviceRepository {
        val devices = MutableStateFlow<List<SavedDevice>>(emptyList())
        override val savedDevices: Flow<List<SavedDevice>> = devices
        override suspend fun save(device: SavedDevice) {
            devices.value = devices.value.filterNot { it.id == device.id } + device
        }
        override suspend fun rename(id: String, newName: String) {
            devices.value = devices.value.map { if (it.id == id) it.copy(name = newName) else it }
        }
        override suspend fun remove(id: String) {
            devices.value = devices.value.filterNot { it.id == id }
        }
    }

    private class FakeHidCapabilityChecker : HidCapabilityChecker {
        var nextReport = CapabilityReport(
            id = "bt_hid",
            label = "Bluetooth HID",
            support = CapabilitySupport.PERMISSION_REQUIRED,
            reason = "Bluetooth access is required.",
            nextStep = "Tap Grant Bluetooth access.",
        )
        var failure: Exception? = null
        override fun checkBluetoothAndHid(): CapabilityReport {
            failure?.let { throw it }
            return nextReport
        }
    }

    private class FakeTvNetworkCapabilityChecker : TvNetworkCapabilityChecker {
        var nextReport = CapabilityReport(
            id = "tv_wifi",
            label = "Wi-Fi & NSD",
            support = CapabilitySupport.SUPPORTED,
            reason = "Wi-Fi is connected.",
            nextStep = "Ready for Milestone 2 TV discovery.",
        )
        var failure: Exception? = null
        override fun checkWifiAndNsd(): CapabilityReport {
            failure?.let { throw it }
            return nextReport
        }
    }

    private class FakeCastCapabilityChecker : CastCapabilityChecker {
        var nextReport = CapabilityReport(
            id = "cast_net",
            label = "Local network",
            support = CapabilitySupport.SUPPORTED,
            reason = "Local network is ready.",
            nextStep = "Ready for Milestone 3 casting.",
        )
        var failure: Exception? = null
        override fun checkCastReadiness(): CapabilityReport {
            failure?.let { throw it }
            return nextReport
        }
    }

    private class FakeHidController : HidController {
        val stateFlow = MutableStateFlow<HidState>(HidState.Idle)
        val bondedFlow = MutableStateFlow<List<BondedHidHost>>(emptyList())

        override val state: StateFlow<HidState> = stateFlow
        override val bondedDevices: StateFlow<List<BondedHidHost>> = bondedFlow

        var startCount = 0
        var stopCount = 0
        var refreshBondedCount = 0
        var disconnectCount = 0
        var lastConnectedAddress: String? = null
        var lastSpecialKey: HidSpecialKey? = null
        var lastShortcut: HidShortcut? = null
        var lastMouseClick: HidMouseButton? = null
        var lastMouseButtonsMask: Int? = null

        var nextTextResult: Result<Unit> = Result.success(Unit)
        var nextMouseButtonStateResult: Result<Unit> = Result.success(Unit)

        override fun start() {
            startCount++
            stateFlow.value = HidState.Ready
        }

        override fun stop() {
            stopCount++
            stateFlow.value = HidState.Idle
        }

        override fun refreshBondedDevices() {
            refreshBondedCount++
        }

        override suspend fun connect(address: String): Result<Unit> {
            lastConnectedAddress = address
            val host = bondedFlow.value.firstOrNull { it.address == address }
                ?: return Result.failure(IllegalStateException("Not paired"))
            stateFlow.value = HidState.Connected(host.name, host.address)
            return Result.success(Unit)
        }

        override suspend fun disconnect() {
            disconnectCount++
            stateFlow.value = HidState.Ready
        }

        override suspend fun sendText(text: String): Result<Unit> = nextTextResult

        override suspend fun sendKey(usageId: Byte, modifiers: Int): Result<Unit> = Result.success(Unit)

        override suspend fun sendSpecialKey(key: HidSpecialKey, modifiers: Int): Result<Unit> {
            lastSpecialKey = key
            return Result.success(Unit)
        }

        override suspend fun sendShortcut(shortcut: HidShortcut): Result<Unit> {
            lastShortcut = shortcut
            return Result.success(Unit)
        }

        override suspend fun sendMouseMove(dx: Int, dy: Int): Result<Unit> = Result.success(Unit)

        override suspend fun sendMouseClick(button: HidMouseButton): Result<Unit> {
            lastMouseClick = button
            return Result.success(Unit)
        }

        override suspend fun sendMouseScroll(verticalDelta: Int): Result<Unit> = Result.success(Unit)

        override suspend fun sendMouseButtonState(
            buttonsMask: Int,
            dx: Int,
            dy: Int,
            wheel: Int,
        ): Result<Unit> {
            if (nextMouseButtonStateResult.isSuccess) {
                lastMouseButtonsMask = buttonsMask
            }
            return nextMouseButtonStateResult
        }
    }

    private class FakeTvDiscovery : TvDiscovery {
        val discoveredFlow = MutableStateFlow<List<DiscoveredTv>>(emptyList())
        val scanningFlow = MutableStateFlow(false)
        val errorFlow = MutableStateFlow<String?>(null)

        override val discoveredTvs: StateFlow<List<DiscoveredTv>> = discoveredFlow
        override val isScanning: StateFlow<Boolean> = scanningFlow
        override val discoveryError: StateFlow<String?> = errorFlow

        var startCount = 0
        var stopCount = 0

        override fun startDiscovery() {
            startCount++
            scanningFlow.value = true
        }

        override fun stopDiscovery() {
            stopCount++
            scanningFlow.value = false
        }
    }

    private class FakeTvPairingController : TvPairingController {
        val stateFlow = MutableStateFlow<TvPairingState>(TvPairingState.Idle)
        override val pairingState: StateFlow<TvPairingState> = stateFlow

        var lastBegunTv: DiscoveredTv? = null
        var lastSubmittedCode: String? = null
        var cancelCount = 0

        override suspend fun beginPairing(tv: DiscoveredTv): Result<Unit> {
            lastBegunTv = tv
            stateFlow.value = TvPairingState.AwaitingCode(tv.name, tv.host)
            return Result.success(Unit)
        }

        override suspend fun submitPairingCode(code: String): Result<Unit> {
            lastSubmittedCode = code
            val tv = lastBegunTv ?: return Result.failure(IllegalStateException("No pairing session"))
            stateFlow.value = TvPairingState.Paired(tv)
            return Result.success(Unit)
        }

        override fun cancelPairing() {
            cancelCount++
            stateFlow.value = TvPairingState.Idle
        }
    }

    private class FakeTvController : TvController {
        val stateFlow = MutableStateFlow<TvConnectionState>(TvConnectionState.Disconnected)
        val statusFlow = MutableStateFlow(TvDeviceStatus())

        override val connectionState: StateFlow<TvConnectionState> = stateFlow
        override val deviceStatus: StateFlow<TvDeviceStatus> = statusFlow

        var connectCount = 0
        var disconnectCount = 0
        var lastConnectedDevice: SavedDevice? = null
        var lastKey: TvKey? = null
        var nextConnectResult: Result<Unit> = Result.success(Unit)
        var nextKeyResult: Result<Unit> = Result.success(Unit)
        var nextTextResult: Result<Unit> = Result.success(Unit)

        override suspend fun connect(device: SavedDevice): Result<Unit> {
            connectCount++
            lastConnectedDevice = device
            if (nextConnectResult.isSuccess) {
                stateFlow.value = TvConnectionState.Connected(device.name)
            }
            return nextConnectResult
        }

        override suspend fun disconnect() {
            disconnectCount++
            stateFlow.value = TvConnectionState.Disconnected
        }

        override suspend fun sendKey(key: TvKey): Result<Unit> {
            if (nextKeyResult.isSuccess) {
                lastKey = key
            }
            return nextKeyResult
        }

        override suspend fun sendText(text: String): Result<Unit> = nextTextResult
    }

    private class FakeDeviceKeyStore : DeviceKeyStore {
        val removedFingerprints = mutableListOf<String>()
        private val pins = mutableMapOf<String, String>()

        override fun hasKey(alias: String): Boolean = false
        override fun deleteKey(alias: String) = Unit
        override fun getOrCreateClientCertificate(alias: String, commonName: String): X509Certificate? = null
        override fun loadKeyStore(): KeyStore? = null

        override fun savePinnedServerFingerprint(deviceId: String, sha256Hex: String) {
            pins[deviceId] = sha256Hex
        }

        override fun getPinnedServerFingerprint(deviceId: String): String? = pins[deviceId]

        override fun removePinnedServerFingerprint(deviceId: String) {
            removedFingerprints += deviceId
            pins.remove(deviceId)
        }
    }

    private class FakeMediaCastController : MediaCastController {
        val sessionFlow = MutableStateFlow<CastSessionState>(CastSessionState.Idle)
        val devicesFlow = MutableStateFlow<List<CastDeviceInfo>>(emptyList())
        val selectedFlow = MutableStateFlow<CastDeviceInfo?>(null)
        val serverRunningFlow = MutableStateFlow(false)

        override val sessionState: StateFlow<CastSessionState> = sessionFlow
        override val discoveredDevices: StateFlow<List<CastDeviceInfo>> = devicesFlow
        override val selectedDevice: StateFlow<CastDeviceInfo?> = selectedFlow
        override val isServerRunning: StateFlow<Boolean> = serverRunningFlow

        var startDiscoveryCount = 0
        var stopDiscoveryCount = 0
        var disconnectCount = 0
        var stopCount = 0
        var lastSelectedDeviceId: String? = null
        var lastCastUri: String? = null
        var lastSeekPositionMs: Long? = null

        var nextSelectResult: Result<Unit> = Result.success(Unit)
        var nextCastMediaResult: Result<Unit> = Result.success(Unit)
        var nextToggleResult: Result<Unit> = Result.success(Unit)
        var nextSeekResult: Result<Unit> = Result.success(Unit)

        override fun startDeviceDiscovery() {
            startDiscoveryCount++
        }

        override fun stopDeviceDiscovery() {
            stopDiscoveryCount++
        }

        override fun selectDevice(deviceId: String): Result<Unit> {
            lastSelectedDeviceId = deviceId
            if (nextSelectResult.isFailure) {
                return nextSelectResult
            }
            val found = devicesFlow.value.firstOrNull { it.id == deviceId }
                ?: return Result.failure(IllegalArgumentException("Cast device not found"))
            val connected = found.copy(isConnected = true)
            selectedFlow.value = connected
            devicesFlow.value = devicesFlow.value.map {
                it.copy(isConnected = it.id == deviceId)
            }
            sessionFlow.value = CastSessionState.Connected(connected.name)
            return Result.success(Unit)
        }

        override fun disconnectDevice() {
            disconnectCount++
            serverRunningFlow.value = false
            selectedFlow.value = null
            devicesFlow.value = devicesFlow.value.map { it.copy(isConnected = false) }
            sessionFlow.value = CastSessionState.Idle
        }

        override suspend fun castLocalMedia(uriString: String): Result<Unit> {
            lastCastUri = uriString
            if (nextCastMediaResult.isFailure) {
                val error = nextCastMediaResult.exceptionOrNull()
                serverRunningFlow.value = false
                if (error is UnsupportedCastFormatException) {
                    sessionFlow.value = CastSessionState.Error(
                        reason = error.reason,
                        nextStep = error.nextStep,
                    )
                }
                return nextCastMediaResult
            }
            serverRunningFlow.value = true
            sessionFlow.value = CastSessionState.Playing(
                title = "Sample Media",
                kind = if (uriString.contains("audio")) CastMediaKind.AUDIO else CastMediaKind.VIDEO,
                isPaused = false,
                positionMs = 1_000L,
                durationMs = 120_000L,
            )
            return Result.success(Unit)
        }

        override suspend fun togglePlayPause(): Result<Unit> {
            if (nextToggleResult.isFailure) return nextToggleResult
            val current = sessionFlow.value as? CastSessionState.Playing
                ?: return Result.failure(IllegalStateException("Nothing playing"))
            sessionFlow.value = current.copy(isPaused = !current.isPaused)
            return Result.success(Unit)
        }

        override suspend fun seekTo(positionMs: Long): Result<Unit> {
            if (nextSeekResult.isFailure) return nextSeekResult
            lastSeekPositionMs = positionMs
            val current = sessionFlow.value as? CastSessionState.Playing
                ?: return Result.failure(IllegalStateException("Nothing playing"))
            sessionFlow.value = current.copy(positionMs = positionMs)
            return Result.success(Unit)
        }

        override suspend fun stop() {
            stopCount++
            serverRunningFlow.value = false
            val device = selectedFlow.value
            sessionFlow.value = if (device != null) {
                CastSessionState.Connected(device.name)
            } else {
                CastSessionState.Idle
            }
        }
    }
}
