package com.pocketpilot.core.hid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class HidKeyMapperTest {

    private val shift = HidModifier.LEFT_SHIFT.bit
    private val ctrl = HidModifier.LEFT_CTRL.bit
    private val alt = HidModifier.LEFT_ALT.bit

    @Test
    fun allLowercaseAndUppercaseLettersMapCorrectly() {
        for (i in 0 until 26) {
            val expectedUsage = (0x04 + i).toByte()
            val lower = ('a' + i)
            val upper = ('A' + i)
            assertEquals(
                HidKeyMapper.KeyStroke(expectedUsage, 0),
                HidKeyMapper.mapChar(lower),
            )
            assertEquals(
                HidKeyMapper.KeyStroke(expectedUsage, shift),
                HidKeyMapper.mapChar(upper),
            )
        }
    }

    @Test
    fun digitsAndShiftedSymbolsMapCorrectly() {
        val unshifted = "1234567890"
        val shifted = "!@#$%^&*()"
        for (i in unshifted.indices) {
            val expectedUsage = (0x1E + i).toByte()
            assertEquals(
                HidKeyMapper.KeyStroke(expectedUsage, 0),
                HidKeyMapper.mapChar(unshifted[i]),
            )
            assertEquals(
                HidKeyMapper.KeyStroke(expectedUsage, shift),
                HidKeyMapper.mapChar(shifted[i]),
            )
        }
    }

    @Test
    fun punctuationAndShiftedPunctuationMapCorrectly() {
        val pairs = listOf(
            '-' to '_',
            '=' to '+',
            '[' to '{',
            ']' to '}',
            '\\' to '|',
            ';' to ':',
            '\'' to '"',
            '`' to '~',
            ',' to '<',
            '.' to '>',
            '/' to '?',
        )
        for ((plain, shiftedChar) in pairs) {
            val plainStroke = HidKeyMapper.mapChar(plain)
            val shiftedStroke = HidKeyMapper.mapChar(shiftedChar)
            assertNotNull("Expected mapping for '$plain'", plainStroke)
            assertNotNull("Expected mapping for '$shiftedChar'", shiftedStroke)
            assertEquals(0, plainStroke!!.modifiers)
            assertEquals(shift, shiftedStroke!!.modifiers)
            assertEquals(plainStroke.usageId, shiftedStroke.usageId)
        }
    }

    @Test
    fun allPrintableUsAsciiCharactersAreSupported() {
        for (code in 0x20..0x7E) {
            val ch = code.toChar()
            assertNotNull("Missing mapping for ASCII 0x${code.toString(16)} ('$ch')", HidKeyMapper.mapChar(ch))
        }
    }

    @Test
    fun whitespaceAndControlCharactersMapCorrectly() {
        assertEquals(HidKeyMapper.KeyStroke(HidSpecialKey.SPACE.usageId), HidKeyMapper.mapChar(' '))
        assertEquals(HidKeyMapper.KeyStroke(HidSpecialKey.ENTER.usageId), HidKeyMapper.mapChar('\n'))
        assertEquals(HidKeyMapper.KeyStroke(HidSpecialKey.ENTER.usageId), HidKeyMapper.mapChar('\r'))
        assertEquals(HidKeyMapper.KeyStroke(HidSpecialKey.TAB.usageId), HidKeyMapper.mapChar('\t'))
        assertEquals(HidKeyMapper.KeyStroke(HidSpecialKey.BACKSPACE.usageId), HidKeyMapper.mapChar('\b'))
    }

    @Test
    fun allShortcutsMapToExpectedUsageAndModifiers() {
        assertEquals(HidKeyMapper.KeyStroke(HidSpecialKey.KEY_A.usageId, ctrl), HidKeyMapper.mapShortcut(HidShortcut.SELECT_ALL))
        assertEquals(HidKeyMapper.KeyStroke(HidSpecialKey.KEY_C.usageId, ctrl), HidKeyMapper.mapShortcut(HidShortcut.COPY))
        assertEquals(HidKeyMapper.KeyStroke(HidSpecialKey.KEY_V.usageId, ctrl), HidKeyMapper.mapShortcut(HidShortcut.PASTE))
        assertEquals(HidKeyMapper.KeyStroke(HidSpecialKey.KEY_X.usageId, ctrl), HidKeyMapper.mapShortcut(HidShortcut.CUT))
        assertEquals(HidKeyMapper.KeyStroke(HidSpecialKey.KEY_Z.usageId, ctrl), HidKeyMapper.mapShortcut(HidShortcut.UNDO))
        assertEquals(HidKeyMapper.KeyStroke(HidSpecialKey.TAB.usageId, alt), HidKeyMapper.mapShortcut(HidShortcut.SWITCH_APP))
        assertEquals(HidKeyMapper.KeyStroke(HidSpecialKey.ESCAPE.usageId, 0), HidKeyMapper.mapShortcut(HidShortcut.ESCAPE))
    }

    @Test
    fun unsupportedNonAsciiCharactersReturnNullAndAreCountedAsSkipped() {
        assertNull(HidKeyMapper.mapChar('é'))
        assertNull(HidKeyMapper.mapChar('€'))
        assertNull(HidKeyMapper.mapChar('中'))

        val (strokes, skipped) = HidKeyMapper.encodeText("Hi é€中!")
        assertEquals(4, strokes.size) // 'H', 'i', ' ', '!'
        assertEquals(3, skipped)
    }
}
