package com.pocketpilot.core.hid

/**
 * Pure Kotlin US-ASCII to USB HID Keyboard/Keypad usage ID mapper (page 0x07).
 *
 * Security invariant: Contains no logging; callers must never log mapped text or keystrokes.
 */
object HidKeyMapper {
    data class KeyStroke(
        val usageId: Byte,
        val modifiers: Int = 0,
    )

    private val SHIFT = HidModifier.LEFT_SHIFT.bit
    private val CTRL = HidModifier.LEFT_CTRL.bit
    private val ALT = HidModifier.LEFT_ALT.bit

    /**
     * Maps a single US-ASCII character to a USB HID [KeyStroke], or `null` if unsupported.
     */
    fun mapChar(ch: Char): KeyStroke? {
        return when (ch) {
            in 'a'..'z' -> KeyStroke((0x04 + (ch - 'a')).toByte())
            in 'A'..'Z' -> KeyStroke((0x04 + (ch - 'A')).toByte(), SHIFT)
            in '1'..'9' -> KeyStroke((0x1E + (ch - '1')).toByte())
            '0' -> KeyStroke(0x27)
            '!' -> KeyStroke(0x1E, SHIFT)
            '@' -> KeyStroke(0x1F, SHIFT)
            '#' -> KeyStroke(0x20, SHIFT)
            '$' -> KeyStroke(0x21, SHIFT)
            '%' -> KeyStroke(0x22, SHIFT)
            '^' -> KeyStroke(0x23, SHIFT)
            '&' -> KeyStroke(0x24, SHIFT)
            '*' -> KeyStroke(0x25, SHIFT)
            '(' -> KeyStroke(0x26, SHIFT)
            ')' -> KeyStroke(0x27, SHIFT)
            '\n', '\r' -> KeyStroke(HidSpecialKey.ENTER.usageId)
            '\b' -> KeyStroke(HidSpecialKey.BACKSPACE.usageId)
            '\t' -> KeyStroke(HidSpecialKey.TAB.usageId)
            ' ' -> KeyStroke(HidSpecialKey.SPACE.usageId)
            '-' -> KeyStroke(0x2D)
            '_' -> KeyStroke(0x2D, SHIFT)
            '=' -> KeyStroke(0x2E)
            '+' -> KeyStroke(0x2E, SHIFT)
            '[' -> KeyStroke(0x2F)
            '{' -> KeyStroke(0x2F, SHIFT)
            ']' -> KeyStroke(0x30)
            '}' -> KeyStroke(0x30, SHIFT)
            '\\' -> KeyStroke(0x31)
            '|' -> KeyStroke(0x31, SHIFT)
            ';' -> KeyStroke(0x33)
            ':' -> KeyStroke(0x33, SHIFT)
            '\'' -> KeyStroke(0x34)
            '"' -> KeyStroke(0x34, SHIFT)
            '`' -> KeyStroke(0x35)
            '~' -> KeyStroke(0x35, SHIFT)
            ',' -> KeyStroke(0x36)
            '<' -> KeyStroke(0x36, SHIFT)
            '.' -> KeyStroke(0x37)
            '>' -> KeyStroke(0x37, SHIFT)
            '/' -> KeyStroke(0x38)
            '?' -> KeyStroke(0x38, SHIFT)
            else -> null
        }
    }

    /**
     * Maps a built-in [HidShortcut] to its corresponding USB HID [KeyStroke].
     */
    fun mapShortcut(shortcut: HidShortcut): KeyStroke {
        return when (shortcut) {
            HidShortcut.SELECT_ALL -> KeyStroke(HidSpecialKey.KEY_A.usageId, CTRL)
            HidShortcut.COPY -> KeyStroke(HidSpecialKey.KEY_C.usageId, CTRL)
            HidShortcut.PASTE -> KeyStroke(HidSpecialKey.KEY_V.usageId, CTRL)
            HidShortcut.CUT -> KeyStroke(HidSpecialKey.KEY_X.usageId, CTRL)
            HidShortcut.UNDO -> KeyStroke(HidSpecialKey.KEY_Z.usageId, CTRL)
            HidShortcut.SWITCH_APP -> KeyStroke(HidSpecialKey.TAB.usageId, ALT)
            HidShortcut.ESCAPE -> KeyStroke(HidSpecialKey.ESCAPE.usageId)
        }
    }

    /**
     * Encodes [text] into mapped [KeyStroke]s and the count of skipped unsupported characters.
     */
    fun encodeText(text: String): Pair<List<KeyStroke>, Int> {
        val strokes = ArrayList<KeyStroke>(text.length)
        var skipped = 0
        for (ch in text) {
            val stroke = mapChar(ch)
            if (stroke != null) {
                strokes.add(stroke)
            } else {
                skipped++
            }
        }
        return strokes to skipped
    }
}
