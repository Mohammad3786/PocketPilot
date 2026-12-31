package com.pocketpilot.core.tv

import com.pocketpilot.core.tv.protocol.ProtoField
import com.pocketpilot.core.tv.protocol.ProtoFormatException
import com.pocketpilot.core.tv.protocol.ProtoWire
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream

class ProtoWireTest {

    @Test
    fun varintRoundTripsBoundaryValues() {
        val values = listOf(
            0L,
            1L,
            127L,
            128L,
            255L,
            300L,
            622L,
            16_383L,
            16_384L,
            Int.MAX_VALUE.toLong(),
            Long.MAX_VALUE,
            -1L,
            -42L,
        )

        for (value in values) {
            val out = ByteArrayOutputStream()
            ProtoWire.writeVarint(out, value)
            val encoded = out.toByteArray()

            val arrayDecoded = ProtoWire.readVarint(encoded, 0)
            assertEquals("Array decode failed for $value", value, arrayDecoded.value)
            assertEquals(encoded.size, arrayDecoded.nextOffset)

            val streamDecoded = ProtoWire.readVarint(ByteArrayInputStream(encoded))
            assertEquals("Stream decode failed for $value", value, streamDecoded)
        }
    }

    @Test
    fun varintEncodingMatchesKnownProtobufBytes() {
        val out = ByteArrayOutputStream()
        ProtoWire.writeVarint(out, 300L)
        // Official protobuf example: 300 = 0xAC 0x02
        assertArrayEquals(byteArrayOf(0xAC.toByte(), 0x02.toByte()), out.toByteArray())
    }

    @Test(expected = ProtoFormatException::class)
    fun readVarintRejectsOverflowBeyondTenBytes() {
        val elevenBytes = ByteArray(11) { 0x80.toByte() }.also { it[10] = 0x01 }
        ProtoWire.readVarint(elevenBytes, 0)
    }

    @Test(expected = ProtoFormatException::class)
    fun readVarintRejectsInvalidTenthByte() {
        val bad = ByteArray(10) { 0x80.toByte() }.also { it[9] = 0x02 }
        ProtoWire.readVarint(bad, 0)
    }

    @Test(expected = ProtoFormatException::class)
    fun readVarintFromByteArrayRejectsTruncatedContinuation() {
        ProtoWire.readVarint(byteArrayOf(0x80.toByte(), 0x80.toByte()), 0)
    }

    @Test(expected = ProtoFormatException::class)
    fun readVarintFromStreamRejectsMidVarintEof() {
        ProtoWire.readVarint(ByteArrayInputStream(byteArrayOf(0x81.toByte())))
    }

    @Test(expected = EOFException::class)
    fun readDelimitedThrowsEofOnEmptyStream() {
        ProtoWire.readDelimited(ByteArrayInputStream(ByteArray(0)))
    }

    @Test
    fun parseFieldsHandlesAllSupportedWireTypes() {
        val bytes = ProtoWire.encodeMessage { out ->
            ProtoWire.writeVarintField(out, 1, 622)
            ProtoWire.writeTag(out, 2, ProtoWire.WIRE_FIXED64)
            val fixed64 = 0x0102030405060708L
            for (i in 0 until 8) {
                out.write(((fixed64 ushr (i * 8)) and 0xFFL).toInt())
            }
            ProtoWire.writeStringField(out, 3, "PocketPilot")
            ProtoWire.writeBoolField(out, 4, true)
            ProtoWire.writeBytesField(out, 5, byteArrayOf(1, 2, 3))
            ProtoWire.writeTag(out, 6, ProtoWire.WIRE_FIXED32)
            val fixed32 = 0x11223344
            for (i in 0 until 4) {
                out.write((fixed32 ushr (i * 8)) and 0xFF)
            }
        }

        val fields = ProtoWire.parseFields(bytes)
        assertEquals(6, fields.size)
        assertEquals(ProtoField.Varint(1, 622L), fields[0])
        assertEquals(ProtoField.Fixed64(2, 0x0102030405060708L), fields[1])
        assertEquals("PocketPilot", (fields[2] as ProtoField.LengthDelimited).asString())
        assertEquals(ProtoField.Varint(4, 1L), fields[3])
        assertArrayEquals(byteArrayOf(1, 2, 3), (fields[4] as ProtoField.LengthDelimited).bytes)
        assertEquals(ProtoField.Fixed32(6, 0x11223344), fields[5])
    }

    @Test
    fun delimitedFrameRoundTripsAndHandlesSplitReads() {
        val payload = ProtoWire.encodeMessage { out ->
            ProtoWire.writeVarintField(out, 1, 200)
            ProtoWire.writeStringField(out, 2, "Living Room TV")
        }
        val frame = ProtoWire.encodeDelimited(payload)

        // Feed at most 1 byte per InputStream.read() call to simulate heavily fragmented TCP/TLS reads.
        val byteAtATimeStream = object : InputStream() {
            private var pos = 0
            override fun read(): Int =
                if (pos < frame.size) frame[pos++].toInt() and 0xFF else -1

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (pos >= frame.size) return -1
                if (len <= 0) return 0
                b[off] = frame[pos++]
                return 1
            }
        }

        val decoded = ProtoWire.readDelimited(byteAtATimeStream)
        assertArrayEquals(payload, decoded)
    }

    @Test
    fun readDelimitedHandlesZeroLengthFrame() {
        val frame = ProtoWire.encodeDelimited(ByteArray(0))
        val decoded = ProtoWire.readDelimited(ByteArrayInputStream(frame))
        assertEquals(0, decoded.size)
    }

    @Test
    fun readDelimitedRejectsOversizedFrame() {
        val out = ByteArrayOutputStream()
        ProtoWire.writeVarint(out, (ProtoWire.MAX_FRAME_SIZE + 1).toLong())
        val stream = ByteArrayInputStream(out.toByteArray())

        val result = runCatching { ProtoWire.readDelimited(stream) }
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ProtoFormatException)
    }

    @Test
    fun readDelimitedRejectsNegativeLongLengthPrefix() {
        val out = ByteArrayOutputStream()
        ProtoWire.writeVarint(out, -1L)
        val stream = ByteArrayInputStream(out.toByteArray())

        val result = runCatching { ProtoWire.readDelimited(stream) }
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ProtoFormatException)
    }

    @Test(expected = EOFException::class)
    fun readDelimitedRejectsTruncatedBody() {
        val out = ByteArrayOutputStream()
        ProtoWire.writeVarint(out, 10L)
        out.write(byteArrayOf(1, 2, 3))
        ProtoWire.readDelimited(ByteArrayInputStream(out.toByteArray()))
    }

    @Test(expected = ProtoFormatException::class)
    fun parseFieldsRejectsFieldNumberZero() {
        val bytes = byteArrayOf(0x00, 0x01)
        ProtoWire.parseFields(bytes)
    }

    @Test(expected = ProtoFormatException::class)
    fun parseFieldsRejectsUnknownWireType() {
        // Field 1, wire type 3 (deprecated start group) => tag = (1 shl 3) or 3 = 11
        val bytes = byteArrayOf(11)
        ProtoWire.parseFields(bytes)
    }

    @Test(expected = ProtoFormatException::class)
    fun parseFieldsRejectsLengthOverflowWithoutCrashing() {
        val out = ByteArrayOutputStream()
        ProtoWire.writeTag(out, 1, ProtoWire.WIRE_LENGTH_DELIMITED)
        ProtoWire.writeVarint(out, Int.MAX_VALUE.toLong())
        out.write(byteArrayOf(0x01, 0x02))
        ProtoWire.parseFields(out.toByteArray())
    }

    @Test(expected = ProtoFormatException::class)
    fun parseFieldsRejectsTruncatedFixed64() {
        val out = ByteArrayOutputStream()
        ProtoWire.writeTag(out, 1, ProtoWire.WIRE_FIXED64)
        out.write(byteArrayOf(1, 2, 3, 4))
        ProtoWire.parseFields(out.toByteArray())
    }

    @Test(expected = ProtoFormatException::class)
    fun parseFieldsRejectsTruncatedFixed32() {
        val out = ByteArrayOutputStream()
        ProtoWire.writeTag(out, 1, ProtoWire.WIRE_FIXED32)
        out.write(byteArrayOf(1, 2))
        ProtoWire.parseFields(out.toByteArray())
    }
}
