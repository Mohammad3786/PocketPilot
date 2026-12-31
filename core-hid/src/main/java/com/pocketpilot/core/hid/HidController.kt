package com.pocketpilot.core.hid

import kotlinx.coroutines.flow.StateFlow

/**
 * Contract for acting as a Bluetooth HID composite keyboard and mouse (PRD F1, F2, F7).
 *
 * Security invariants:
 * - Implementations must NEVER log typed text or raw keycode payloads.
 * - Implementations must check runtime permissions safely before calling Bluetooth APIs.
 * - Implementations must never report fake success when disconnected or unsupported.
 */
interface HidController {
    val state: StateFlow<HidState>
    val bondedDevices: StateFlow<List<BondedHidHost>>

    fun start()
    fun stop()
    fun refreshBondedDevices()

    suspend fun connect(address: String): Result<Unit>
    suspend fun disconnect()

    /** Sends printable US-ASCII text sequentially as key press/release reports. Never logs [text]. */
    suspend fun sendText(text: String): Result<Unit>

    suspend fun sendKey(usageId: Byte, modifiers: Int = 0): Result<Unit>
    suspend fun sendSpecialKey(key: HidSpecialKey, modifiers: Int = 0): Result<Unit>
    suspend fun sendShortcut(shortcut: HidShortcut): Result<Unit>

    suspend fun sendMouseMove(dx: Int, dy: Int): Result<Unit>
    suspend fun sendMouseClick(button: HidMouseButton): Result<Unit>
    suspend fun sendMouseScroll(verticalDelta: Int): Result<Unit>
    suspend fun sendMouseButtonState(
        buttonsMask: Int,
        dx: Int = 0,
        dy: Int = 0,
        wheel: Int = 0,
    ): Result<Unit>
}
