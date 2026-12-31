package com.pocketpilot.core.data

import com.pocketpilot.core.data.model.ThemeMode
import com.pocketpilot.core.data.repository.parseThemeMode
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsThemeParserTest {

    @Test
    fun `null blank and empty default to DARK`() {
        assertEquals(ThemeMode.DARK, parseThemeMode(null))
        assertEquals(ThemeMode.DARK, parseThemeMode(""))
        assertEquals(ThemeMode.DARK, parseThemeMode("   "))
    }

    @Test
    fun `valid stored values parse to matching ThemeMode`() {
        assertEquals(ThemeMode.DARK, parseThemeMode("DARK"))
        assertEquals(ThemeMode.LIGHT, parseThemeMode("LIGHT"))
        assertEquals(ThemeMode.SYSTEM, parseThemeMode("SYSTEM"))
    }

    @Test
    fun `unknown or malformed values safely fall back to DARK`() {
        assertEquals(ThemeMode.DARK, parseThemeMode("OLED"))
        assertEquals(ThemeMode.DARK, parseThemeMode("light"))
        assertEquals(ThemeMode.DARK, parseThemeMode("system"))
        assertEquals(ThemeMode.DARK, parseThemeMode(" LIGHT "))
        assertEquals(ThemeMode.DARK, parseThemeMode("corrupt|value\n"))
    }
}
