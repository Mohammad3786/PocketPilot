package com.pocketpilot.core.hid

/**
 * Runtime state of the Bluetooth HID keyboard & mouse host service.
 */
sealed interface HidState {
    data object Idle : HidState
    data object Registering : HidState
    data object Ready : HidState
    data class Connecting(val deviceName: String) : HidState
    data class Connected(
        val deviceName: String,
        val deviceAddress: String,
    ) : HidState
    data class Unavailable(
        val reason: String,
        val nextStep: String,
    ) : HidState
    data class Error(
        val reason: String,
        val nextStep: String,
    ) : HidState
}

/**
 * Paired Bluetooth device summary suitable for UI selection without exposing Android framework types.
 */
data class BondedHidHost(
    val name: String,
    val address: String,
)

/**
 * USB HID modifier bitmask values (byte 0 of Keyboard report).
 */
enum class HidModifier(val bit: Int) {
    LEFT_CTRL(0x01),
    LEFT_SHIFT(0x02),
    LEFT_ALT(0x04),
    LEFT_META(0x08),
    RIGHT_CTRL(0x10),
    RIGHT_SHIFT(0x20),
    RIGHT_ALT(0x40),
    RIGHT_META(0x80),
}

/**
 * Common USB HID Usage IDs (Keyboard/Keypad page 0x07).
 */
enum class HidSpecialKey(val usageId: Byte) {
    ENTER(0x28),
    ESCAPE(0x29),
    BACKSPACE(0x2A),
    TAB(0x2B),
    SPACE(0x2C),
    HOME(0x4A),
    PAGE_UP(0x4B),
    DELETE(0x4C),
    END(0x4D),
    PAGE_DOWN(0x4E),
    ARROW_RIGHT(0x4F),
    ARROW_LEFT(0x50),
    ARROW_DOWN(0x51),
    ARROW_UP(0x52),
    KEY_A(0x04),
    KEY_C(0x06),
    KEY_V(0x19),
    KEY_X(0x1B),
    KEY_Z(0x1D),
}

/**
 * USB HID mouse button bitmask values (byte 0 of Mouse report).
 */
enum class HidMouseButton(val bit: Int) {
    LEFT(0x01),
    RIGHT(0x02),
    MIDDLE(0x04),
}

/**
 * Built-in productivity shortcuts mapped cleanly in :core-hid.
 */
enum class HidShortcut {
    SELECT_ALL,
    COPY,
    PASTE,
    CUT,
    UNDO,
    SWITCH_APP,
    ESCAPE,
}
