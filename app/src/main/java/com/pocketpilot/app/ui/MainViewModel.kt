package com.pocketpilot.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
import com.pocketpilot.core.hid.HidKeyMapper
import com.pocketpilot.core.hid.HidMouseButton
import com.pocketpilot.core.hid.HidShortcut
import com.pocketpilot.core.hid.HidSpecialKey
import com.pocketpilot.core.hid.HidState
import com.pocketpilot.core.tv.TvNetworkCapabilityChecker
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@HiltViewModel
class MainViewModel internal constructor(
    private val settingsRepository: SettingsRepository,
    private val deviceRepository: DeviceRepository,
    private val hidCapabilityChecker: HidCapabilityChecker,
    private val tvNetworkCapabilityChecker: TvNetworkCapabilityChecker,
    private val castCapabilityChecker: CastCapabilityChecker,
    private val hidController: HidController,
    private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    @Inject
    constructor(
        settingsRepository: SettingsRepository,
        deviceRepository: DeviceRepository,
        hidCapabilityChecker: HidCapabilityChecker,
        tvNetworkCapabilityChecker: TvNetworkCapabilityChecker,
        castCapabilityChecker: CastCapabilityChecker,
        hidController: HidController,
    ) : this(
        settingsRepository = settingsRepository,
        deviceRepository = deviceRepository,
        hidCapabilityChecker = hidCapabilityChecker,
        tvNetworkCapabilityChecker = tvNetworkCapabilityChecker,
        castCapabilityChecker = castCapabilityChecker,
        hidController = hidController,
        ioDispatcher = Dispatchers.IO,
    )

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val deviceSaveMutex = Mutex()
    private var lastAutoSavedAddress: String? = null

    init {
        observeSettings()
        observeDevices()
        observeHidState()
        observeBondedDevices()
        refreshCapabilities()
        refreshBondedDevices()
    }

    private fun observeSettings() {
        viewModelScope.launch {
            settingsRepository.themeMode
                .catch { emit(ThemeMode.DARK) }
                .collect { mode ->
                    _uiState.update { it.copy(themeMode = mode) }
                }
        }
    }

    private fun observeDevices() {
        viewModelScope.launch {
            deviceRepository.savedDevices
                .catch { emit(emptyList()) }
                .collect { devices ->
                    _uiState.update { state ->
                        val validSelection = state.selectedDeviceId?.takeIf { selectedId ->
                            devices.any { it.id == selectedId }
                        }
                        state.copy(
                            savedDevices = devices,
                            selectedDeviceId = validSelection,
                        )
                    }
                }
        }
    }

    private fun observeHidState() {
        viewModelScope.launch {
            hidController.state.collect { hidState ->
                val newlyConnected = hidState as? HidState.Connected
                _uiState.update { state ->
                    val previousConnected = state.hidState as? HidState.Connected
                    val isNewConnection = newlyConnected != null &&
                        previousConnected?.deviceAddress != newlyConnected.deviceAddress
                    state.copy(
                        hidState = hidState,
                        isDragLocked = if (newlyConnected != null) state.isDragLocked else false,
                        tabletFeedback = if (isNewConnection) null else state.tabletFeedback,
                        selectedDeviceId = if (isNewConnection) {
                            newlyConnected.deviceAddress
                        } else {
                            state.selectedDeviceId
                        },
                    )
                }

                if (newlyConnected != null) {
                    if (lastAutoSavedAddress != newlyConnected.deviceAddress) {
                        lastAutoSavedAddress = newlyConnected.deviceAddress
                        persistConnectedTabletIfMissing(
                            name = newlyConnected.deviceName,
                            address = newlyConnected.deviceAddress,
                        )
                    }
                } else {
                    lastAutoSavedAddress = null
                }
            }
        }
    }

    private fun observeBondedDevices() {
        viewModelScope.launch {
            hidController.bondedDevices.collect { devices ->
                _uiState.update { it.copy(bondedDevices = devices) }
            }
        }
    }

    private fun persistConnectedTabletIfMissing(
        name: String,
        address: String,
    ) {
        viewModelScope.launch {
            deviceSaveMutex.withLock {
                try {
                    val existing = deviceRepository.savedDevices
                        .catch { emit(emptyList()) }
                        .first()
                        .firstOrNull { it.id == address }
                    if (existing == null) {
                        deviceRepository.save(
                            SavedDevice(
                                id = address,
                                name = name.ifBlank { address },
                                type = DeviceType.TABLET,
                                addressHint = address.takeLast(5),
                            ),
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Best-effort persistence; do not interrupt an active HID connection.
                }
            }
        }
    }

    fun refreshCapabilities() {
        refreshTabletCapability()
        refreshTvCapability()
        refreshCastCapability()
    }

    fun refreshTabletCapability() {
        _uiState.update { it.copy(tabletCapability = CapabilityUiState.Loading) }
        viewModelScope.launch {
            val result = runCapabilityCheck { hidCapabilityChecker.checkBluetoothAndHid() }
            _uiState.update { state ->
                val clearDeniedBanner = result is CapabilityUiState.Ready &&
                    result.report.support != CapabilitySupport.PERMISSION_REQUIRED
                state.copy(
                    tabletCapability = result,
                    bluetoothPermissionDenied = if (clearDeniedBanner) false else state.bluetoothPermissionDenied,
                )
            }
        }
    }

    fun refreshTvCapability() {
        _uiState.update { it.copy(tvCapability = CapabilityUiState.Loading) }
        viewModelScope.launch {
            val result = runCapabilityCheck { tvNetworkCapabilityChecker.checkWifiAndNsd() }
            _uiState.update { it.copy(tvCapability = result) }
        }
    }

    fun refreshCastCapability() {
        _uiState.update { it.copy(castCapability = CapabilityUiState.Loading) }
        viewModelScope.launch {
            val result = runCapabilityCheck { castCapabilityChecker.checkCastReadiness() }
            _uiState.update { it.copy(castCapability = result) }
        }
    }

    fun onBluetoothPermissionDenied() {
        _uiState.update { it.copy(bluetoothPermissionDenied = true) }
        refreshTabletCapability()
    }

    fun onBluetoothPermissionGranted() {
        _uiState.update { it.copy(bluetoothPermissionDenied = false) }
        refreshTabletCapability()
        refreshBondedDevices()
    }

    fun onBluetoothDiscoverableDenied() {
        setTabletFeedback(
            kind = TabletFeedbackKind.WARNING,
            message = HID_DISCOVERABLE_DENIED_MESSAGE,
        )
    }

    fun onBluetoothDiscoverableFailed() {
        setTabletFeedback(
            kind = TabletFeedbackKind.ERROR,
            message = HID_DISCOVERABLE_FAILED_MESSAGE,
        )
    }

    fun startHid() {
        _uiState.update { it.copy(tabletFeedback = null) }
        hidController.start()
    }

    fun stopHid() {
        _uiState.update { it.copy(isDragLocked = false, tabletFeedback = null) }
        hidController.stop()
    }

    fun refreshBondedDevices() {
        hidController.refreshBondedDevices()
    }

    fun connectTablet(host: BondedHidHost) {
        viewModelScope.launch {
            val result = hidController.connect(host.address)
            if (result.isFailure) {
                setTabletFeedback(
                    kind = TabletFeedbackKind.ERROR,
                    message = mapHidFailure(
                        throwable = result.exceptionOrNull(),
                        defaultMessage = HID_CONNECT_ERROR_MESSAGE,
                    ),
                )
            } else {
                _uiState.update { it.copy(tabletFeedback = null) }
            }
        }
    }

    fun connectSavedTablet(device: SavedDevice) {
        if (device.type != DeviceType.TABLET) {
            selectDevice(device.id)
            return
        }
        val currentHid = hidController.state.value
        if (currentHid is HidState.Connected && currentHid.deviceAddress == device.id) {
            selectDevice(device.id)
            return
        }
        selectDevice(device.id)
        if (currentHid !is HidState.Ready && currentHid !is HidState.Connected) {
            setTabletFeedback(
                kind = TabletFeedbackKind.WARNING,
                message = HID_START_FIRST_MESSAGE,
            )
            return
        }
        viewModelScope.launch {
            val result = hidController.connect(device.id)
            if (result.isFailure) {
                setTabletFeedback(
                    kind = TabletFeedbackKind.ERROR,
                    message = mapHidFailure(
                        throwable = result.exceptionOrNull(),
                        defaultMessage = HID_CONNECT_ERROR_MESSAGE,
                    ),
                )
            } else {
                _uiState.update { it.copy(tabletFeedback = null) }
            }
        }
    }

    fun disconnectTablet() {
        val hadDragLock = _uiState.value.isDragLocked
        _uiState.update { it.copy(isDragLocked = false, tabletFeedback = null) }
        viewModelScope.launch {
            if (hadDragLock) {
                hidController.sendMouseButtonState(0)
            }
            hidController.disconnect()
        }
    }

    fun renameDevice(id: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            try {
                deviceRepository.rename(id, trimmed)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                setTabletFeedback(
                    kind = TabletFeedbackKind.ERROR,
                    message = DEVICE_RENAME_ERROR_MESSAGE,
                )
            }
        }
    }

    fun forgetDevice(id: String) {
        viewModelScope.launch {
            try {
                deviceRepository.remove(id)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                setTabletFeedback(
                    kind = TabletFeedbackKind.ERROR,
                    message = DEVICE_FORGET_ERROR_MESSAGE,
                )
            }
        }
    }

    fun setTabletInputMode(mode: TabletInputMode) {
        _uiState.update { it.copy(tabletInputMode = mode) }
    }

    fun dismissTabletFeedback() {
        _uiState.update { it.copy(tabletFeedback = null) }
    }

    /**
     * Sends US-ASCII text via [HidController]. Never logs [text].
     * Advances [MainUiState.textSendSuccessVersion] only when [HidController.sendText] succeeds.
     */
    fun sendTabletText(text: String) {
        if (text.isEmpty() || _uiState.value.isSendingText) return
        val (_, skippedCount) = HidKeyMapper.encodeText(text)
        _uiState.update { it.copy(isSendingText = true) }
        viewModelScope.launch {
            try {
                val result = hidController.sendText(text)
                if (result.isSuccess) {
                    val warning = if (skippedCount > 0) {
                        TabletFeedback(
                            kind = TabletFeedbackKind.WARNING,
                            message = buildSkippedCharactersMessage(skippedCount),
                        )
                    } else {
                        null
                    }
                    _uiState.update { state ->
                        state.copy(
                            textSendSuccessVersion = state.textSendSuccessVersion + 1,
                            tabletFeedback = warning,
                        )
                    }
                } else {
                    val error = result.exceptionOrNull()
                    val message = if (error is IllegalArgumentException) {
                        HID_UNSUPPORTED_TEXT_MESSAGE
                    } else {
                        mapHidFailure(
                            throwable = error,
                            defaultMessage = HID_SEND_TEXT_ERROR_MESSAGE,
                        )
                    }
                    setTabletFeedback(kind = TabletFeedbackKind.ERROR, message = message)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                setTabletFeedback(
                    kind = TabletFeedbackKind.ERROR,
                    message = HID_SEND_TEXT_ERROR_MESSAGE,
                )
            } finally {
                _uiState.update { it.copy(isSendingText = false) }
            }
        }
    }

    fun sendTabletKey(key: HidSpecialKey) {
        viewModelScope.launch {
            val result = hidController.sendSpecialKey(key)
            handleInputResult(result, HID_SEND_INPUT_ERROR_MESSAGE)
        }
    }

    fun sendTabletShortcut(shortcut: HidShortcut) {
        viewModelScope.launch {
            val result = hidController.sendShortcut(shortcut)
            handleInputResult(result, HID_SEND_INPUT_ERROR_MESSAGE)
        }
    }

    fun sendTabletMouseMove(dx: Int, dy: Int) {
        if (dx == 0 && dy == 0) return
        viewModelScope.launch {
            val result = hidController.sendMouseMove(dx, dy)
            if (result.isFailure) {
                setTabletFeedback(
                    kind = TabletFeedbackKind.ERROR,
                    message = mapHidFailure(
                        throwable = result.exceptionOrNull(),
                        defaultMessage = HID_SEND_INPUT_ERROR_MESSAGE,
                    ),
                )
            }
        }
    }

    fun sendTabletMouseClick(button: HidMouseButton) {
        viewModelScope.launch {
            val result = hidController.sendMouseClick(button)
            if (result.isSuccess && _uiState.value.isDragLocked) {
                _uiState.update { it.copy(isDragLocked = false) }
            }
            handleInputResult(result, HID_SEND_INPUT_ERROR_MESSAGE)
        }
    }

    fun sendTabletMouseScroll(delta: Int) {
        if (delta == 0) return
        viewModelScope.launch {
            val result = hidController.sendMouseScroll(delta)
            if (result.isFailure) {
                setTabletFeedback(
                    kind = TabletFeedbackKind.ERROR,
                    message = mapHidFailure(
                        throwable = result.exceptionOrNull(),
                        defaultMessage = HID_SEND_INPUT_ERROR_MESSAGE,
                    ),
                )
            }
        }
    }

    fun setDragLock(locked: Boolean) {
        val buttonsMask = if (locked) HidMouseButton.LEFT.bit else 0
        viewModelScope.launch {
            val result = hidController.sendMouseButtonState(buttonsMask)
            if (result.isSuccess) {
                _uiState.update { state ->
                    state.copy(
                        isDragLocked = locked,
                        tabletFeedback = if (state.tabletFeedback?.kind == TabletFeedbackKind.ERROR) {
                            null
                        } else {
                            state.tabletFeedback
                        },
                    )
                }
            } else {
                setTabletFeedback(
                    kind = TabletFeedbackKind.ERROR,
                    message = mapHidFailure(
                        throwable = result.exceptionOrNull(),
                        defaultMessage = HID_SEND_INPUT_ERROR_MESSAGE,
                    ),
                )
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            try {
                settingsRepository.setThemeMode(mode)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep UI responsive even if storage write unexpectedly fails.
                _uiState.update { it.copy(themeMode = mode) }
            }
        }
    }

    fun setDevicePickerOpen(open: Boolean) {
        _uiState.update { it.copy(isDevicePickerOpen = open) }
    }

    fun setThemeSheetOpen(open: Boolean) {
        _uiState.update { it.copy(isThemeSheetOpen = open) }
    }

    fun selectDevice(deviceId: String?) {
        _uiState.update { state ->
            val validId = deviceId?.takeIf { id -> state.savedDevices.any { it.id == id } }
            state.copy(
                selectedDeviceId = validId,
                isDevicePickerOpen = false,
            )
        }
    }

    override fun onCleared() {
        hidController.stop()
        super.onCleared()
    }

    private fun handleInputResult(result: Result<Unit>, defaultErrorMessage: String) {
        if (result.isSuccess) {
            if (_uiState.value.tabletFeedback?.kind == TabletFeedbackKind.ERROR) {
                _uiState.update { it.copy(tabletFeedback = null) }
            }
        } else {
            setTabletFeedback(
                kind = TabletFeedbackKind.ERROR,
                message = mapHidFailure(
                    throwable = result.exceptionOrNull(),
                    defaultMessage = defaultErrorMessage,
                ),
            )
        }
    }

    private fun setTabletFeedback(kind: TabletFeedbackKind, message: String) {
        _uiState.update {
            it.copy(tabletFeedback = TabletFeedback(kind = kind, message = message))
        }
    }

    private suspend fun runCapabilityCheck(check: () -> CapabilityReport): CapabilityUiState {
        return try {
            withContext(ioDispatcher) {
                CapabilityUiState.Ready(check())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            CapabilityUiState.Error(
                reason = DEFAULT_ERROR_REASON,
                nextStep = DEFAULT_ERROR_NEXT_STEP,
            )
        }
    }

    private fun mapHidFailure(
        throwable: Throwable?,
        defaultMessage: String,
    ): String {
        return when (throwable) {
            is SecurityException -> HID_PERMISSION_ERROR_MESSAGE
            is IllegalStateException -> HID_NOT_CONNECTED_ERROR_MESSAGE
            else -> defaultMessage
        }
    }

    companion object {
        const val DEFAULT_ERROR_REASON =
            "Could not complete the capability check because of an unexpected system error."
        const val DEFAULT_ERROR_NEXT_STEP =
            "Tap Re-check to try again. If this keeps happening, check your phone settings and restart the app."
        const val HID_PERMISSION_ERROR_MESSAGE =
            "Nearby devices (Bluetooth) permission is required before connecting or sending input."
        const val HID_NOT_CONNECTED_ERROR_MESSAGE =
            "The tablet is not connected or Bluetooth could not deliver that action."
        const val HID_CONNECT_ERROR_MESSAGE =
            "Could not connect to the tablet. Check that it is paired, nearby, and unlocked."
        const val HID_START_FIRST_MESSAGE =
            "Start keyboard & touchpad on the Tablet tab before connecting."
        const val HID_SEND_TEXT_ERROR_MESSAGE =
            "Could not send text to the tablet. Check the Bluetooth connection and try again."
        const val HID_UNSUPPORTED_TEXT_MESSAGE =
            "No supported US-ASCII characters to send. Use letters, numbers, or basic punctuation."
        const val HID_SEND_INPUT_ERROR_MESSAGE =
            "Could not send input to the tablet. Check the Bluetooth connection and try again."
        const val HID_DISCOVERABLE_DENIED_MESSAGE =
            "Discoverable permission was denied. Allow Nearby devices advertising to pair your tablet."
        const val HID_DISCOVERABLE_FAILED_MESSAGE =
            "Could not open the Bluetooth discoverable prompt on this phone."
        const val DEVICE_RENAME_ERROR_MESSAGE =
            "Could not rename that device right now. Please try again."
        const val DEVICE_FORGET_ERROR_MESSAGE =
            "Could not remove that device right now. Please try again."

        internal fun buildSkippedCharactersMessage(skippedCount: Int): String {
            val noun = if (skippedCount == 1) "character was" else "characters were"
            return "Sent supported text. $skippedCount unsupported non-ASCII $noun skipped."
        }
    }
}
