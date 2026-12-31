package com.pocketpilot.core.tv.protocol

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * Thrown when a protobuf binary stream or frame is truncated, malformed, or exceeds safety limits.
 */
class ProtoFormatException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Result of decoding a varint from a byte array.
 */
data class VarintResult(
    val value: Long,
    val nextOffset: Int,
)

/**
 * A single decoded protobuf wire field.
 */
sealed interface ProtoField {
    val fieldNumber: Int

    data class Varint(override val fieldNumber: Int, val value: Long) : ProtoField

    data class Fixed64(override val fieldNumber: Int, val value: Long) : ProtoField

    data class LengthDelimited(override val fieldNumber: Int, val bytes: ByteArray) : ProtoField {
        fun asString(): String = bytes.toString(Charsets.UTF_8)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is LengthDelimited) return false
            return fieldNumber == other.fieldNumber && bytes.contentEquals(other.bytes)
        }

        override fun hashCode(): Int {
            var result = fieldNumber
            result = 31 * result + bytes.contentHashCode()
            return result
        }
    }

    data class Fixed32(override val fieldNumber: Int, val value: Int) : ProtoField
}

/**
 * Minimal, pure-Kotlin protobuf binary wire codec with zero third-party dependencies.
 *
 * Security invariants:
 * - Strictly bounds-checks all reads and lengths to prevent OOM, negative array sizes, and infinite loops.
 * - Rejects delimited frames larger than [MAX_FRAME_SIZE] (1 MiB).
 * - Never logs payloads.
 */
object ProtoWire {
    const val WIRE_VARINT = 0
    const val WIRE_FIXED64 = 1
    const val WIRE_LENGTH_DELIMITED = 2
    const val WIRE_FIXED32 = 5

    /** Maximum allowed delimited frame size (1 MiB) to guard against malformed streams. */
    const val MAX_FRAME_SIZE = 1024 * 1024

    private const val MAX_VARINT_BYTES = 10

    fun writeVarint(out: OutputStream, value: Long) {
        var remaining = value
        while (true) {
            if ((remaining and 0x7FL.inv()) == 0L) {
                out.write(remaining.toInt())
                return
            }
            out.write(((remaining.toInt() and 0x7F) or 0x80))
            remaining = remaining ushr 7
        }
    }

    fun writeTag(out: OutputStream, fieldNumber: Int, wireType: Int) {
        require(fieldNumber > 0) { "Protobuf field number must be > 0, got $fieldNumber" }
        require(wireType in 0..7) { "Invalid protobuf wire type: $wireType" }
        val tag = (fieldNumber.toLong() shl 3) or wireType.toLong()
        writeVarint(out, tag)
    }

    fun writeVarintField(out: OutputStream, fieldNumber: Int, value: Long) {
        writeTag(out, fieldNumber, WIRE_VARINT)
        writeVarint(out, value)
    }

    fun writeVarintField(out: OutputStream, fieldNumber: Int, value: Int) {
        writeVarintField(out, fieldNumber, value.toLong())
    }

    fun writeBoolField(out: OutputStream, fieldNumber: Int, value: Boolean) {
        writeVarintField(out, fieldNumber, if (value) 1L else 0L)
    }

    fun writeBytesField(out: OutputStream, fieldNumber: Int, value: ByteArray) {
        writeTag(out, fieldNumber, WIRE_LENGTH_DELIMITED)
        writeVarint(out, value.size.toLong())
        out.write(value)
    }

    fun writeStringField(out: OutputStream, fieldNumber: Int, value: String) {
        writeBytesField(out, fieldNumber, value.toByteArray(Charsets.UTF_8))
    }

    fun writeMessageField(out: OutputStream, fieldNumber: Int, message: ByteArray) {
        writeBytesField(out, fieldNumber, message)
    }

    inline fun encodeMessage(block: (OutputStream) -> Unit): ByteArray {
        val out = ByteArrayOutputStream()
        block(out)
        return out.toByteArray()
    }

    /**
     * Prepends a base-128 varint length prefix to [message] for streaming over TCP/TLS sockets.
     */
    fun encodeDelimited(message: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(message.size + 5)
        writeVarint(out, message.size.toLong())
        out.write(message)
        return out.toByteArray()
    }

    /**
     * Decodes a base-128 varint starting at [startOffset] in [bytes].
     */
    fun readVarint(bytes: ByteArray, startOffset: Int): VarintResult {
        if (startOffset < 0 || startOffset > bytes.size) {
            throw ProtoFormatException("Varint offset $startOffset out of bounds for length ${bytes.size}")
        }
        var result = 0L
        var shift = 0
        var offset = startOffset
        var count = 0

        while (offset < bytes.size) {
            val b = bytes[offset].toInt() and 0xFF
            offset++
            count++

            if (count == MAX_VARINT_BYTES && b > 0x01) {
                throw ProtoFormatException("Malformed varint: overflows 64-bit integer")
            }

            result = result or ((b and 0x7F).toLong() shl shift)
            if ((b and 0x80) == 0) {
                return VarintResult(value = result, nextOffset = offset)
            }

            shift += 7
            if (count >= MAX_VARINT_BYTES) {
                throw ProtoFormatException("Malformed varint: exceeded $MAX_VARINT_BYTES bytes")
            }
        }
        throw ProtoFormatException("Truncated varint at offset $startOffset")
    }

    /**
     * Reads a base-128 varint from [input].
     * Throws [EOFException] if the stream ends before the first byte is read.
     * Throws [ProtoFormatException] if the stream ends mid-varint or overflows 64 bits.
     */
    fun readVarint(input: InputStream): Long {
        var result = 0L
        var shift = 0
        var count = 0

        while (true) {
            val next = input.read()
            if (next < 0) {
                if (count == 0) {
                    throw EOFException("Unexpected end of stream while reading frame length")
                }
                throw ProtoFormatException("Truncated varint after $count byte(s)")
            }
            count++
            if (count == MAX_VARINT_BYTES && next > 0x01) {
                throw ProtoFormatException("Malformed varint: overflows 64-bit integer")
            }

            result = result or ((next and 0x7F).toLong() shl shift)
            if ((next and 0x80) == 0) {
                return result
            }

            shift += 7
            if (count >= MAX_VARINT_BYTES) {
                throw ProtoFormatException("Malformed varint: exceeded $MAX_VARINT_BYTES bytes")
            }
        }
    }

    /**
     * Reads a single base-128 varint length-delimited frame from [input].
     * Handles split TCP/TLS reads safely and rejects oversized frames (> [maxSize]).
     */
    fun readDelimited(input: InputStream, maxSize: Int = MAX_FRAME_SIZE): ByteArray {
        require(maxSize >= 0) { "maxSize must be >= 0" }
        val rawLength = readVarint(input)
        if (rawLength < 0L || rawLength > maxSize.toLong()) {
            throw ProtoFormatException(
                "Invalid frame length $rawLength (maximum allowed is $maxSize bytes)",
            )
        }
        val length = rawLength.toInt()
        if (length == 0) {
            return ByteArray(0)
        }

        val buffer = ByteArray(length)
        var totalRead = 0
        while (totalRead < length) {
            val read = input.read(buffer, totalRead, length - totalRead)
            if (read < 0) {
                throw EOFException(
                    "Stream ended after reading $totalRead of $length bytes",
                )
            }
            totalRead += read
        }
        return buffer
    }

    /**
     * Parses all protobuf fields in [bytes] strictly checking offsets and lengths.
     */
    fun parseFields(bytes: ByteArray): List<ProtoField> {
        val fields = mutableListOf<ProtoField>()
        var offset = 0

        while (offset < bytes.size) {
            val tagResult = readVarint(bytes, offset)
            val tag = tagResult.value
            offset = tagResult.nextOffset

            val wireType = (tag and 0x07L).toInt()
            val fieldNumberLong = tag ushr 3
            if (fieldNumberLong <= 0L || fieldNumberLong > Int.MAX_VALUE.toLong()) {
                throw ProtoFormatException("Invalid protobuf field number: $fieldNumberLong")
            }
            val fieldNumber = fieldNumberLong.toInt()

            when (wireType) {
                WIRE_VARINT -> {
                    val valueResult = readVarint(bytes, offset)
                    offset = valueResult.nextOffset
                    fields.add(ProtoField.Varint(fieldNumber, valueResult.value))
                }

                WIRE_FIXED64 -> {
                    if (bytes.size - offset < 8) {
                        throw ProtoFormatException("Truncated fixed64 field $fieldNumber at offset $offset")
                    }
                    var value = 0L
                    for (i in 0 until 8) {
                        value = value or ((bytes[offset + i].toLong() and 0xFFL) shl (i * 8))
                    }
                    offset += 8
                    fields.add(ProtoField.Fixed64(fieldNumber, value))
                }

                WIRE_LENGTH_DELIMITED -> {
                    val lengthResult = readVarint(bytes, offset)
                    offset = lengthResult.nextOffset
                    val lenLong = lengthResult.value
                    val remainingLong = (bytes.size - offset).toLong()
                    if (lenLong < 0L || lenLong > remainingLong) {
                        throw ProtoFormatException(
                            "Truncated length-delimited field $fieldNumber: declared $lenLong bytes, $remainingLong available",
                        )
                    }
                    val len = lenLong.toInt()
                    val slice = bytes.copyOfRange(offset, offset + len)
                    offset += len
                    fields.add(ProtoField.LengthDelimited(fieldNumber, slice))
                }

                WIRE_FIXED32 -> {
                    if (bytes.size - offset < 4) {
                        throw ProtoFormatException("Truncated fixed32 field $fieldNumber at offset $offset")
                    }
                    var value = 0
                    for (i in 0 until 4) {
                        value = value or ((bytes[offset + i].toInt() and 0xFF) shl (i * 8))
                    }
                    offset += 4
                    fields.add(ProtoField.Fixed32(fieldNumber, value))
                }

                else -> {
                    throw ProtoFormatException("Unsupported protobuf wire type $wireType for field $fieldNumber")
                }
            }
        }

        return fields
    }
}

internal fun List<ProtoField>.firstVarint(fieldNumber: Int): Long? =
    firstOrNull { it.fieldNumber == fieldNumber && it is ProtoField.Varint }?.let { (it as ProtoField.Varint).value }

internal fun List<ProtoField>.firstBytes(fieldNumber: Int): ByteArray? =
    firstOrNull { it.fieldNumber == fieldNumber && it is ProtoField.LengthDelimited }
        ?.let { (it as ProtoField.LengthDelimited).bytes }

internal fun List<ProtoField>.firstString(fieldNumber: Int): String? =
    firstBytes(fieldNumber)?.toString(Charsets.UTF_8)

internal fun List<ProtoField>.allBytes(fieldNumber: Int): List<ByteArray> =
    filter { it.fieldNumber == fieldNumber && it is ProtoField.LengthDelimited }
        .map { (it as ProtoField.LengthDelimited).bytes }
