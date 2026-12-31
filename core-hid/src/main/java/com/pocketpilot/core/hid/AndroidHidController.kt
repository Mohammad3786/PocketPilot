package com.pocketpilot.core.hid

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Android [BluetoothHidDevice] implementation of [HidController].
 *
 * Security invariants:
 * - NEVER logs typed text, keycodes, shortcuts, or raw HID report bytes.
 * - Checks API 31+ `BLUETOOTH_CONNECT` runtime permission and catches [SecurityException] safely.
 * - Serializes all report transmissions through [reportMutex] so press/release never interleave.
 * - Never reports fake success when disconnected, unregistered, or unsupported.
 */
@Singleton
class AndroidHidController @Inject constructor(
    @ApplicationContext private val context: Context,
) : HidController {

    private val _state = MutableStateFlow<HidState>(HidState.Idle)
    override val state: StateFlow<HidState> = _state.asStateFlow()

    private val _bondedDevices = MutableStateFlow<List<BondedHidHost>>(emptyList())
    override val bondedDevices: StateFlow<List<BondedHidHost>> = _bondedDevices.asStateFlow()

    private val lifecycleLock = Any()
    private val reportMutex = Mutex()
    private val callbackExecutor: Executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "pocketpilot-hid-callback").apply { isDaemon = true }
    }

    @Volatile
    private var hidDevice: BluetoothHidDevice? = null

    @Volatile
    private var activeDevice: BluetoothDevice? = null

    @Volatile
    private var isStarted: Boolean = false

    @Volatile
    private var isRegistered: Boolean = false

    @Volatile
    private var currentMouseButtons: Int = 0

    private val hidCallback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            synchronized(lifecycleLock) {
                if (!isStarted) {
                    isRegistered = false
                    return
                }
                isRegistered = registered
                if (!registered) {
                    activeDevice = null
                    currentMouseButtons = 0
                    _state.value = HidState.Error(
                        reason = "Bluetooth keyboard & mouse registration stopped.",
                        nextStep = "Confirm Bluetooth is on and start the remote again.",
                    )
                    return
                }

                refreshBondedDevices()
                val proxy = hidDevice
                if (pluggedDevice != null && proxy != null) {
                    when (getConnectionStateSafely(proxy, pluggedDevice)) {
                        BluetoothProfile.STATE_CONNECTED -> {
                            activeDevice = pluggedDevice
                            _state.value = HidState.Connected(
                                deviceName = safeDeviceName(pluggedDevice),
                                deviceAddress = pluggedDevice.address,
                            )
                            return
                        }

                        BluetoothProfile.STATE_CONNECTING -> {
                            activeDevice = pluggedDevice
                            _state.value = HidState.Connecting(safeDeviceName(pluggedDevice))
                            return
                        }
                    }
                }

                if (_state.value !is HidState.Connected && _state.value !is HidState.Connecting) {
                    _state.value = HidState.Ready
                }
            }
        }

        override fun onConnectionStateChanged(device: BluetoothDevice?, state: Int) {
            synchronized(lifecycleLock) {
                if (!isStarted || device == null) return
                when (state) {
                    BluetoothProfile.STATE_CONNECTING -> {
                        activeDevice = device
                        _state.value = HidState.Connecting(safeDeviceName(device))
                    }

                    BluetoothProfile.STATE_CONNECTED -> {
                        activeDevice = device
                        currentMouseButtons = 0
                        _state.value = HidState.Connected(
                            deviceName = safeDeviceName(device),
                            deviceAddress = device.address,
                        )
                        refreshBondedDevices()
                    }

                    BluetoothProfile.STATE_DISCONNECTED -> {
                        if (activeDevice == null || activeDevice?.address == device.address) {
                            activeDevice = null
                            currentMouseButtons = 0
                            _state.value = if (isRegistered) HidState.Ready else HidState.Idle
                        }
                    }
                }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onGetReport(device: BluetoothDevice?, type: Byte, id: Byte, bufferSize: Int) {
            val proxy = hidDevice ?: return
            if (device == null || !hasBluetoothConnectPermission()) return
            try {
                when (type) {
                    BluetoothHidDevice.REPORT_TYPE_INPUT -> when (id.toInt()) {
                        HidReportBuilder.REPORT_ID_KEYBOARD -> {
                            proxy.replyReport(device, type, id, HidReportBuilder.emptyKeyboardReport())
                        }

                        HidReportBuilder.REPORT_ID_MOUSE -> {
                            proxy.replyReport(device, type, id, HidReportBuilder.emptyMouseReport())
                        }

                        else -> proxy.reportError(device, BluetoothHidDevice.ERROR_RSP_INVALID_RPT_ID)
                    }

                    BluetoothHidDevice.REPORT_TYPE_OUTPUT -> when (id.toInt()) {
                        HidReportBuilder.REPORT_ID_KEYBOARD -> {
                            proxy.replyReport(device, type, id, byteArrayOf(0))
                        }

                        else -> proxy.reportError(device, BluetoothHidDevice.ERROR_RSP_INVALID_RPT_ID)
                    }

                    else -> proxy.reportError(device, BluetoothHidDevice.ERROR_RSP_UNSUPPORTED_REQ)
                }
            } catch (_: SecurityException) {
                // Permission revoked mid-session; ignore without crashing callback thread.
            }
        }

        @SuppressLint("MissingPermission")
        override fun onSetReport(device: BluetoothDevice?, type: Byte, id: Byte, data: ByteArray?) {
            val proxy = hidDevice ?: return
            if (device == null || !hasBluetoothConnectPermission()) return
            try {
                val isKeyboardLedOutput =
                    type == BluetoothHidDevice.REPORT_TYPE_OUTPUT &&
                        id.toInt() == HidReportBuilder.REPORT_ID_KEYBOARD
                val response = if (isKeyboardLedOutput) {
                    BluetoothHidDevice.ERROR_RSP_SUCCESS
                } else {
                    BluetoothHidDevice.ERROR_RSP_UNSUPPORTED_REQ
                }
                proxy.reportError(device, response)
            } catch (_: SecurityException) {
                // Permission revoked mid-session; ignore without crashing callback thread.
            }
        }

        override fun onVirtualCableUnplug(device: BluetoothDevice?) {
            synchronized(lifecycleLock) {
                if (device != null && activeDevice?.address == device.address) {
                    activeDevice = null
                    currentMouseButtons = 0
                    if (isStarted) {
                        _state.value = if (isRegistered) HidState.Ready else HidState.Idle
                    }
                }
                refreshBondedDevices()
            }
        }
    }

    private val profileServiceListener = object : BluetoothProfile.ServiceListener {
        @SuppressLint("MissingPermission")
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile?) {
            if (profile != BluetoothProfile.HID_DEVICE) return
            synchronized(lifecycleLock) {
                if (!isStarted) {
                    if (proxy != null) {
                        closeProfileProxySafely(proxy)
                    }
                    return
                }
                if (!hasBluetoothConnectPermission()) {
                    isStarted = false
                    if (proxy != null) {
                        closeProfileProxySafely(proxy)
                    }
                    _state.value = HidState.Unavailable(
                        reason = "Nearby devices (Bluetooth) permission is required.",
                        nextStep = "Allow Nearby devices permission, then start the remote again.",
                    )
                    return
                }

                val device = proxy as? BluetoothHidDevice
                if (device == null) {
                    isStarted = false
                    _state.value = HidState.Unavailable(
                        reason = "This phone does not support acting as a Bluetooth keyboard or mouse.",
                        nextStep = "Your device firmware did not provide a Bluetooth HID Device proxy.",
                    )
                    return
                }

                hidDevice = device
                val sdpSettings = BluetoothHidDeviceAppSdpSettings(
                    SDP_NAME,
                    SDP_DESCRIPTION,
                    SDP_PROVIDER,
                    BluetoothHidDevice.SUBCLASS1_COMBO,
                    HidReportBuilder.COMPOSITE_REPORT_DESCRIPTOR,
                )

                val accepted = try {
                    device.registerApp(sdpSettings, null, null, callbackExecutor, hidCallback)
                } catch (_: SecurityException) {
                    isStarted = false
                    hidDevice = null
                    closeProfileProxySafely(device)
                    _state.value = HidState.Unavailable(
                        reason = "Android blocked Bluetooth HID registration due to missing permission.",
                        nextStep = "Enable Nearby devices permission in app settings, then try again.",
                    )
                    return
                }

                if (!accepted) {
                    isStarted = false
                    isRegistered = false
                    hidDevice = null
                    closeProfileProxySafely(device)
                    _state.value = HidState.Unavailable(
                        reason = "This phone could not register as a Bluetooth keyboard or mouse.",
                        nextStep = "Close other Bluetooth remote apps and verify your phone supports HID Device mode.",
                    )
                }
            }
        }

        override fun onServiceDisconnected(profile: Int) {
            if (profile != BluetoothProfile.HID_DEVICE) return
            synchronized(lifecycleLock) {
                hidDevice = null
                activeDevice = null
                isRegistered = false
                currentMouseButtons = 0
                if (isStarted) {
                    _state.value = HidState.Error(
                        reason = "Bluetooth HID service disconnected unexpectedly.",
                        nextStep = "Check that Bluetooth is turned on, then start the remote again.",
                    )
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    override fun start() {
        synchronized(lifecycleLock) {
            if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH)) {
                _state.value = HidState.Unavailable(
                    reason = "This phone does not have Bluetooth hardware support.",
                    nextStep = "Bluetooth keyboard and mouse control requires a phone with Bluetooth.",
                )
                return
            }

            if (!hasBluetoothConnectPermission()) {
                _state.value = HidState.Unavailable(
                    reason = "Nearby devices (Bluetooth) permission is required.",
                    nextStep = "Allow Nearby devices permission when prompted, then try again.",
                )
                return
            }

            if (isStarted && hidDevice != null && isRegistered) {
                refreshBondedDevices()
                return
            }

            val adapter = getBluetoothAdapter()
            if (adapter == null) {
                _state.value = HidState.Unavailable(
                    reason = "No Bluetooth adapter is available on this phone.",
                    nextStep = "Bluetooth keyboard and mouse control cannot be used on this device.",
                )
                return
            }

            val enabled = try {
                adapter.isEnabled
            } catch (_: SecurityException) {
                _state.value = HidState.Unavailable(
                    reason = "Android blocked access to Bluetooth state due to missing permission.",
                    nextStep = "Enable Nearby devices permission in app settings, then try again.",
                )
                return
            }

            if (!enabled) {
                _state.value = HidState.Unavailable(
                    reason = "Bluetooth is turned off.",
                    nextStep = "Turn on Bluetooth in system settings, then try again.",
                )
                return
            }

            isStarted = true
            isRegistered = false
            _state.value = HidState.Registering
            refreshBondedDevices()

            val proxyRequested = try {
                adapter.getProfileProxy(context, profileServiceListener, BluetoothProfile.HID_DEVICE)
            } catch (_: SecurityException) {
                isStarted = false
                _state.value = HidState.Unavailable(
                    reason = "Android blocked access to the Bluetooth HID profile due to missing permission.",
                    nextStep = "Enable Nearby devices permission in app settings, then try again.",
                )
                return
            }

            if (!proxyRequested) {
                isStarted = false
                _state.value = HidState.Unavailable(
                    reason = "This phone does not support acting as a Bluetooth keyboard or mouse.",
                    nextStep = "Your device firmware does not expose the Bluetooth HID Device profile.",
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    override fun stop() {
        val deviceToClose: BluetoothHidDevice?
        synchronized(lifecycleLock) {
            isStarted = false
            isRegistered = false
            activeDevice = null
            currentMouseButtons = 0
            deviceToClose = hidDevice
            hidDevice = null
            _state.value = HidState.Idle
        }

        if (deviceToClose != null) {
            try {
                if (hasBluetoothConnectPermission()) {
                    deviceToClose.unregisterApp()
                }
            } catch (_: SecurityException) {
                // Best-effort cleanup when permission was revoked.
            }
            closeProfileProxySafely(deviceToClose)
        }
    }

    @SuppressLint("MissingPermission")
    override fun refreshBondedDevices() {
        if (!hasBluetoothConnectPermission()) {
            _bondedDevices.value = emptyList()
            return
        }
        val adapter = getBluetoothAdapter()
        if (adapter == null) {
            _bondedDevices.value = emptyList()
            return
        }
        val devices = try {
            adapter.bondedDevices.orEmpty()
                .map { device ->
                    BondedHidHost(
                        name = safeDeviceName(device),
                        address = device.address,
                    )
                }
                .sortedBy { it.name.lowercase(Locale.ROOT) }
        } catch (_: SecurityException) {
            emptyList()
        }
        _bondedDevices.value = devices
    }

    @SuppressLint("MissingPermission")
    override suspend fun connect(address: String): Result<Unit> {
        if (!hasBluetoothConnectPermission()) {
            return Result.failure(
                SecurityException("Nearby devices (Bluetooth) permission is required to connect."),
            )
        }
        val proxy = hidDevice
        if (proxy == null || !isRegistered) {
            return Result.failure(
                IllegalStateException("Bluetooth keyboard & mouse service is not ready yet."),
            )
        }
        val adapter = getBluetoothAdapter()
            ?: return Result.failure(IllegalStateException("No Bluetooth adapter is available."))

        return try {
            val target = adapter.bondedDevices.orEmpty()
                .firstOrNull { it.address.equals(address, ignoreCase = true) }
                ?: return Result.failure(
                    IllegalStateException("Device is not paired. Pair your tablet in Bluetooth settings first."),
                )

            val initiated = proxy.connect(target)
            if (initiated) {
                synchronized(lifecycleLock) {
                    activeDevice = target
                    _state.value = HidState.Connecting(safeDeviceName(target))
                }
                Result.success(Unit)
            } else {
                Result.failure(
                    IllegalStateException("Could not start Bluetooth HID connection. Check that the tablet is nearby and unlocked."),
                )
            }
        } catch (se: SecurityException) {
            Result.failure(se)
        } catch (iae: IllegalArgumentException) {
            Result.failure(iae)
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun disconnect() {
        val proxy = hidDevice ?: return
        val device = activeDevice ?: return
        if (!hasBluetoothConnectPermission()) return
        try {
            proxy.disconnect(device)
        } catch (_: SecurityException) {
            // Permission revoked; state will reset on next check or stop().
        }
    }

    override suspend fun sendText(text: String): Result<Unit> {
        if (text.isEmpty()) return Result.success(Unit)
        val (strokes, skipped) = HidKeyMapper.encodeText(text)
        if (strokes.isEmpty()) {
            return Result.failure(
                IllegalArgumentException(
                    "Text contains no supported US-ASCII characters ($skipped unsupported skipped).",
                ),
            )
        }

        return reportMutex.withLock {
            for (stroke in strokes) {
                val strokeResult = sendKeyStrokeLocked(stroke.usageId, stroke.modifiers)
                if (strokeResult.isFailure) return@withLock strokeResult
                delay(INTER_KEY_DELAY_MS)
            }
            Result.success(Unit)
        }
    }

    override suspend fun sendKey(usageId: Byte, modifiers: Int): Result<Unit> {
        return reportMutex.withLock {
            sendKeyStrokeLocked(usageId, modifiers)
        }
    }

    override suspend fun sendSpecialKey(key: HidSpecialKey, modifiers: Int): Result<Unit> {
        return sendKey(key.usageId, modifiers)
    }

    override suspend fun sendShortcut(shortcut: HidShortcut): Result<Unit> {
        val stroke = HidKeyMapper.mapShortcut(shortcut)
        return sendKey(stroke.usageId, stroke.modifiers)
    }

    override suspend fun sendMouseMove(dx: Int, dy: Int): Result<Unit> {
        val dxChunks = HidReportBuilder.splitDelta(dx)
        val dyChunks = HidReportBuilder.splitDelta(dy)
        val steps = maxOf(dxChunks.size, dyChunks.size)
        if (steps == 0) return Result.success(Unit)

        return reportMutex.withLock {
            val buttons = currentMouseButtons
            for (i in 0 until steps) {
                val chunkDx = dxChunks.getOrElse(i) { 0 }
                val chunkDy = dyChunks.getOrElse(i) { 0 }
                val result = sendReportLocked(
                    HidReportBuilder.REPORT_ID_MOUSE,
                    HidReportBuilder.mouseReport(buttons, chunkDx, chunkDy, 0),
                )
                if (result.isFailure) return@withLock result
            }
            Result.success(Unit)
        }
    }

    override suspend fun sendMouseClick(button: HidMouseButton): Result<Unit> {
        return reportMutex.withLock {
            val pressResult = sendReportLocked(
                HidReportBuilder.REPORT_ID_MOUSE,
                HidReportBuilder.mouseReport(button.bit, 0, 0, 0),
            )
            if (pressResult.isFailure) return@withLock pressResult

            try {
                delay(PRESS_RELEASE_DELAY_MS)
                val releaseResult = sendReportLocked(
                    HidReportBuilder.REPORT_ID_MOUSE,
                    HidReportBuilder.emptyMouseReport(),
                )
                if (releaseResult.isSuccess) {
                    currentMouseButtons = 0
                }
                releaseResult
            } catch (ce: CancellationException) {
                withContext(NonCancellable) {
                    sendReportLocked(
                        HidReportBuilder.REPORT_ID_MOUSE,
                        HidReportBuilder.emptyMouseReport(),
                    )
                    currentMouseButtons = 0
                }
                throw ce
            }
        }
    }

    override suspend fun sendMouseScroll(verticalDelta: Int): Result<Unit> {
        val wheelChunks = HidReportBuilder.splitDelta(verticalDelta)
        if (wheelChunks.isEmpty()) return Result.success(Unit)

        return reportMutex.withLock {
            val buttons = currentMouseButtons
            for (chunk in wheelChunks) {
                val result = sendReportLocked(
                    HidReportBuilder.REPORT_ID_MOUSE,
                    HidReportBuilder.mouseReport(buttons, 0, 0, chunk),
                )
                if (result.isFailure) return@withLock result
            }
            Result.success(Unit)
        }
    }

    override suspend fun sendMouseButtonState(
        buttonsMask: Int,
        dx: Int,
        dy: Int,
        wheel: Int,
    ): Result<Unit> {
        val masked = buttonsMask and HidReportBuilder.MOUSE_BUTTON_MASK
        val dxChunks = HidReportBuilder.splitDelta(dx)
        val dyChunks = HidReportBuilder.splitDelta(dy)
        val wheelChunks = HidReportBuilder.splitDelta(wheel)
        val steps = maxOf(dxChunks.size, dyChunks.size, wheelChunks.size)

        return reportMutex.withLock {
            if (steps == 0) {
                val result = sendReportLocked(
                    HidReportBuilder.REPORT_ID_MOUSE,
                    HidReportBuilder.mouseReport(masked, 0, 0, 0),
                )
                if (result.isSuccess) {
                    currentMouseButtons = masked
                }
                return@withLock result
            }

            for (i in 0 until steps) {
                val result = sendReportLocked(
                    HidReportBuilder.REPORT_ID_MOUSE,
                    HidReportBuilder.mouseReport(
                        masked,
                        dxChunks.getOrElse(i) { 0 },
                        dyChunks.getOrElse(i) { 0 },
                        wheelChunks.getOrElse(i) { 0 },
                    ),
                )
                if (result.isFailure) return@withLock result
            }
            currentMouseButtons = masked
            Result.success(Unit)
        }
    }

    private suspend fun sendKeyStrokeLocked(usageId: Byte, modifiers: Int): Result<Unit> {
        val pressResult = sendReportLocked(
            HidReportBuilder.REPORT_ID_KEYBOARD,
            HidReportBuilder.keyboardReport(modifiers, byteArrayOf(usageId)),
        )
        if (pressResult.isFailure) return pressResult

        return try {
            delay(PRESS_RELEASE_DELAY_MS)
            sendReportLocked(
                HidReportBuilder.REPORT_ID_KEYBOARD,
                HidReportBuilder.emptyKeyboardReport(),
            )
        } catch (ce: CancellationException) {
            withContext(NonCancellable) {
                sendReportLocked(
                    HidReportBuilder.REPORT_ID_KEYBOARD,
                    HidReportBuilder.emptyKeyboardReport(),
                )
            }
            throw ce
        }
    }

    @SuppressLint("MissingPermission")
    private fun sendReportLocked(reportId: Int, data: ByteArray): Result<Unit> {
        if (!hasBluetoothConnectPermission()) {
            return Result.failure(
                SecurityException("Nearby devices (Bluetooth) permission is required."),
            )
        }
        val proxy = hidDevice
        val device = activeDevice
        if (proxy == null || device == null || _state.value !is HidState.Connected) {
            return Result.failure(
                IllegalStateException("Not connected to a Bluetooth host device."),
            )
        }
        return try {
            val sent = proxy.sendReport(device, reportId, data)
            if (sent) {
                Result.success(Unit)
            } else {
                Result.failure(
                    IllegalStateException("Bluetooth could not deliver the input report."),
                )
            }
        } catch (se: SecurityException) {
            Result.failure(se)
        }
    }

    private fun getBluetoothAdapter(): BluetoothAdapter? {
        return context.getSystemService(BluetoothManager::class.java)?.adapter
    }

    private fun hasBluetoothConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    @SuppressLint("MissingPermission")
    private fun safeDeviceName(device: BluetoothDevice): String {
        return try {
            device.name?.takeIf { it.isNotBlank() } ?: device.address
        } catch (_: SecurityException) {
            device.address
        }
    }

    @SuppressLint("MissingPermission")
    private fun getConnectionStateSafely(
        proxy: BluetoothHidDevice,
        device: BluetoothDevice,
    ): Int {
        return try {
            proxy.getConnectionState(device)
        } catch (_: SecurityException) {
            BluetoothProfile.STATE_DISCONNECTED
        }
    }

    private fun closeProfileProxySafely(proxy: BluetoothProfile) {
        try {
            getBluetoothAdapter()?.closeProfileProxy(BluetoothProfile.HID_DEVICE, proxy)
        } catch (_: SecurityException) {
            // Best-effort cleanup when permission was revoked.
        }
    }

    private companion object {
        const val SDP_NAME = "PocketPilot"
        const val SDP_DESCRIPTION = "PocketPilot Keyboard & Touchpad"
        const val SDP_PROVIDER = "PocketPilot"
        const val PRESS_RELEASE_DELAY_MS = 6L
        const val INTER_KEY_DELAY_MS = 6L
    }
}
