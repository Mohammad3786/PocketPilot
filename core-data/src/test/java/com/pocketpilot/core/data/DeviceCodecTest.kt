package com.pocketpilot.core.data

import com.pocketpilot.core.data.model.DeviceType
import com.pocketpilot.core.data.model.SavedDevice
import com.pocketpilot.core.data.repository.DeviceCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceCodecTest {

    @Test
    fun `empty list encodes to empty string and decodes to empty list`() {
        val encoded = DeviceCodec.encode(emptyList())
        assertEquals("", encoded)
        assertEquals(emptyList<SavedDevice>(), DeviceCodec.decode(encoded))
    }

    @Test
    fun `null empty and whitespace payloads decode to empty list`() {
        assertEquals(emptyList<SavedDevice>(), DeviceCodec.decode(null))
        assertEquals(emptyList<SavedDevice>(), DeviceCodec.decode(""))
        assertEquals(emptyList<SavedDevice>(), DeviceCodec.decode("   \n  "))
    }

    @Test
    fun `round trips single and multiple devices`() {
        val devices = listOf(
            SavedDevice(
                id = "tab-01",
                name = "Galaxy Tab",
                type = DeviceType.TABLET,
                addressHint = "AA:BB",
            ),
            SavedDevice(
                id = "tv-01",
                name = "Living Room TV",
                type = DeviceType.TV,
                addressHint = "192.168.1.42",
            ),
            SavedDevice(
                id = "tv-02",
                name = "Bedroom TV",
                type = DeviceType.TV,
                addressHint = "",
            ),
        )

        val encoded = DeviceCodec.encode(devices)
        assertEquals(devices, DeviceCodec.decode(encoded))
    }

    @Test
    fun `round trips special characters delimiters newlines backslashes and unicode`() {
        val devices = listOf(
            SavedDevice(
                id = "id|with\\slashes\nand\rreturns",
                name = "Mom's \"TV\" | 4K\\HDR\nFloor 2\r\nEnd\\",
                type = DeviceType.TV,
                addressHint = "hint\\|192.168.0.10\\",
            ),
            SavedDevice(
                id = "tab-unicode",
                name = "Tab — Café 日本語 📺",
                type = DeviceType.TABLET,
                addressHint = "||\\\\||",
            ),
        )

        val encoded = DeviceCodec.encode(devices)
        assertEquals(devices, DeviceCodec.decode(encoded))
    }

    @Test
    fun `unknown version header returns empty list`() {
        val payload = "v99\ntv-01|Living Room TV|TV|192.168.1.2"
        assertEquals(emptyList<SavedDevice>(), DeviceCodec.decode(payload))
    }

    @Test
    fun `corrupt lines are skipped while valid records still decode`() {
        val payload = listOf(
            "v1",
            "too|few|fields",
            "too|many|fields|TV|extra",
            "tv-bad-type|Bad TV|PROJECTOR|192.168.1.5",
            "|No Id TV|TV|192.168.1.6",
            "tv-blank-name|   |TV|192.168.1.7",
            "tv-bad-escape|Bad\\xName|TV|192.168.1.8",
            "tv-dangling-escape|Name|TV|192.168.1.9\\",
            "tv-valid|Valid TV|TV|192.168.1.10",
            "",
            "tab-valid|Valid Tab|TABLET|CC:DD",
        ).joinToString("\n")

        val decoded = DeviceCodec.decode(payload)
        assertEquals(
            listOf(
                SavedDevice("tv-valid", "Valid TV", DeviceType.TV, "192.168.1.10"),
                SavedDevice("tab-valid", "Valid Tab", DeviceType.TABLET, "CC:DD"),
            ),
            decoded,
        )
    }

    @Test
    fun `completely corrupt payload returns empty list`() {
        assertTrue(DeviceCodec.decode("not valid data at all").isEmpty())
    }
}
