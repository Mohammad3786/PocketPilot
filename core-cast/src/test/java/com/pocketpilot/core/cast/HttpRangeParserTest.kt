package com.pocketpilot.core.cast

import org.junit.Assert.assertEquals
import org.junit.Test

class HttpRangeParserTest {

    @Test
    fun absentOrBlankRangeReturnsFull() {
        assertEquals(ByteRangeResult.Full, HttpRangeParser.parse(null, 1000L))
        assertEquals(ByteRangeResult.Full, HttpRangeParser.parse("", 1000L))
        assertEquals(ByteRangeResult.Full, HttpRangeParser.parse("   ", 1000L))
    }

    @Test
    fun validClosedOpenAndSuffixRanges() {
        assertEquals(
            ByteRangeResult.Partial(0L, 99L),
            HttpRangeParser.parse("bytes=0-99", 1000L),
        )
        assertEquals(100L, ByteRangeResult.Partial(0L, 99L).length)

        assertEquals(
            ByteRangeResult.Partial(100L, 999L),
            HttpRangeParser.parse("bytes=100-", 1000L),
        )
        assertEquals(
            ByteRangeResult.Partial(500L, 999L),
            HttpRangeParser.parse("bytes=-500", 1000L),
        )
        assertEquals(
            ByteRangeResult.Partial(0L, 9L),
            HttpRangeParser.parse("bytes=-500", 10L),
        )
        assertEquals(
            ByteRangeResult.Partial(0L, 0L),
            HttpRangeParser.parse("bytes=0-0", 10L),
        )
        assertEquals(
            ByteRangeResult.Partial(5L, 9L),
            HttpRangeParser.parse("bytes=5-9999", 10L),
        )
        assertEquals(
            ByteRangeResult.Partial(2L, 4L),
            HttpRangeParser.parse("BYTES=2-4", 10L),
        )
    }

    @Test
    fun malformedAndOutOfBoundsRangesReturnUnsatisfiable() {
        val invalid = listOf(
            "bytes=-",
            "bytes=-0",
            "bytes=10-20",
            "bytes=10-",
            "bytes=8-3",
            "bytes=0-1, 2-3",
            "bytes=0-1,2-3",
            "bytes=--5",
            "bytes=-5-10",
            "bytes=+0-5",
            "bytes=0-+5",
            "bytes=abc-def",
            "bytes=0- 5",
            "bytes= 0-5",
            "items=0-5",
            "bytes=99999999999999999999999999-",
        )
        for (header in invalid) {
            assertEquals(
                "Expected Unsatisfiable for '$header'",
                ByteRangeResult.Unsatisfiable,
                HttpRangeParser.parse(header, 10L),
            )
        }
    }

    @Test
    fun unknownOrEmptyTotalLengthReturnsUnsatisfiableForRangeHeader() {
        assertEquals(ByteRangeResult.Unsatisfiable, HttpRangeParser.parse("bytes=0-5", null))
        assertEquals(ByteRangeResult.Unsatisfiable, HttpRangeParser.parse("bytes=0-5", 0L))
        assertEquals(ByteRangeResult.Unsatisfiable, HttpRangeParser.parse("bytes=0-5", -1L))
    }
}
