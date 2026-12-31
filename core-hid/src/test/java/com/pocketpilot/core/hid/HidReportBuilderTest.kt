package com.pocketpilot.core.hid

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HidReportBuilderTest {

    @Test
    fun compositeDescriptorHasValidItemsBalancedCollectionsAndExpectedBitCounts() {
        val descriptor = HidReportBuilder.COMPOSITE_REPORT_DESCRIPTOR
        assertTrue("Descriptor must not be empty", descriptor.isNotEmpty())

        var index = 0
        var collectionDepth = 0
        var maxDepth = 0
        var reportSizeBits = 0
        var reportCount = 0
        var currentReportId = -1
        var currentUsagePage = -1
        var lastUsage = -1
        val applicationUsages = mutableListOf<Pair<Int, Int>>()
        val physicalUsages = mutableListOf<Pair<Int, Int>>()
        val inputBitsByReportId = mutableMapOf<Int, Int>()
        val outputBitsByReportId = mutableMapOf<Int, Int>()

        while (index < descriptor.size) {
            val prefix = descriptor[index].toInt() and 0xFF
            // Long items (0xFE) are not used in this descriptor.
            assertTrue("Unexpected long item at index $index", prefix != 0xFE)

            val sizeCode = prefix and 0x03
            val dataLength = if (sizeCode == 3) 4 else sizeCode
            val type = (prefix shr 2) and 0x03
            val tag = (prefix shr 4) and 0x0F

            assertTrue(
                "Truncated item at index $index: needs $dataLength bytes, only ${descriptor.size - index - 1} left",
                index + 1 + dataLength <= descriptor.size,
            )

            var data = 0
            for (b in 0 until dataLength) {
                data = data or ((descriptor[index + 1 + b].toInt() and 0xFF) shl (8 * b))
            }

            when (type) {
                1 -> when (tag) { // Global
                    0x00 -> currentUsagePage = data
                    0x07 -> reportSizeBits = data
                    0x08 -> currentReportId = data
                    0x09 -> reportCount = data
                }

                2 -> when (tag) { // Local
                    0x00 -> lastUsage = data
                }

                0 -> when (tag) { // Main
                    0x0A -> { // Collection
                        collectionDepth++
                        if (collectionDepth > maxDepth) maxDepth = collectionDepth
                        if (data == 0x01) {
                            applicationUsages.add(currentUsagePage to lastUsage)
                        } else if (data == 0x00) {
                            physicalUsages.add(currentUsagePage to lastUsage)
                        }
                    }

                    0x0C -> { // End Collection
                        assertEquals("End Collection must have 0 data bytes", 0, dataLength)
                        collectionDepth--
                        assertTrue("Collection depth went negative at index $index", collectionDepth >= 0)
                    }

                    0x08 -> { // Input
                        val bits = reportSizeBits * reportCount
                        inputBitsByReportId[currentReportId] = (inputBitsByReportId[currentReportId] ?: 0) + bits
                    }

                    0x09 -> { // Output
                        val bits = reportSizeBits * reportCount
                        outputBitsByReportId[currentReportId] = (outputBitsByReportId[currentReportId] ?: 0) + bits
                    }
                }
            }

            index += 1 + dataLength
        }

        assertEquals("Descriptor parser must finish exactly at end", descriptor.size, index)
        assertEquals("All collections must be closed", 0, collectionDepth)
        assertEquals(2, maxDepth)

        // Two Application Collections: Keyboard (0x01, 0x06) and Mouse (0x01, 0x02)
        assertEquals(listOf(0x01 to 0x06, 0x01 to 0x02), applicationUsages)
        // One Physical Collection: Pointer (0x01, 0x01)
        assertEquals(listOf(0x01 to 0x01), physicalUsages)

        // Keyboard input = 8 bytes (64 bits), Keyboard LED output = 1 byte (8 bits)
        assertEquals(64, inputBitsByReportId[HidReportBuilder.REPORT_ID_KEYBOARD])
        assertEquals(8, outputBitsByReportId[HidReportBuilder.REPORT_ID_KEYBOARD])
        // Mouse input = 4 bytes (32 bits)
        assertEquals(32, inputBitsByReportId[HidReportBuilder.REPORT_ID_MOUSE])
    }

    @Test
    fun compositeDescriptorReturnsDefensiveCopy() {
        val first = HidReportBuilder.COMPOSITE_REPORT_DESCRIPTOR
        val originalByte0 = first[0]
        first[0] = 0x7F
        val second = HidReportBuilder.COMPOSITE_REPORT_DESCRIPTOR
        assertEquals(originalByte0, second[0])
    }

    @Test
    fun keyboardReportHasEightByteBootLayout() {
        val mods = HidModifier.LEFT_CTRL.bit or HidModifier.LEFT_SHIFT.bit
        val report = HidReportBuilder.keyboardReport(mods, byteArrayOf(0x04, 0x05))
        assertEquals(8, report.size)
        assertArrayEquals(
            byteArrayOf(mods.toByte(), 0, 0x04, 0x05, 0, 0, 0, 0),
            report,
        )
    }

    @Test
    fun keyboardReportTruncatesMoreThanSixKeycodes() {
        val report = HidReportBuilder.keyboardReport(
            modifiers = 0,
            keycodes = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8),
        )
        assertArrayEquals(byteArrayOf(0, 0, 1, 2, 3, 4, 5, 6), report)
    }

    @Test
    fun keyboardReportWithNoKeycodesOnlySetsModifiers() {
        val report = HidReportBuilder.keyboardReport(HidModifier.LEFT_ALT.bit)
        assertArrayEquals(byteArrayOf(0x04, 0, 0, 0, 0, 0, 0, 0), report)
    }

    @Test
    fun emptyKeyboardReportIsEightZeroBytes() {
        assertArrayEquals(ByteArray(8), HidReportBuilder.emptyKeyboardReport())
    }

    @Test
    fun mouseReportMasksButtonsAndClampsAxes() {
        val report = HidReportBuilder.mouseReport(
            buttonsMask = 0xFF,
            dx = 500,
            dy = -500,
            wheel = 200,
        )
        assertEquals(4, report.size)
        assertArrayEquals(byteArrayOf(0x07, 127, (-127).toByte(), 127), report)
    }

    @Test
    fun mouseReportPreservesValidSignedValuesAndButtonBits() {
        val report = HidReportBuilder.mouseReport(
            buttonsMask = HidMouseButton.RIGHT.bit,
            dx = -12,
            dy = 34,
            wheel = -3,
        )
        assertArrayEquals(byteArrayOf(0x02, (-12).toByte(), 34, (-3).toByte()), report)
    }

    @Test
    fun emptyMouseReportIsFourZeroBytes() {
        assertArrayEquals(ByteArray(4), HidReportBuilder.emptyMouseReport())
    }

    @Test
    fun splitDeltaHandlesZeroBoundaryAndLargeValues() {
        assertEquals(emptyList<Int>(), HidReportBuilder.splitDelta(0))
        assertEquals(listOf(42), HidReportBuilder.splitDelta(42))
        assertEquals(listOf(-42), HidReportBuilder.splitDelta(-42))
        assertEquals(listOf(127), HidReportBuilder.splitDelta(127))
        assertEquals(listOf(-127), HidReportBuilder.splitDelta(-127))

        val pos300 = HidReportBuilder.splitDelta(300)
        assertEquals(listOf(127, 127, 46), pos300)
        assertEquals(300, pos300.sum())
        assertTrue(pos300.all { it in -127..127 })

        val neg300 = HidReportBuilder.splitDelta(-300)
        assertEquals(listOf(-127, -127, -46), neg300)
        assertEquals(-300, neg300.sum())
        assertTrue(neg300.all { it in -127..127 })

        val large = HidReportBuilder.splitDelta(10_000)
        assertEquals(10_000, large.sum())
        assertTrue(large.all { it in -127..127 })
    }
}
