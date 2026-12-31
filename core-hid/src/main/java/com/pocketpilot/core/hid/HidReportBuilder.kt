package com.pocketpilot.core.hid

/**
 * Pure Kotlin USB HID composite report descriptor and report packet builder.
 *
 * Security invariants:
 * - Contains no logging; callers must never log returned report bytes.
 * - Report ID 1 is an 8-byte boot-compatible Keyboard report (modifiers, reserved, 6 keycodes)
 *   plus a 1-byte LED output report (5 LED bits + 3 padding bits).
 * - Report ID 2 is a 4-byte relative Mouse report (3 button bits + 5 padding bits, X, Y, Wheel).
 */
object HidReportBuilder {
    const val REPORT_ID_KEYBOARD: Int = 1
    const val REPORT_ID_MOUSE: Int = 2

    const val KEYBOARD_REPORT_SIZE: Int = 8
    const val MOUSE_REPORT_SIZE: Int = 4
    const val MAX_KEYCODES: Int = 6
    const val MIN_AXIS_DELTA: Int = -127
    const val MAX_AXIS_DELTA: Int = 127
    const val MOUSE_BUTTON_MASK: Int = 0x07

    private val descriptorBytes: ByteArray = byteArrayOf(
        // Report ID 1: Keyboard (Generic Desktop / Keyboard)
        0x05, 0x01,             // Usage Page (Generic Desktop)
        0x09, 0x06,             // Usage (Keyboard)
        0xA1.toByte(), 0x01,    // Collection (Application)
        0x85.toByte(), 0x01,    //   Report ID (1)
        // Byte 0: 8 modifier bits (0xE0..0xE7)
        0x05, 0x07,             //   Usage Page (Keyboard/Keypad)
        0x19, 0xE0.toByte(),    //   Usage Minimum (Left Control)
        0x29, 0xE7.toByte(),    //   Usage Maximum (Right GUI)
        0x15, 0x00,             //   Logical Minimum (0)
        0x25, 0x01,             //   Logical Maximum (1)
        0x75, 0x01,             //   Report Size (1)
        0x95.toByte(), 0x08,    //   Report Count (8)
        0x81.toByte(), 0x02,    //   Input (Data, Variable, Absolute)
        // Byte 1: 1 reserved constant byte
        0x95.toByte(), 0x01,    //   Report Count (1)
        0x75, 0x08,             //   Report Size (8)
        0x81.toByte(), 0x01,    //   Input (Constant)
        // Output report: 5 LED bits + 3 padding bits
        0x95.toByte(), 0x05,    //   Report Count (5)
        0x75, 0x01,             //   Report Size (1)
        0x05, 0x08,             //   Usage Page (LEDs)
        0x19, 0x01,             //   Usage Minimum (Num Lock)
        0x29, 0x05,             //   Usage Maximum (Kana)
        0x91.toByte(), 0x02,    //   Output (Data, Variable, Absolute)
        0x95.toByte(), 0x01,    //   Report Count (1)
        0x75, 0x03,             //   Report Size (3)
        0x91.toByte(), 0x01,    //   Output (Constant)
        // Bytes 2..7: 6 keycode bytes (0x00..0x65)
        0x95.toByte(), 0x06,    //   Report Count (6)
        0x75, 0x08,             //   Report Size (8)
        0x15, 0x00,             //   Logical Minimum (0)
        0x25, 0x65,             //   Logical Maximum (101)
        0x05, 0x07,             //   Usage Page (Keyboard/Keypad)
        0x19, 0x00,             //   Usage Minimum (0)
        0x29, 0x65,             //   Usage Maximum (101)
        0x81.toByte(), 0x00,    //   Input (Data, Array)
        0xC0.toByte(),          // End Collection (Application)

        // Report ID 2: Mouse (Generic Desktop / Mouse)
        0x05, 0x01,             // Usage Page (Generic Desktop)
        0x09, 0x02,             // Usage (Mouse)
        0xA1.toByte(), 0x01,    // Collection (Application)
        0x85.toByte(), 0x02,    //   Report ID (2)
        0x09, 0x01,             //   Usage (Pointer)
        0xA1.toByte(), 0x00,    //   Collection (Physical)
        // Byte 0: 3 button bits (Left/Right/Middle) + 5 padding bits
        0x05, 0x09,             //     Usage Page (Buttons)
        0x19, 0x01,             //     Usage Minimum (Button 1)
        0x29, 0x03,             //     Usage Maximum (Button 3)
        0x15, 0x00,             //     Logical Minimum (0)
        0x25, 0x01,             //     Logical Maximum (1)
        0x95.toByte(), 0x03,    //     Report Count (3)
        0x75, 0x01,             //     Report Size (1)
        0x81.toByte(), 0x02,    //     Input (Data, Variable, Absolute)
        0x95.toByte(), 0x01,    //     Report Count (1)
        0x75, 0x05,             //     Report Size (5)
        0x81.toByte(), 0x01,    //     Input (Constant)
        // Bytes 1..3: Relative X, Y, Wheel (-127..127)
        0x05, 0x01,             //     Usage Page (Generic Desktop)
        0x09, 0x30,             //     Usage (X)
        0x09, 0x31,             //     Usage (Y)
        0x09, 0x38,             //     Usage (Wheel)
        0x15, 0x81.toByte(),    //     Logical Minimum (-127)
        0x25, 0x7F,             //     Logical Maximum (127)
        0x75, 0x08,             //     Report Size (8)
        0x95.toByte(), 0x03,    //     Report Count (3)
        0x81.toByte(), 0x06,    //     Input (Data, Variable, Relative)
        0xC0.toByte(),          //   End Collection (Physical)
        0xC0.toByte(),          // End Collection (Application)
    )

    /**
     * Returns a fresh copy of the standard USB HID composite report descriptor.
     */
    val COMPOSITE_REPORT_DESCRIPTOR: ByteArray
        get() = descriptorBytes.copyOf()

    /**
     * Builds an 8-byte keyboard input report: `[modifiers, 0, k0, k1, k2, k3, k4, k5]`.
     * Extra keycodes beyond 6 are truncated.
     */
    fun keyboardReport(modifiers: Int, keycodes: ByteArray = ByteArray(0)): ByteArray {
        val report = ByteArray(KEYBOARD_REPORT_SIZE)
        report[0] = (modifiers and 0xFF).toByte()
        val count = minOf(keycodes.size, MAX_KEYCODES)
        for (i in 0 until count) {
            report[2 + i] = keycodes[i]
        }
        return report
    }

    /**
     * Builds an 8-byte all-keys-released keyboard input report.
     */
    fun emptyKeyboardReport(): ByteArray = ByteArray(KEYBOARD_REPORT_SIZE)

    /**
     * Builds a 4-byte mouse input report: `[buttonsMask & 0x07, clamp(dx), clamp(dy), clamp(wheel)]`.
     * Axes are clamped to `-127..127`.
     */
    fun mouseReport(buttonsMask: Int, dx: Int, dy: Int, wheel: Int): ByteArray {
        return byteArrayOf(
            (buttonsMask and MOUSE_BUTTON_MASK).toByte(),
            dx.coerceIn(MIN_AXIS_DELTA, MAX_AXIS_DELTA).toByte(),
            dy.coerceIn(MIN_AXIS_DELTA, MAX_AXIS_DELTA).toByte(),
            wheel.coerceIn(MIN_AXIS_DELTA, MAX_AXIS_DELTA).toByte(),
        )
    }

    /**
     * Builds a 4-byte idle mouse input report with no buttons pressed and zero movement.
     */
    fun emptyMouseReport(): ByteArray = ByteArray(MOUSE_REPORT_SIZE)

    /**
     * Splits an arbitrary integer axis delta into chunks in `-127..127` whose sum equals [value].
     * Returns an empty list when [value] is `0`.
     */
    fun splitDelta(value: Int): List<Int> {
        if (value == 0) return emptyList()
        val chunks = ArrayList<Int>()
        var remaining = value
        while (remaining != 0) {
            val chunk = remaining.coerceIn(MIN_AXIS_DELTA, MAX_AXIS_DELTA)
            chunks.add(chunk)
            remaining -= chunk
        }
        return chunks
    }
}
