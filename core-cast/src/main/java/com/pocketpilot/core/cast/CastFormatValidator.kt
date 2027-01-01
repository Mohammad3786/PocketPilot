package com.pocketpilot.core.cast

import java.util.Locale

/**
 * Exception thrown when a local media item is not supported by the Google Cast
 * Default Media Receiver. Carries a plain-language user message and next step.
 */
class UnsupportedCastFormatException(
    val reason: String,
    val nextStep: String,
) : IllegalArgumentException("$reason $nextStep")

/**
 * Pure JVM validator for media formats supported by the official Google Cast
 * Default Media Receiver.
 */
object CastFormatValidator {

    private val MIME_ALIASES = mapOf(
        "image/jpg" to "image/jpeg",
        "audio/x-wav" to "audio/wav",
        "audio/wave" to "audio/wav",
        "audio/mp3" to "audio/mpeg",
        "audio/m4a" to "audio/mp4",
        "audio/x-m4a" to "audio/mp4",
        "audio/x-flac" to "audio/flac",
    )

    private val SUPPORTED_MIME_KINDS = mapOf(
        // Video
        "video/mp4" to CastMediaKind.VIDEO,
        "video/webm" to CastMediaKind.VIDEO,
        // Audio
        "audio/mpeg" to CastMediaKind.AUDIO,
        "audio/mp4" to CastMediaKind.AUDIO,
        "audio/ogg" to CastMediaKind.AUDIO,
        "audio/wav" to CastMediaKind.AUDIO,
        "audio/flac" to CastMediaKind.AUDIO,
        "audio/webm" to CastMediaKind.AUDIO,
        // Image
        "image/jpeg" to CastMediaKind.PHOTO,
        "image/png" to CastMediaKind.PHOTO,
        "image/gif" to CastMediaKind.PHOTO,
        "image/webp" to CastMediaKind.PHOTO,
        "image/bmp" to CastMediaKind.PHOTO,
    )

    private val EXTENSION_TO_MIME = mapOf(
        "mp4" to "video/mp4",
        "m4v" to "video/mp4",
        "webm" to "video/webm",
        "mp3" to "audio/mpeg",
        "m4a" to "audio/mp4",
        "ogg" to "audio/ogg",
        "oga" to "audio/ogg",
        "wav" to "audio/wav",
        "flac" to "audio/flac",
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "png" to "image/png",
        "gif" to "image/gif",
        "webp" to "image/webp",
        "bmp" to "image/bmp",
    )

    private val MIME_TO_SAFE_EXT = mapOf(
        "video/mp4" to "mp4",
        "video/webm" to "webm",
        "audio/mpeg" to "mp3",
        "audio/mp4" to "m4a",
        "audio/ogg" to "ogg",
        "audio/wav" to "wav",
        "audio/flac" to "flac",
        "audio/webm" to "webm",
        "image/jpeg" to "jpg",
        "image/png" to "png",
        "image/gif" to "gif",
        "image/webp" to "webp",
        "image/bmp" to "bmp",
    )

    private val UNSUPPORTED_VIDEO_EXTS = setOf(
        "mkv", "avi", "mov", "wmv", "flv", "3gp", "ts", "m2ts", "mpg", "mpeg",
    )
    private val UNSUPPORTED_AUDIO_EXTS = setOf(
        "wma", "aiff", "aif", "ape", "amr",
    )
    private val UNSUPPORTED_IMAGE_EXTS = setOf(
        "heic", "heif", "tif", "tiff", "raw", "dng", "svg", "avif",
    )

    /**
     * Validates [mimeType] (with optional [displayName] extension fallback when MIME
     * is missing or generic) against supported Google Cast Default Media Receiver types.
     */
    fun validate(mimeType: String?, displayName: String? = null): Result<CastMediaKind> {
        val normalized = normalizeMimeType(mimeType, displayName)
        if (normalized != null) {
            val kind = SUPPORTED_MIME_KINDS[normalized]
            if (kind != null) {
                return Result.success(kind)
            }
        }
        return Result.failure(buildUnsupportedException(normalized, displayName))
    }

    /**
     * Normalizes aliases and strips MIME parameters (e.g. `; codecs=...`).
     * Falls back to file extension inference only when [mimeType] is blank or generic.
     */
    fun normalizeMimeType(mimeType: String?, displayName: String? = null): String? {
        val cleaned = mimeType
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase(Locale.ROOT)
            ?.takeIf { it.isNotEmpty() }

        if (cleaned != null && cleaned != "application/octet-stream" && cleaned != "*/*") {
            return MIME_ALIASES[cleaned] ?: cleaned
        }

        val ext = extractExtension(displayName) ?: return cleaned
        return EXTENSION_TO_MIME[ext] ?: cleaned
    }

    /**
     * Returns a safe, fixed alphanumeric extension for the served media URL.
     */
    fun safeExtensionFor(mimeType: String): String {
        val normalized = normalizeMimeType(mimeType)
        return normalized?.let { MIME_TO_SAFE_EXT[it] } ?: "bin"
    }

    private fun extractExtension(displayName: String?): String? {
        val name = displayName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val dotIndex = name.lastIndexOf('.')
        if (dotIndex < 0 || dotIndex == name.lastIndex) return null
        return name.substring(dotIndex + 1).lowercase(Locale.ROOT)
    }

    private fun buildUnsupportedException(
        normalizedMime: String?,
        displayName: String?,
    ): UnsupportedCastFormatException {
        val ext = extractExtension(displayName)
        val isVideo = normalizedMime?.startsWith("video/") == true || ext in UNSUPPORTED_VIDEO_EXTS
        val isAudio = normalizedMime?.startsWith("audio/") == true || ext in UNSUPPORTED_AUDIO_EXTS
        val isImage = normalizedMime?.startsWith("image/") == true || ext in UNSUPPORTED_IMAGE_EXTS

        val nextStep = when {
            isVideo -> "Try converting or picking an MP4 (H.264) or WebM video instead."
            isAudio -> "Try picking an MP3, M4A, WAV, OGG, or FLAC audio file instead."
            isImage -> "Try picking a JPG, PNG, WebP, GIF, or BMP photo instead."
            else -> "Choose an MP4/WebM video, MP3/M4A/WAV/FLAC audio file, or JPG/PNG/WebP/GIF photo."
        }
        return UnsupportedCastFormatException(
            reason = "Format not supported for casting.",
            nextStep = nextStep,
        )
    }
}
