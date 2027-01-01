package com.pocketpilot.core.cast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CastFormatValidatorTest {

    @Test
    fun supportedVideoTypesPassValidation() {
        assertEquals(CastMediaKind.VIDEO, CastFormatValidator.validate("video/mp4").getOrThrow())
        assertEquals(CastMediaKind.VIDEO, CastFormatValidator.validate("video/webm").getOrThrow())
        assertEquals(
            CastMediaKind.VIDEO,
            CastFormatValidator.validate("VIDEO/MP4; codecs=\"avc1.42E01E\"").getOrThrow(),
        )
    }

    @Test
    fun supportedAudioTypesAndAliasesPassValidation() {
        val cases = listOf(
            "audio/mpeg",
            "audio/mp3",
            "audio/mp4",
            "audio/m4a",
            "audio/x-m4a",
            "audio/ogg",
            "audio/wav",
            "audio/x-wav",
            "audio/wave",
            "audio/flac",
            "audio/x-flac",
            "audio/webm",
        )
        for (mime in cases) {
            assertEquals("Expected AUDIO for $mime", CastMediaKind.AUDIO, CastFormatValidator.validate(mime).getOrThrow())
        }
    }

    @Test
    fun supportedImageTypesAndAliasesPassValidation() {
        val cases = listOf(
            "image/jpeg",
            "image/jpg",
            "image/png",
            "image/gif",
            "image/webp",
            "image/bmp",
        )
        for (mime in cases) {
            assertEquals("Expected PHOTO for $mime", CastMediaKind.PHOTO, CastFormatValidator.validate(mime).getOrThrow())
        }
    }

    @Test
    fun extensionFallbackWorksWhenMimeMissingOrGeneric() {
        assertEquals(CastMediaKind.VIDEO, CastFormatValidator.validate(null, "clip.mp4").getOrThrow())
        assertEquals(
            CastMediaKind.AUDIO,
            CastFormatValidator.validate("application/octet-stream", "track.FLAC").getOrThrow(),
        )
        assertEquals(CastMediaKind.PHOTO, CastFormatValidator.validate("   ", "photo.webp").getOrThrow())
        assertEquals(CastMediaKind.AUDIO, CastFormatValidator.validate("*/*", "voice.m4a").getOrThrow())
    }

    @Test
    fun unsupportedFormatsReturnHonestFormatNotSupportedError() {
        val unsupported = listOf(
            "video/x-matroska" to "movie.mkv",
            "video/x-msvideo" to "clip.avi",
            "video/quicktime" to "video.mov",
            "video/x-ms-wmv" to "old.wmv",
            "image/heic" to "photo.heic",
            "image/heif" to "photo.heif",
            "application/octet-stream" to "archive.mkv",
            null to "mystery.avi",
            null to "picture.heic",
            null to null,
            "" to "",
        )
        for ((mime, name) in unsupported) {
            val result = CastFormatValidator.validate(mime, name)
            assertTrue("Expected failure for mime=$mime name=$name", result.isFailure)
            val error = result.exceptionOrNull() as UnsupportedCastFormatException
            assertTrue(
                "Expected 'Format not supported' in '${error.reason}'",
                error.reason.contains("Format not supported", ignoreCase = true),
            )
            assertTrue("Expected helpful next step for mime=$mime name=$name", error.nextStep.isNotBlank())
        }
    }

    @Test
    fun safeExtensionMapsAliasesAndUnknownsSafely() {
        assertEquals("mp4", CastFormatValidator.safeExtensionFor("video/mp4"))
        assertEquals("webm", CastFormatValidator.safeExtensionFor("video/webm"))
        assertEquals("mp3", CastFormatValidator.safeExtensionFor("audio/mp3"))
        assertEquals("mp3", CastFormatValidator.safeExtensionFor("audio/mpeg"))
        assertEquals("m4a", CastFormatValidator.safeExtensionFor("audio/x-m4a"))
        assertEquals("m4a", CastFormatValidator.safeExtensionFor("audio/mp4"))
        assertEquals("wav", CastFormatValidator.safeExtensionFor("audio/x-wav"))
        assertEquals("ogg", CastFormatValidator.safeExtensionFor("audio/ogg"))
        assertEquals("flac", CastFormatValidator.safeExtensionFor("audio/flac"))
        assertEquals("webm", CastFormatValidator.safeExtensionFor("audio/webm"))
        assertEquals("jpg", CastFormatValidator.safeExtensionFor("image/jpg"))
        assertEquals("jpg", CastFormatValidator.safeExtensionFor("image/jpeg"))
        assertEquals("png", CastFormatValidator.safeExtensionFor("image/png"))
        assertEquals("gif", CastFormatValidator.safeExtensionFor("image/gif"))
        assertEquals("webp", CastFormatValidator.safeExtensionFor("image/webp"))
        assertEquals("bmp", CastFormatValidator.safeExtensionFor("image/bmp"))
        assertEquals("bin", CastFormatValidator.safeExtensionFor("../evil"))
    }
}
