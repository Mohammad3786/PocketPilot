package com.pocketpilot.app

import com.pocketpilot.app.ui.CapabilityUiState
import com.pocketpilot.app.ui.MainViewModel
import com.pocketpilot.app.ui.PocketPilotDestination
import com.pocketpilot.app.ui.TabletFeedbackKind
import com.pocketpilot.app.ui.TabletInputMode
import com.pocketpilot.core.cast.CastCapabilityChecker
import com.pocketpilot.core.data.model.CapabilityReport
import com.pocketpilot.core.data.model.CapabilitySupport
import com.pocketpilot.core.data.model.DeviceType
import com.pocketpilot.core.data.model.SavedDevice
import com.pocketpilot.core.data.model.ThemeMode
import com.pocketpilot.core.data.repository.DeviceRepository
import com.pocketpilot.core.data.repository.SettingsRepository
import com.pocketpilot.core.hid.BondedHidHost
import com.pocketpilot.core.hid.HidCapabilityChecker
import com.pocketpilot.core.hid.HidController
import com.pocketpilot.core.hid.HidMouseButton
import com.pocketpilot.core.hid.HidShortcut
import com.pocketpilot.core.hid.HidSpecialKey
import com.pocketpilot.core.hid.HidState
import com.pocketpilot.core.tv.TvNetworkCapabilityChecker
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

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        settingsRepo = FakeSettingsRepository()
        deviceRepo = FakeDeviceRepository()
        hidChecker = FakeHidCapabilityChecker()
        tvChecker = FakeTvNetworkCapabilityChecker()
        castChecker = FakeCastCapabilityChecker()
        hidController = FakeHidController()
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
}
