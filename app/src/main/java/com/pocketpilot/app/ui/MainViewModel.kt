package com.pocketpilot.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pocketpilot.core.cast.CastCapabilityChecker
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
import com.pocketpilot.core.hid.HidKeyMapper
import com.pocketpilot.core.hid.HidMouseButton
import com.pocketpilot.core.hid.HidShortcut
import com.pocketpilot.core.hid.HidSpecialKey
import com.pocketpilot.core.hid.HidState
import com.pocketpilot.core.tv.DiscoveredTv
import com.pocketpilot.core.tv.TvConnectionState
import com.pocketpilot.core.tv.TvController
import com.pocketpilot.core.tv.TvDiscovery
import com.pocketpilot.core.tv.TvKey
import com.pocketpilot.core.tv.TvNetworkCapabilityChecker
import com.pocketpilot.core.tv.TvPairingController
import com.pocketpilot.core.tv.TvPairingState
import com.pocketpilot.core.tv.protocol.AndroidTvProtocol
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
    private val tvDiscovery: TvDiscovery,
    private val tvPairingController: TvPairingController,
    private val tvController: TvController,
    private val deviceKeyStore: DeviceKeyStore,
    private val castController: MediaCastController,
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
        tvDiscovery: TvDiscovery,
        tvPairingController: TvPairingController,
        tvController: TvController,
        deviceKeyStore: DeviceKeyStore,
        castController: MediaCastController,
    ) : this(
        settingsRepository = settingsRepository,
        deviceRepository = deviceRepository,
        hidCapabilityChecker = hidCapabilityChecker,
        tvNetworkCapabilityChecker = tvNetworkCapabilityChecker,
        castCapabilityChecker = castCapabilityChecker,
        hidController = hidController,
        tvDiscovery = tvDiscovery,
        tvPairingController = tvPairingController,
        tvController = tvController,
        deviceKeyStore = deviceKeyStore,
        castController = castController,
        ioDispatcher = Dispatchers.IO,
    )

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val deviceSaveMutex = Mutex()
    private var lastAutoSavedAddress: String? = null
    private var lastHandledPairedKey: String? = null
    private var lastPairingTv: DiscoveredTv? = null
    private var hasAttemptedAutoReconnect = false
    private var userDisconnectedTv = false
    private var snackbarIdCounter = 0L

    init {
        observeSettings()
        observeDevices()
        observeHidState()
        observeBondedDevices()
        observeTvDiscovery()
        observeTvPairing()
        observeTvConnection()
        observeTvDeviceStatus()
        observeCastState()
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
                    maybeAutoReconnectTv()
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

    private fun observeTvDiscovery() {
        viewModelScope.launch {
            tvDiscovery.discoveredTvs.collect { tvs ->
                _uiState.update { it.copy(discoveredTvs = tvs) }
            }
        }
        viewModelScope.launch {
            tvDiscovery.isScanning.collect { scanning ->
                _uiState.update { it.copy(isTvScanning = scanning) }
            }
        }
        viewModelScope.launch {
            tvDiscovery.discoveryError.collect { error ->
                _uiState.update { it.copy(tvDiscoveryError = error) }
            }
        }
    }

    private fun observeTvPairing() {
        viewModelScope.launch {
            tvPairingController.pairingState.collect { pairingState ->
                _uiState.update { it.copy(tvPairingState = pairingState) }
                if (pairingState is TvPairingState.Paired) {
                    val tv = pairingState.tv
                    val key = "${tv.id}@${tv.host}:${tv.port}"
                    if (lastHandledPairedKey != key) {
                        lastHandledPairedKey = key
                        tvDiscovery.stopDiscovery()
                        persistPairedTvAndConnect(tv)
                    }
                } else {
                    lastHandledPairedKey = null
                }
            }
        }
    }

    private fun observeTvConnection() {
        viewModelScope.launch {
            tvController.connectionState.collect { tvState ->
                _uiState.update { state ->
                    val previousState = state.tvConnectionState
                    val isNewConnection = tvState is TvConnectionState.Connected &&
                        previousState !is TvConnectionState.Connected
                    val clearedFeedback = if (isNewConnection && state.tvFeedback?.kind == TvFeedbackKind.ERROR) {
                        null
                    } else {
                        state.tvFeedback
                    }
                    val nextActiveId = when {
                        tvState is TvConnectionState.Disconnected &&
                            previousState !is TvConnectionState.Disconnected -> null
                        else -> state.activeTvDeviceId
                    }
                    state.copy(
                        tvConnectionState = tvState,
                        tvFeedback = clearedFeedback,
                        activeTvDeviceId = nextActiveId,
                        selectedDeviceId = if (isNewConnection && state.activeTvDeviceId != null) {
                            state.activeTvDeviceId
                        } else {
                            state.selectedDeviceId
                        },
                    )
                }
            }
        }
    }

    private fun observeTvDeviceStatus() {
        viewModelScope.launch {
            tvController.deviceStatus.collect { status ->
                _uiState.update { it.copy(tvDeviceStatus = status) }
            }
        }
    }

    private fun observeCastState() {
        viewModelScope.launch {
            castController.sessionState.collect { castState ->
                _uiState.update { state ->
                    val shouldClearError = (
                        castState is CastSessionState.Connected ||
                            castState is CastSessionState.Preparing ||
                            castState is CastSessionState.Playing
                        ) && state.castFeedback?.kind == CastFeedbackKind.ERROR
                    state.copy(
                        castSessionState = castState,
                        castFeedback = if (shouldClearError) null else state.castFeedback,
                    )
                }
            }
        }
        viewModelScope.launch {
            castController.discoveredDevices.collect { devices ->
                _uiState.update { it.copy(discoveredCastDevices = devices) }
            }
        }
        viewModelScope.launch {
            castController.selectedDevice.collect { device ->
                _uiState.update { it.copy(selectedCastDevice = device) }
            }
        }
        viewModelScope.launch {
            castController.isServerRunning.collect { running ->
                _uiState.update { it.copy(isCastServerRunning = running) }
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

    private fun persistPairedTvAndConnect(tv: DiscoveredTv) {
        viewModelScope.launch {
            val savedDevice = deviceSaveMutex.withLock {
                val existing = try {
                    deviceRepository.savedDevices
                        .catch { emit(emptyList()) }
                        .first()
                        .firstOrNull { it.id == tv.id }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }

                // Preserve user-renamed custom name when re-pairing, while updating the IP hint.
                val device = SavedDevice(
                    id = tv.id,
                    name = existing?.name?.ifBlank { null } ?: tv.name.ifBlank { tv.host },
                    type = DeviceType.TV,
                    addressHint = tv.host,
                )
                try {
                    deviceRepository.save(device)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Continue connecting even if metadata save fails unexpectedly.
                }
                device
            }

            userDisconnectedTv = false
            _uiState.update {
                it.copy(
                    activeTvDeviceId = savedDevice.id,
                    selectedDeviceId = savedDevice.id,
                    tvFeedback = null,
                )
            }

            val result = tvController.connect(savedDevice)
            if (result.isFailure) {
                val stateAfter = tvController.connectionState.value
                if (stateAfter !is TvConnectionState.Error && stateAfter !is TvConnectionState.NeedsPairing) {
                    setTvFeedback(
                        kind = TvFeedbackKind.ERROR,
                        message = mapTvFailure(result.exceptionOrNull(), TV_CONNECT_ERROR_MESSAGE),
                    )
                }
            }
        }
    }

    private fun maybeAutoReconnectTv() {
        if (hasAttemptedAutoReconnect || userDisconnectedTv) return
        val state = _uiState.value
        val tvReady = state.tvCapability is CapabilityUiState.Ready &&
            state.tvCapability.report.support == CapabilitySupport.SUPPORTED
        if (!tvReady) return
        if (tvController.connectionState.value !is TvConnectionState.Disconnected) return

        val firstSavedTv = state.savedDevices.firstOrNull { it.type == DeviceType.TV } ?: return
        hasAttemptedAutoReconnect = true
        _uiState.update { it.copy(activeTvDeviceId = firstSavedTv.id) }
        viewModelScope.launch {
            tvController.connect(firstSavedTv)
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
            maybeAutoReconnectTv()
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

    fun onOpenSettingsFailed() {
        setTabletFeedback(
            kind = TabletFeedbackKind.ERROR,
            message = OPEN_SETTINGS_FAILED_MESSAGE,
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

    fun connectSavedTablet(
        device: SavedDevice,
        currentRoute: String? = null,
    ) {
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
            if (currentRoute != null && currentRoute != PocketPilotDestination.TABLET.route) {
                emitSnackbar(
                    message = HID_START_FIRST_MESSAGE,
                    targetRoute = PocketPilotDestination.TABLET.route,
                    actionLabel = SNACKBAR_ACTION_OPEN_TABLET,
                )
            }
            return
        }
        viewModelScope.launch {
            val result = hidController.connect(device.id)
            if (result.isFailure) {
                val message = mapHidFailure(
                    throwable = result.exceptionOrNull(),
                    defaultMessage = HID_CONNECT_ERROR_MESSAGE,
                )
                setTabletFeedback(
                    kind = TabletFeedbackKind.ERROR,
                    message = message,
                )
                if (currentRoute != null && currentRoute != PocketPilotDestination.TABLET.route) {
                    emitSnackbar(
                        message = message,
                        targetRoute = PocketPilotDestination.TABLET.route,
                        actionLabel = SNACKBAR_ACTION_OPEN_TABLET,
                    )
                }
            } else {
                _uiState.update { it.copy(tabletFeedback = null) }
                if (currentRoute != null && currentRoute != PocketPilotDestination.TABLET.route) {
                    emitSnackbar(
                        message = "Connecting to ${device.name}…",
                        targetRoute = PocketPilotDestination.TABLET.route,
                        actionLabel = SNACKBAR_ACTION_OPEN_TABLET,
                    )
                }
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

    fun startTvDiscovery() {
        _uiState.update { it.copy(tvFeedback = null) }
        tvDiscovery.startDiscovery()
    }

    fun stopTvDiscovery() {
        tvDiscovery.stopDiscovery()
    }

    fun setAddTvByIpOpen(open: Boolean) {
        _uiState.update { it.copy(isAddTvByIpOpen = open) }
    }

    fun beginTvPairing(tv: DiscoveredTv) {
        lastPairingTv = tv
        tvDiscovery.stopDiscovery()
        _uiState.update { it.copy(tvFeedback = null) }
        viewModelScope.launch {
            val result = tvPairingController.beginPairing(tv)
            if (result.isFailure && tvPairingController.pairingState.value !is TvPairingState.Failed) {
                setTvFeedback(
                    kind = TvFeedbackKind.ERROR,
                    message = mapTvFailure(result.exceptionOrNull(), TV_PAIRING_START_ERROR_MESSAGE),
                )
            }
        }
    }

    fun beginManualTvPairing(name: String, host: String) {
        val parsed = parseManualTvHost(host)
        if (parsed == null) {
            setTvFeedback(
                kind = TvFeedbackKind.ERROR,
                message = TV_INVALID_HOST_MESSAGE,
            )
            return
        }
        val (cleanHost, port) = parsed
        val existing = _uiState.value.savedTvs.firstOrNull {
            extractHostFromAddressHint(it.addressHint).equals(cleanHost, ignoreCase = true)
        }
        val tv = DiscoveredTv(
            id = existing?.id ?: "manual:$cleanHost",
            name = name.trim().ifBlank { existing?.name ?: cleanHost },
            host = cleanHost,
            port = port,
        )
        _uiState.update { it.copy(isAddTvByIpOpen = false) }
        beginTvPairing(tv)
    }

    fun repairActiveTv() {
        val state = _uiState.value
        val needsPairingName = (state.tvConnectionState as? TvConnectionState.NeedsPairing)?.deviceName
        val target = state.activeTvDeviceId?.let { id ->
            state.savedTvs.firstOrNull { it.id == id }
        } ?: needsPairingName?.let { name ->
            state.savedTvs.firstOrNull { it.name == name }
        }

        if (target == null) {
            startTvDiscovery()
            return
        }
        val host = extractHostFromAddressHint(target.addressHint)
        if (host.isBlank()) {
            _uiState.update { it.copy(isAddTvByIpOpen = true) }
            return
        }
        beginTvPairing(
            DiscoveredTv(
                id = target.id,
                name = target.name,
                host = host,
                port = AndroidTvProtocol.PAIRING_PORT,
            ),
        )
    }

    fun retryLastTvPairing() {
        val lastTv = lastPairingTv ?: return
        beginTvPairing(lastTv)
    }

    /**
     * Submits the 6-character hex pairing code shown on the TV.
     * Security invariant: NEVER logs [code].
     */
    fun submitTvPairingCode(code: String) {
        val cleaned = code.trim().uppercase()
        if (cleaned.length != AndroidTvProtocol.ENCODING_SYMBOL_LENGTH ||
            !cleaned.all { it.isHexDigit() }
        ) {
            return
        }
        viewModelScope.launch {
            val result = tvPairingController.submitPairingCode(cleaned)
            if (result.isFailure && tvPairingController.pairingState.value !is TvPairingState.Failed) {
                setTvFeedback(
                    kind = TvFeedbackKind.ERROR,
                    message = TV_PAIRING_VERIFY_ERROR_MESSAGE,
                )
            }
        }
    }

    fun cancelTvPairing() {
        tvPairingController.cancelPairing()
    }

    fun connectTv(
        device: SavedDevice,
        fromDevicePicker: Boolean = false,
        currentRoute: String? = null,
    ) {
        if (device.type != DeviceType.TV) {
            selectDevice(device.id)
            return
        }
        val currentTvState = tvController.connectionState.value
        if (currentTvState is TvConnectionState.Connected &&
            _uiState.value.activeTvDeviceId == device.id
        ) {
            selectDevice(device.id)
            return
        }

        userDisconnectedTv = false
        hasAttemptedAutoReconnect = true
        _uiState.update {
            it.copy(
                activeTvDeviceId = device.id,
                selectedDeviceId = device.id,
                isDevicePickerOpen = false,
                tvFeedback = null,
            )
        }

        if (fromDevicePicker && currentRoute != null && currentRoute != PocketPilotDestination.TV.route) {
            emitSnackbar(
                message = "Connecting to ${device.name}…",
                targetRoute = PocketPilotDestination.TV.route,
                actionLabel = SNACKBAR_ACTION_OPEN_TV,
            )
        }

        viewModelScope.launch {
            val result = tvController.connect(device)
            if (result.isFailure) {
                val stateAfter = tvController.connectionState.value
                if (stateAfter !is TvConnectionState.Error && stateAfter !is TvConnectionState.NeedsPairing) {
                    val message = mapTvFailure(result.exceptionOrNull(), TV_CONNECT_ERROR_MESSAGE)
                    setTvFeedback(kind = TvFeedbackKind.ERROR, message = message)
                }
            }
        }
    }

    fun disconnectTv() {
        userDisconnectedTv = true
        _uiState.update { it.copy(tvFeedback = null) }
        viewModelScope.launch {
            tvController.disconnect()
        }
    }

    fun sendTvKey(key: TvKey) {
        viewModelScope.launch {
            try {
                val result = tvController.sendKey(key)
                if (result.isSuccess) {
                    if (_uiState.value.tvFeedback?.kind == TvFeedbackKind.ERROR) {
                        _uiState.update { it.copy(tvFeedback = null) }
                    }
                } else {
                    setTvFeedback(
                        kind = TvFeedbackKind.ERROR,
                        message = mapTvFailure(result.exceptionOrNull(), TV_SEND_KEY_ERROR_MESSAGE),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                setTvFeedback(
                    kind = TvFeedbackKind.ERROR,
                    message = TV_SEND_KEY_ERROR_MESSAGE,
                )
            }
        }
    }

    /**
     * Sends text to the connected TV. NEVER logs [text].
     * Advances [MainUiState.tvTextSendSuccessVersion] only when [TvController.sendText] succeeds.
     */
    fun sendTvText(text: String) {
        if (text.isEmpty() || _uiState.value.isSendingTvText) return
        _uiState.update { it.copy(isSendingTvText = true) }
        viewModelScope.launch {
            try {
                val result = tvController.sendText(text)
                if (result.isSuccess) {
                    _uiState.update { state ->
                        state.copy(
                            tvTextSendSuccessVersion = state.tvTextSendSuccessVersion + 1,
                            tvFeedback = if (state.tvFeedback?.kind == TvFeedbackKind.ERROR) {
                                null
                            } else {
                                state.tvFeedback
                            },
                        )
                    }
                } else {
                    setTvFeedback(
                        kind = TvFeedbackKind.ERROR,
                        message = mapTvFailure(result.exceptionOrNull(), TV_SEND_TEXT_ERROR_MESSAGE),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                setTvFeedback(
                    kind = TvFeedbackKind.ERROR,
                    message = TV_SEND_TEXT_ERROR_MESSAGE,
                )
            } finally {
                _uiState.update { it.copy(isSendingTvText = false) }
            }
        }
    }

    fun dismissTvFeedback() {
        _uiState.update { it.copy(tvFeedback = null) }
    }

    fun dismissSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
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
        val state = _uiState.value
        val wasActiveTv = state.activeTvDeviceId == id &&
            state.tvConnectionState !is TvConnectionState.Disconnected
        viewModelScope.launch {
            try {
                deviceRepository.remove(id)
                try {
                    deviceKeyStore.removePinnedServerFingerprint(id)
                } catch (_: Exception) {
                    // Best-effort pin removal; device metadata is already removed.
                }
                if (wasActiveTv) {
                    userDisconnectedTv = true
                    _uiState.update { it.copy(activeTvDeviceId = null, tvFeedback = null) }
                    tvController.disconnect()
                }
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

    fun startCastDiscovery() {
        _uiState.update { it.copy(isCastScanning = true, castFeedback = null) }
        castController.startDeviceDiscovery()
    }

    fun stopCastDiscovery() {
        castController.stopDeviceDiscovery()
        _uiState.update { it.copy(isCastScanning = false) }
    }

    fun selectCastDevice(deviceId: String) {
        if (deviceId.isBlank()) return
        _uiState.update { it.copy(castFeedback = null) }
        val result = castController.selectDevice(deviceId)
        if (result.isFailure) {
            setCastFeedback(
                kind = CastFeedbackKind.ERROR,
                message = mapCastFailure(result.exceptionOrNull(), CAST_SELECT_ERROR_MESSAGE),
                nextStep = CAST_SELECT_ERROR_NEXT_STEP,
            )
        }
    }

    fun disconnectCastDevice() {
        _uiState.update { it.copy(castFeedback = null) }
        castController.disconnectDevice()
    }

    /**
     * Casts a user-picked local media content URI via [MediaCastController].
     * Privacy invariant: NEVER logs [uriString] or file names.
     */
    fun castSelectedMedia(uriString: String) {
        if (uriString.isBlank()) return
        _uiState.update { it.copy(castFeedback = null) }
        viewModelScope.launch {
            try {
                val result = castController.castLocalMedia(uriString)
                if (result.isFailure) {
                    val error = result.exceptionOrNull()
                    val currentState = castController.sessionState.value
                    when {
                        error is UnsupportedCastFormatException -> setCastFeedback(
                            kind = CastFeedbackKind.ERROR,
                            message = error.reason,
                            nextStep = error.nextStep,
                        )
                        currentState is CastSessionState.Error -> setCastFeedback(
                            kind = CastFeedbackKind.ERROR,
                            message = currentState.reason,
                            nextStep = currentState.nextStep,
                        )
                        else -> setCastFeedback(
                            kind = CastFeedbackKind.ERROR,
                            message = mapCastFailure(error, CAST_MEDIA_ERROR_MESSAGE),
                            nextStep = if (error is IllegalStateException) {
                                CAST_SELECT_ERROR_NEXT_STEP
                            } else {
                                CAST_MEDIA_ERROR_NEXT_STEP
                            },
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                setCastFeedback(
                    kind = CastFeedbackKind.ERROR,
                    message = CAST_MEDIA_ERROR_MESSAGE,
                    nextStep = CAST_MEDIA_ERROR_NEXT_STEP,
                )
            }
        }
    }

    fun onCastPickerUnavailable() {
        setCastFeedback(
            kind = CastFeedbackKind.ERROR,
            message = CAST_PICKER_UNAVAILABLE_MESSAGE,
            nextStep = CAST_PICKER_UNAVAILABLE_NEXT_STEP,
        )
    }

    fun toggleCastPlayPause() {
        viewModelScope.launch {
            try {
                val result = castController.togglePlayPause()
                if (result.isSuccess) {
                    if (_uiState.value.castFeedback?.kind == CastFeedbackKind.ERROR) {
                        _uiState.update { it.copy(castFeedback = null) }
                    }
                } else {
                    setCastFeedback(
                        kind = CastFeedbackKind.ERROR,
                        message = mapCastFailure(result.exceptionOrNull(), CAST_PLAYBACK_ERROR_MESSAGE),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                setCastFeedback(
                    kind = CastFeedbackKind.ERROR,
                    message = CAST_PLAYBACK_ERROR_MESSAGE,
                )
            }
        }
    }

    fun seekCastTo(positionMs: Long) {
        val safePosition = positionMs.coerceAtLeast(0L)
        viewModelScope.launch {
            try {
                val result = castController.seekTo(safePosition)
                if (result.isSuccess) {
                    if (_uiState.value.castFeedback?.kind == CastFeedbackKind.ERROR) {
                        _uiState.update { it.copy(castFeedback = null) }
                    }
                } else {
                    setCastFeedback(
                        kind = CastFeedbackKind.ERROR,
                        message = mapCastFailure(result.exceptionOrNull(), CAST_SEEK_ERROR_MESSAGE),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                setCastFeedback(
                    kind = CastFeedbackKind.ERROR,
                    message = CAST_SEEK_ERROR_MESSAGE,
                )
            }
        }
    }

    fun stopCastPlayback() {
        _uiState.update { it.copy(castFeedback = null) }
        viewModelScope.launch {
            try {
                castController.stop()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                setCastFeedback(
                    kind = CastFeedbackKind.ERROR,
                    message = CAST_PLAYBACK_ERROR_MESSAGE,
                )
            }
        }
    }

    fun clearCastFeedback() {
        _uiState.update { it.copy(castFeedback = null) }
    }

    override fun onCleared() {
        hidController.stop()
        tvDiscovery.stopDiscovery()
        castController.stopDeviceDiscovery()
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

    private fun setTvFeedback(kind: TvFeedbackKind, message: String) {
        _uiState.update {
            it.copy(tvFeedback = TvFeedback(kind = kind, message = message))
        }
    }

    private fun setCastFeedback(
        kind: CastFeedbackKind,
        message: String,
        nextStep: String? = null,
    ) {
        _uiState.update {
            it.copy(castFeedback = CastFeedback(kind = kind, message = message, nextStep = nextStep))
        }
    }

    private fun emitSnackbar(
        message: String,
        targetRoute: String? = null,
        actionLabel: String? = null,
    ) {
        val nextId = ++snackbarIdCounter
        _uiState.update {
            it.copy(
                snackbarMessage = TransientMessage(
                    id = nextId,
                    message = message,
                    targetRoute = targetRoute,
                    actionLabel = actionLabel,
                ),
            )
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

    private fun mapTvFailure(
        throwable: Throwable?,
        defaultMessage: String,
    ): String {
        return when (throwable) {
            is IllegalStateException -> TV_NOT_CONNECTED_ERROR_MESSAGE
            is IllegalArgumentException -> TV_INVALID_INPUT_ERROR_MESSAGE
            else -> defaultMessage
        }
    }

    private fun mapCastFailure(
        throwable: Throwable?,
        defaultMessage: String,
    ): String {
        return when (throwable) {
            is UnsupportedCastFormatException -> throwable.reason
            is UnsupportedOperationException -> CAST_UNSUPPORTED_ACTION_MESSAGE
            is IllegalStateException -> CAST_NOT_CONNECTED_ERROR_MESSAGE
            is IllegalArgumentException -> CAST_DEVICE_UNAVAILABLE_MESSAGE
            else -> defaultMessage
        }
    }

    private fun Char.isHexDigit(): Boolean =
        this in '0'..'9' || this in 'A'..'F' || this in 'a'..'f'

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
        const val OPEN_SETTINGS_FAILED_MESSAGE =
            "Could not open app settings on this phone. Open Settings → Apps → PocketPilot manually."
        const val DEVICE_RENAME_ERROR_MESSAGE =
            "Could not rename that device right now. Please try again."
        const val DEVICE_FORGET_ERROR_MESSAGE =
            "Could not remove that device right now. Please try again."

        const val TV_INVALID_HOST_MESSAGE =
            "Enter a valid TV IP address or hostname with no spaces."
        const val TV_CONNECT_ERROR_MESSAGE =
            "Could not connect to the TV. Check that it is powered on and on the same Wi-Fi."
        const val TV_NOT_CONNECTED_ERROR_MESSAGE =
            "The TV is not connected right now. Reconnect and try again."
        const val TV_INVALID_INPUT_ERROR_MESSAGE =
            "That input could not be sent to the TV. Try simpler text and resend."
        const val TV_SEND_KEY_ERROR_MESSAGE =
            "Could not send that button to the TV. Check the Wi-Fi connection and try again."
        const val TV_SEND_TEXT_ERROR_MESSAGE =
            "Could not send text to the TV. Check that a text box is open on the TV and try again."
        const val TV_PAIRING_START_ERROR_MESSAGE =
            "Could not start pairing with that TV. Check its IP address and Wi-Fi connection."
        const val TV_PAIRING_VERIFY_ERROR_MESSAGE =
            "Could not verify the pairing code. Check the 6-character code on your TV and try again."

        const val CAST_SELECT_ERROR_MESSAGE =
            "Could not connect to that Cast TV."
        const val CAST_SELECT_ERROR_NEXT_STEP =
            "Make sure your phone and TV are on the same home Wi-Fi, tap Scan, and try again."
        const val CAST_DEVICE_UNAVAILABLE_MESSAGE =
            "That Cast TV is no longer available on your home Wi-Fi."
        const val CAST_NOT_CONNECTED_ERROR_MESSAGE =
            "Connect to a Cast TV first, then try again."
        const val CAST_MEDIA_ERROR_MESSAGE =
            "Could not cast the selected file."
        const val CAST_MEDIA_ERROR_NEXT_STEP =
            "Pick an MP4/WebM video, MP3/M4A/WAV/FLAC audio file, or JPG/PNG/WebP/GIF photo."
        const val CAST_PICKER_UNAVAILABLE_MESSAGE =
            "Could not open the system file picker on this phone."
        const val CAST_PICKER_UNAVAILABLE_NEXT_STEP =
            "Make sure your phone's Files app is enabled, then try picking a file again."
        const val CAST_PLAYBACK_ERROR_MESSAGE =
            "Could not update playback on the TV. Check your Wi-Fi connection and try again."
        const val CAST_SEEK_ERROR_MESSAGE =
            "Could not jump to that position on the TV. Check your Wi-Fi connection and try again."
        const val CAST_UNSUPPORTED_ACTION_MESSAGE =
            "That control isn't available for the current media type."

        const val SNACKBAR_ACTION_OPEN_TABLET = "Open Tablet"
        const val SNACKBAR_ACTION_OPEN_TV = "Open TV"

        internal fun buildSkippedCharactersMessage(skippedCount: Int): String {
            val noun = if (skippedCount == 1) "character was" else "characters were"
            return "Sent supported text. $skippedCount unsupported non-ASCII $noun skipped."
        }

        internal fun parseManualTvHost(raw: String): Pair<String, Int>? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return null

            if (trimmed.startsWith("[")) {
                val closeIdx = trimmed.indexOf(']')
                if (closeIdx <= 1) return null
                val host = trimmed.substring(1, closeIdx)
                val remainder = trimmed.substring(closeIdx + 1)
                val port = when {
                    remainder.isEmpty() -> AndroidTvProtocol.PAIRING_PORT
                    remainder.startsWith(":") -> {
                        remainder.substring(1).toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
                    }
                    else -> return null
                }
                return host to port
            }

            val firstColon = trimmed.indexOf(':')
            val lastColon = trimmed.lastIndexOf(':')
            return if (firstColon != -1 && firstColon == lastColon) {
                val host = trimmed.substring(0, firstColon)
                val port = trimmed.substring(firstColon + 1).toIntOrNull()?.takeIf { it in 1..65535 }
                    ?: return null
                if (host.isBlank()) null else host to port
            } else {
                trimmed to AndroidTvProtocol.PAIRING_PORT
            }
        }

        internal fun extractHostFromAddressHint(addressHint: String): String {
            val trimmed = addressHint.trim()
            if (trimmed.startsWith("[")) {
                val closeIdx = trimmed.indexOf(']')
                if (closeIdx > 1) return trimmed.substring(1, closeIdx)
            }
            val firstColon = trimmed.indexOf(':')
            val lastColon = trimmed.lastIndexOf(':')
            return if (firstColon != -1 && firstColon == lastColon) {
                trimmed.substring(0, firstColon)
            } else {
                trimmed
            }
        }
    }
}
