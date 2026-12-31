package com.pocketpilot.app

import com.pocketpilot.app.ui.CapabilityUiState
import com.pocketpilot.app.ui.MainViewModel
import com.pocketpilot.app.ui.PocketPilotDestination
import com.pocketpilot.core.cast.CastCapabilityChecker
import com.pocketpilot.core.data.model.CapabilityReport
import com.pocketpilot.core.data.model.CapabilitySupport
import com.pocketpilot.core.data.model.DeviceType
import com.pocketpilot.core.data.model.SavedDevice
import com.pocketpilot.core.data.model.ThemeMode
import com.pocketpilot.core.data.repository.DeviceRepository
import com.pocketpilot.core.data.repository.SettingsRepository
import com.pocketpilot.core.hid.HidCapabilityChecker
import com.pocketpilot.core.tv.TvNetworkCapabilityChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        settingsRepo = FakeSettingsRepository()
        deviceRepo = FakeDeviceRepository()
        hidChecker = FakeHidCapabilityChecker()
        tvChecker = FakeTvNetworkCapabilityChecker()
        castChecker = FakeCastCapabilityChecker()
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
    )

    @Test
    fun initialLoadPopulatesAllCapabilitiesAndDefaultsToDarkTheme() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(ThemeMode.DARK, state.themeMode)
        assertTrue(state.savedDevices.isEmpty())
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
    fun checkerExceptionsMapToCapabilityErrorState() = runTest {
        hidChecker.failure = IllegalStateException("Bluetooth service unavailable")
        tvChecker.failure = RuntimeException("   ")
        castChecker.failure = SecurityException("Network state restricted")

        val viewModel = createViewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value

        val tabletError = state.tabletCapability as CapabilityUiState.Error
        assertEquals("Bluetooth service unavailable", tabletError.reason)
        assertEquals(MainViewModel.DEFAULT_ERROR_NEXT_STEP, tabletError.nextStep)

        val tvError = state.tvCapability as CapabilityUiState.Error
        assertEquals(MainViewModel.DEFAULT_ERROR_REASON, tvError.reason)
        assertEquals(MainViewModel.DEFAULT_ERROR_NEXT_STEP, tvError.nextStep)

        val castError = state.castCapability as CapabilityUiState.Error
        assertEquals("Network state restricted", castError.reason)
        assertEquals(MainViewModel.DEFAULT_ERROR_NEXT_STEP, castError.nextStep)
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
}
