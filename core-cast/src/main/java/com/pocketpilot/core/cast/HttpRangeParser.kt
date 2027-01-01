package com.pocketpilot.core.cast

/**
 * Result of strictly parsing an HTTP `Range: bytes=...` header.
 */
sealed interface ByteRangeResult {
    data object Full : ByteRangeResult
    data class Partial(val start: Long, val end: Long) : ByteRangeResult {
        val length: Long get() = end - start + 1L
    }
    data object Unsatisfiable : ByteRangeResult
}

/**
 * Strict pure-JVM parser for single HTTP byte ranges (`Range: bytes=...`).
 * Rejects multi-range, negative, inverted, malformed, non-numeric, and out-of-bounds headers.
 */
object HttpRangeParser {

    private const val BYTES_PREFIX = "bytes="

    fun parse(rangeHeader: String?, totalLength: Long?): ByteRangeResult {
        if (rangeHeader == null || rangeHeader.isBlank()) {
            return ByteRangeResult.Full
        }
        if (totalLength == null || totalLength <= 0L) {
            return ByteRangeResult.Unsatisfiable
        }

        val trimmed = rangeHeader.trim()
        if (!trimmed.startsWith(BYTES_PREFIX, ignoreCase = true)) {
            return ByteRangeResult.Unsatisfiable
        }

        val spec = trimmed.substring(BYTES_PREFIX.length)
        if (spec.isEmpty() || spec.contains(',') || spec.count { it == '-' } != 1) {
            return ByteRangeResult.Unsatisfiable
        }

        val dashIndex = spec.indexOf('-')
        val startStr = spec.substring(0, dashIndex)
        val endStr = spec.substring(dashIndex + 1)

        if (startStr.isEmpty() && endStr.isEmpty()) {
            return ByteRangeResult.Unsatisfiable
        }

        // Suffix range: bytes=-500
        if (startStr.isEmpty()) {
            if (!isAsciiDigits(endStr)) return ByteRangeResult.Unsatisfiable
            val suffixLength = endStr.toLongOrNull() ?: return ByteRangeResult.Unsatisfiable
            if (suffixLength <= 0L) return ByteRangeResult.Unsatisfiable
            val start = (totalLength - suffixLength).coerceAtLeast(0L)
            return ByteRangeResult.Partial(start = start, end = totalLength - 1L)
        }

        if (!isAsciiDigits(startStr)) return ByteRangeResult.Unsatisfiable
        val start = startStr.toLongOrNull() ?: return ByteRangeResult.Unsatisfiable
        if (start < 0L || start >= totalLength) return ByteRangeResult.Unsatisfiable

        // Open-ended range: bytes=100-
        if (endStr.isEmpty()) {
            return ByteRangeResult.Partial(start = start, end = totalLength - 1L)
        }

        // Closed range: bytes=0-1023
        if (!isAsciiDigits(endStr)) return ByteRangeResult.Unsatisfiable
        val rawEnd = endStr.toLongOrNull() ?: return ByteRangeResult.Unsatisfiable
        if (rawEnd < 0L || start > rawEnd) return ByteRangeResult.Unsatisfiable

        val clampedEnd = rawEnd.coerceAtMost(totalLength - 1L)
        return ByteRangeResult.Partial(start = start, end = clampedEnd)
    }

    private fun isAsciiDigits(value: String): Boolean {
        if (value.isEmpty()) return false
        for (ch in value) {
            if (ch !in '0'..'9') return false
        }
        return true
    }
}
