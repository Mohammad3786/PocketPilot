package com.pocketpilot.core.tv

import com.pocketpilot.core.tv.protocol.AndroidTvProtocol
import com.pocketpilot.core.tv.protocol.PairingSecret
import com.pocketpilot.core.tv.protocol.ParsedPairingMessage
import com.pocketpilot.core.tv.protocol.ParsedRemoteMessage
import com.pocketpilot.core.tv.protocol.ProtoWire
import com.pocketpilot.core.tv.protocol.firstBytes
import com.pocketpilot.core.tv.protocol.firstString
import com.pocketpilot.core.tv.protocol.firstVarint
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger
import java.security.MessageDigest
import java.security.Principal
import java.security.PublicKey
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Date
import javax.security.auth.x500.X500Principal

class AndroidTvProtocolTest {

    @Test
    fun protocolConstantsMatchAndroidTvRemoteV2Spec() {
        assertEquals(6467, AndroidTvProtocol.PAIRING_PORT)
        assertEquals(6466, AndroidTvProtocol.REMOTE_PORT)
        assertEquals("_androidtvremote2._tcp.", AndroidTvProtocol.NSD_SERVICE_TYPE)
        assertEquals(2, AndroidTvProtocol.PROTOCOL_VERSION)
        assertEquals(1, AndroidTvProtocol.CLIENT_ROLE_INPUT)
        assertEquals(3, AndroidTvProtocol.ENCODING_HEXADECIMAL)
        assertEquals(6, AndroidTvProtocol.ENCODING_SYMBOL_LENGTH)
        assertEquals(622, AndroidTvProtocol.REMOTE_FEATURES)
        assertEquals(1, AndroidTvProtocol.DIRECTION_START_LONG)
        assertEquals(2, AndroidTvProtocol.DIRECTION_END_LONG)
        assertEquals(3, AndroidTvProtocol.DIRECTION_SHORT)
    }

    @Test
    fun keyCodeMappingsMatchAndroidKeyEventJava() {
        assertEquals(13, TvKey.entries.size)
        assertEquals(19, AndroidTvProtocol.keyCodeFor(TvKey.UP))
        assertEquals(20, AndroidTvProtocol.keyCodeFor(TvKey.DOWN))
        assertEquals(21, AndroidTvProtocol.keyCodeFor(TvKey.LEFT))
        assertEquals(22, AndroidTvProtocol.keyCodeFor(TvKey.RIGHT))
        assertEquals(23, AndroidTvProtocol.keyCodeFor(TvKey.OK))
        assertEquals(4, AndroidTvProtocol.keyCodeFor(TvKey.BACK))
        assertEquals(3, AndroidTvProtocol.keyCodeFor(TvKey.HOME))
        assertEquals(24, AndroidTvProtocol.keyCodeFor(TvKey.VOLUME_UP))
        assertEquals(25, AndroidTvProtocol.keyCodeFor(TvKey.VOLUME_DOWN))
        assertEquals(164, AndroidTvProtocol.keyCodeFor(TvKey.MUTE))
        assertEquals(26, AndroidTvProtocol.keyCodeFor(TvKey.POWER))
        assertEquals(66, AndroidTvProtocol.keyCodeFor(TvKey.ENTER))
        assertEquals(67, AndroidTvProtocol.keyCodeFor(TvKey.BACKSPACE))
    }

    @Test
    fun stripLeadingZeroRemovesSignBytesAndPreservesSingleZero() {
        assertArrayEquals(
            byteArrayOf(0x80.toByte(), 0x01),
            PairingSecret.stripLeadingZero(byteArrayOf(0x00, 0x80.toByte(), 0x01)),
        )
        assertArrayEquals(
            byteArrayOf(0x01, 0x00, 0x01),
            PairingSecret.stripLeadingZero(byteArrayOf(0x01, 0x00, 0x01)),
        )
        assertArrayEquals(
            byteArrayOf(0x00),
            PairingSecret.stripLeadingZero(byteArrayOf(0x00, 0x00)),
        )
    }

    @Test
    fun computeSecretVerifiesValidHexCodeCaseInsensitivelyAndStripsLeadingZero() {
        // MSB set (0xFF...) so BigInteger.toByteArray() includes a leading 0x00 sign byte.
        val cMod = BigInteger(1, byteArrayOf(0xFF.toByte(), 0x11, 0x22, 0x33))
        val cExp = BigInteger.valueOf(65537L)
        val sMod = BigInteger(1, byteArrayOf(0x80.toByte(), 0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte()))
        val sExp = BigInteger.valueOf(65537L)
        assertEquals(5, cMod.toByteArray().size)
        assertEquals(0, cMod.toByteArray()[0].toInt())

        val nonce = byteArrayOf(0x4E, 0x9A.toByte())
        val expectedHash = MessageDigest.getInstance("SHA-256").run {
            update(byteArrayOf(0xFF.toByte(), 0x11, 0x22, 0x33))
            update(byteArrayOf(0x01, 0x00, 0x01))
            update(byteArrayOf(0x80.toByte(), 0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte()))
            update(byteArrayOf(0x01, 0x00, 0x01))
            update(nonce)
            digest()
        }
        val hexUpper = "%02X%02X%02X".format(expectedHash[0], nonce[0], nonce[1])
        val hexLower = hexUpper.lowercase()

        val upperResult = PairingSecret.computeSecret(cMod, cExp, sMod, sExp, hexUpper)
        assertTrue(upperResult.isSuccess)
        assertArrayEquals(expectedHash, upperResult.getOrThrow())

        val lowerResult = PairingSecret.computeSecret(cMod, cExp, sMod, sExp, hexLower)
        assertTrue(lowerResult.isSuccess)
        assertArrayEquals(expectedHash, lowerResult.getOrThrow())
    }

    @Test
    fun computeSecretRejectsMismatchWithoutLeakingCode() {
        val mod = BigInteger.valueOf(0x12345678L)
        val exp = BigInteger.valueOf(65537L)
        val nonce = byteArrayOf(0x10, 0x20)
        val hash = MessageDigest.getInstance("SHA-256").run {
            update(PairingSecret.stripLeadingZero(mod.toByteArray()))
            update(PairingSecret.stripLeadingZero(exp.toByteArray()))
            update(PairingSecret.stripLeadingZero(mod.toByteArray()))
            update(PairingSecret.stripLeadingZero(exp.toByteArray()))
            update(nonce)
            digest()
        }
        val wrongCheck = ((hash[0].toInt() xor 0xFF) and 0xFF)
        val badCode = "%02X%02X%02X".format(wrongCheck, nonce[0], nonce[1])

        val result = PairingSecret.computeSecret(mod, exp, mod, exp, badCode)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is IllegalArgumentException)
        val msg = result.exceptionOrNull()?.message.orEmpty()
        assertEquals(
            "That pairing code doesn't match what the TV expects. Check the 6 characters on your TV and try again.",
            msg,
        )
        assertFalse(msg.contains(badCode, ignoreCase = true))
    }

    @Test
    fun computeSecretRejectsInvalidHexLengthOrCharacters() {
        val mod = BigInteger.ONE
        val exp = BigInteger.valueOf(65537L)
        val invalidCodes = listOf("", "ABCDE", "ABCDEF0", "ZZZZZZ", "AB CD1", "12-345")

        for (code in invalidCodes) {
            val result = PairingSecret.computeSecret(mod, exp, mod, exp, code)
            assertTrue("Expected failure for invalid code length/chars", result.isFailure)
            assertTrue(result.exceptionOrNull() is IllegalArgumentException)
            if (code.isNotEmpty()) {
                assertFalse(result.exceptionOrNull()?.message.orEmpty().contains(code))
            }
        }
    }

    @Test
    fun pairingMessageBuildersEncodeExpectedFields() {
        val reqFields = ProtoWire.parseFields(
            AndroidTvProtocol.buildPairingRequest(clientName = "PocketPilot", serviceName = "atvremote"),
        )
        assertEquals(2L, reqFields.firstVarint(AndroidTvProtocol.FIELD_PAIRING_PROTOCOL_VERSION))
        assertEquals(200L, reqFields.firstVarint(AndroidTvProtocol.FIELD_PAIRING_STATUS))
        val reqInner = ProtoWire.parseFields(reqFields.firstBytes(AndroidTvProtocol.FIELD_PAIRING_REQUEST)!!)
        assertEquals("atvremote", reqInner.firstString(1))
        assertEquals("PocketPilot", reqInner.firstString(2))

        val optFields = ProtoWire.parseFields(AndroidTvProtocol.buildPairingOption())
        val optInner = ProtoWire.parseFields(optFields.firstBytes(AndroidTvProtocol.FIELD_PAIRING_OPTION)!!)
        val optEncoding = ProtoWire.parseFields(optInner.firstBytes(1)!!)
        assertEquals(3L, optEncoding.firstVarint(1))
        assertEquals(6L, optEncoding.firstVarint(2))
        assertEquals(1L, optInner.firstVarint(3))

        val cfgFields = ProtoWire.parseFields(AndroidTvProtocol.buildPairingConfiguration())
        val cfgInner = ProtoWire.parseFields(cfgFields.firstBytes(AndroidTvProtocol.FIELD_PAIRING_CONFIGURATION)!!)
        val cfgEncoding = ProtoWire.parseFields(cfgInner.firstBytes(1)!!)
        assertEquals(3L, cfgEncoding.firstVarint(1))
        assertEquals(6L, cfgEncoding.firstVarint(2))
        assertEquals(1L, cfgInner.firstVarint(2))

        val secret = ByteArray(32) { it.toByte() }
        val secretFields = ProtoWire.parseFields(AndroidTvProtocol.buildPairingSecret(secret))
        val secretInner = ProtoWire.parseFields(secretFields.firstBytes(AndroidTvProtocol.FIELD_PAIRING_SECRET)!!)
        assertArrayEquals(secret, secretInner.firstBytes(1))
    }

    @Test
    fun parsePairingMessageHandlesAllResponsesAndHidesSecretInToString() {
        val reqAckBytes = ProtoWire.encodeMessage { out ->
            ProtoWire.writeVarintField(out, 1, 2)
            ProtoWire.writeVarintField(out, 2, 200)
            ProtoWire.writeMessageField(
                out,
                11,
                ProtoWire.encodeMessage { inner -> ProtoWire.writeStringField(inner, 1, "Sony Bravia") },
            )
        }
        assertEquals(
            ParsedPairingMessage.PairingRequestAck(status = 200, serverName = "Sony Bravia"),
            AndroidTvProtocol.parsePairingMessage(reqAckBytes),
        )

        val optionBytes = AndroidTvProtocol.buildPairingOption()
        assertEquals(
            ParsedPairingMessage.PairingOption(status = 200, preferredRole = 1),
            AndroidTvProtocol.parsePairingMessage(optionBytes),
        )

        val cfgAckBytes = ProtoWire.encodeMessage { out ->
            ProtoWire.writeVarintField(out, 1, 2)
            ProtoWire.writeVarintField(out, 2, 200)
            ProtoWire.writeMessageField(out, 31, ByteArray(0))
        }
        assertEquals(
            ParsedPairingMessage.PairingConfigurationAck(status = 200),
            AndroidTvProtocol.parsePairingMessage(cfgAckBytes),
        )

        val secret = byteArrayOf(0xDE.toByte(), 0xAD.toByte(), 0xBE.toByte(), 0xEF.toByte())
        val secretAckBytes = ProtoWire.encodeMessage { out ->
            ProtoWire.writeVarintField(out, 1, 2)
            ProtoWire.writeVarintField(out, 2, 200)
            ProtoWire.writeMessageField(
                out,
                41,
                ProtoWire.encodeMessage { inner -> ProtoWire.writeBytesField(inner, 1, secret) },
            )
        }
        val parsedSecretAck = AndroidTvProtocol.parsePairingMessage(secretAckBytes)
            as ParsedPairingMessage.PairingSecretAck
        assertEquals(200, parsedSecretAck.status)
        assertArrayEquals(secret, parsedSecretAck.secret)
        assertFalse(parsedSecretAck.toString().contains("deadbeef", ignoreCase = true))

        val errorBytes = ProtoWire.encodeMessage { out ->
            ProtoWire.writeVarintField(out, 1, 2)
            ProtoWire.writeVarintField(out, 2, 402)
        }
        assertEquals(
            ParsedPairingMessage.Error(status = 402),
            AndroidTvProtocol.parsePairingMessage(errorBytes),
        )
    }

    @Test
    fun remoteMessageBuildersAndParsersRoundTrip() {
        // RemoteConfigure
        val cfg = AndroidTvProtocol.parseRemoteMessage(
            AndroidTvProtocol.buildRemoteConfigure(
                features = 622,
                model = "Pixel 9",
                vendor = "Google",
                packageName = "com.pocketpilot",
                appVersion = "1.0.0",
            ),
        ) as ParsedRemoteMessage.RemoteConfigure
        assertEquals(622, cfg.code1)
        assertEquals("Pixel 9", cfg.serverModel)
        assertEquals("Google", cfg.serverVendor)
        assertEquals("com.pocketpilot", cfg.packageName)
        assertEquals("1.0.0", cfg.appVersion)

        // RemoteSetActive
        val active = AndroidTvProtocol.parseRemoteMessage(
            AndroidTvProtocol.buildRemoteSetActive(622),
        ) as ParsedRemoteMessage.RemoteSetActive
        assertEquals(622, active.active)

        // RemotePingRequest / Response
        val pingReqBytes = ProtoWire.encodeMessage { out ->
            ProtoWire.writeMessageField(
                out,
                8,
                ProtoWire.encodeMessage { inner ->
                    ProtoWire.writeVarintField(inner, 1, 77)
                    ProtoWire.writeVarintField(inner, 2, 1234)
                },
            )
        }
        assertEquals(
            ParsedRemoteMessage.RemotePingRequest(val1 = 77, val2 = 1234),
            AndroidTvProtocol.parseRemoteMessage(pingReqBytes),
        )

        val pingRespFields = ProtoWire.parseFields(AndroidTvProtocol.buildRemotePingResponse(77))
        val pingRespInner = ProtoWire.parseFields(pingRespFields.firstBytes(9)!!)
        assertEquals(77L, pingRespInner.firstVarint(1))

        // RemoteKeyInject
        val keyFields = ProtoWire.parseFields(AndroidTvProtocol.buildRemoteKeyInject(TvKey.HOME))
        val keyInner = ProtoWire.parseFields(keyFields.firstBytes(10)!!)
        assertEquals(3L, keyInner.firstVarint(1))
        assertEquals(AndroidTvProtocol.DIRECTION_SHORT.toLong(), keyInner.firstVarint(2))

        // RemoteStart
        val startBytes = ProtoWire.encodeMessage { out ->
            ProtoWire.writeMessageField(
                out,
                40,
                ProtoWire.encodeMessage { inner -> ProtoWire.writeBoolField(inner, 1, true) },
            )
        }
        assertEquals(
            ParsedRemoteMessage.RemoteStart(started = true),
            AndroidTvProtocol.parseRemoteMessage(startBytes),
        )

        // RemoteSetVolumeLevel
        val volumeBytes = ProtoWire.encodeMessage { out ->
            ProtoWire.writeMessageField(
                out,
                50,
                ProtoWire.encodeMessage { inner ->
                    ProtoWire.writeStringField(inner, 3, "TV Speakers")
                    ProtoWire.writeVarintField(inner, 6, 100)
                    ProtoWire.writeVarintField(inner, 7, 24)
                    ProtoWire.writeBoolField(inner, 8, false)
                },
            )
        }
        assertEquals(
            ParsedRemoteMessage.RemoteSetVolumeLevel(
                playerModel = "TV Speakers",
                volumeMax = 100,
                volumeLevel = 24,
                isMuted = false,
            ),
            AndroidTvProtocol.parseRemoteMessage(volumeBytes),
        )

        // RemoteError
        val errBytes = ProtoWire.encodeMessage { out ->
            ProtoWire.writeMessageField(
                out,
                3,
                ProtoWire.encodeMessage { inner -> ProtoWire.writeBoolField(inner, 1, true) },
            )
        }
        assertEquals(
            ParsedRemoteMessage.RemoteError(value = true),
            AndroidTvProtocol.parseRemoteMessage(errBytes),
        )
    }

    @Test
    fun imeBatchEditAndImeStateParsingProtectTextPrivacy() {
        val secretQuery = "private-search-term-123"
        val batchBytes = AndroidTvProtocol.buildRemoteImeBatchEdit(
            imeCounter = 4,
            fieldCounter = 9,
            text = secretQuery,
            start = 0,
            end = 5,
            insert = 1,
        )
        val batchFields = ProtoWire.parseFields(batchBytes)
        val inner = ProtoWire.parseFields(batchFields.firstBytes(21)!!)
        assertEquals(4L, inner.firstVarint(1))
        assertEquals(9L, inner.firstVarint(2))
        val editInfo = ProtoWire.parseFields(inner.firstBytes(3)!!)
        assertEquals(1L, editInfo.firstVarint(1))
        val imeObject = ProtoWire.parseFields(editInfo.firstBytes(2)!!)
        assertEquals(0L, imeObject.firstVarint(1))
        assertEquals(5L, imeObject.firstVarint(2))
        assertEquals(secretQuery, imeObject.firstString(3))

        // RemoteImeKeyInject: retains counters & length ONLY, never raw text.
        val imeInjectBytes = ProtoWire.encodeMessage { out ->
            ProtoWire.writeMessageField(
                out,
                20,
                ProtoWire.encodeMessage { msg ->
                    ProtoWire.writeMessageField(
                        msg,
                        1,
                        ProtoWire.encodeMessage { app ->
                            ProtoWire.writeVarintField(app, 1, 7)
                            ProtoWire.writeStringField(app, 12, "com.google.android.youtube.tv")
                        },
                    )
                    ProtoWire.writeMessageField(
                        msg,
                        2,
                        ProtoWire.encodeMessage { status ->
                            ProtoWire.writeVarintField(status, 1, 11)
                            ProtoWire.writeStringField(status, 2, secretQuery)
                            ProtoWire.writeVarintField(status, 3, 2)
                            ProtoWire.writeVarintField(status, 4, 2)
                        },
                    )
                },
            )
        }
        val parsedInject = AndroidTvProtocol.parseRemoteMessage(imeInjectBytes)
            as ParsedRemoteMessage.RemoteImeKeyInject
        assertEquals(7, parsedInject.imeCounter)
        assertEquals("com.google.android.youtube.tv", parsedInject.appPackage)
        assertEquals(11, parsedInject.fieldCounter)
        assertEquals(secretQuery.length, parsedInject.fieldValueLength)
        assertFalse(parsedInject.toString().contains(secretQuery))

        // RemoteImeShowRequest
        val showBytes = ProtoWire.encodeMessage { out ->
            ProtoWire.writeMessageField(
                out,
                22,
                ProtoWire.encodeMessage { msg ->
                    ProtoWire.writeMessageField(
                        msg,
                        2,
                        ProtoWire.encodeMessage { status ->
                            ProtoWire.writeVarintField(status, 1, 12)
                            ProtoWire.writeStringField(status, 2, secretQuery)
                        },
                    )
                },
            )
        }
        val parsedShow = AndroidTvProtocol.parseRemoteMessage(showBytes)
            as ParsedRemoteMessage.RemoteImeShowRequest
        assertEquals(12, parsedShow.fieldCounter)
        assertEquals(secretQuery.length, parsedShow.fieldValueLength)
        assertFalse(parsedShow.toString().contains(secretQuery))
    }

    @Test
    fun certificateSha256HexMatchesStandardDigest() {
        val sampleDer = byteArrayOf(0x30, 0x03, 0x02, 0x01, 0x01)
        val expected = MessageDigest.getInstance("SHA-256")
            .digest(sampleDer)
            .joinToString("") { "%02x".format(it) }
        val actual = AndroidTvProtocol.certificateSha256Hex(sampleDer)
        assertEquals(64, actual.length)
        assertEquals(expected, actual)
    }

    @Test
    fun parseAddressHintHandlesIpv4HostnamePortAndIpv6() {
        assertEquals(
            AndroidTvController.ParsedEndpoint("192.168.1.50", 6466),
            AndroidTvController.parseAddressHint("192.168.1.50"),
        )
        assertEquals(
            AndroidTvController.ParsedEndpoint("192.168.1.50", 6499),
            AndroidTvController.parseAddressHint("192.168.1.50:6499"),
        )
        assertEquals(
            AndroidTvController.ParsedEndpoint("living-room.local", 6466),
            AndroidTvController.parseAddressHint(" living-room.local "),
        )
        assertEquals(
            AndroidTvController.ParsedEndpoint("fe80::1", 6466),
            AndroidTvController.parseAddressHint("[fe80::1]"),
        )
        assertEquals(
            AndroidTvController.ParsedEndpoint("fe80::1", 7000),
            AndroidTvController.parseAddressHint("[fe80::1]:7000"),
        )
        assertNull(AndroidTvController.parseAddressHint(""))
        assertNull(AndroidTvController.parseAddressHint("192.168.1.50:0"))
        assertNull(AndroidTvController.parseAddressHint("192.168.1.50:99999"))
        assertNull(AndroidTvController.parseAddressHint(":6466"))
        assertNull(AndroidTvController.parseAddressHint("[fe80::1"))
    }

    @Test
    fun trustManagerPinsMatchingCertAndRejectsMismatch() {
        val goodCert = StubX509Certificate(byteArrayOf(1, 2, 3, 4))
        val impostorCert = StubX509Certificate(byteArrayOf(9, 8, 7, 6))
        val goodPin = AndroidTvProtocol.certificateSha256Hex(goodCert.encoded)

        // Pairing mode captures leaf certificate without rejecting self-signed cert.
        var captured: X509Certificate? = null
        val factory = AndroidTvTlsFactory(NoOpDeviceKeyStore())
        val pairingTm = factory.buildTrustManager(
            expectedFingerprint = null,
            onServerCertificate = { captured = it },
        )
        pairingTm.checkServerTrusted(arrayOf(goodCert), "RSA")
        assertNotNull(captured)
        assertArrayEquals(goodCert.encoded, captured!!.encoded)

        // Pinned mode accepts matching certificate.
        val pinnedTm = factory.buildTrustManager(
            expectedFingerprint = goodPin,
            onServerCertificate = null,
        )
        pinnedTm.checkServerTrusted(arrayOf(goodCert), "RSA")

        // Pinned mode rejects impostor certificate.
        val mismatch = runCatching {
            pinnedTm.checkServerTrusted(arrayOf(impostorCert), "RSA")
        }
        assertTrue(mismatch.exceptionOrNull() is TvCertificatePinMismatchException)

        // Pinned mode rejects empty chain.
        val emptyChain = runCatching {
            pinnedTm.checkServerTrusted(emptyArray(), "RSA")
        }
        assertTrue(emptyChain.exceptionOrNull() is CertificateException)

        // Invalid pin format fails closed.
        val badPin = runCatching {
            factory.buildTrustManager(expectedFingerprint = "not-a-sha256", onServerCertificate = null)
        }
        assertTrue(badPin.exceptionOrNull() is TvCertificatePinMismatchException)
    }

    private class NoOpDeviceKeyStore : com.pocketpilot.core.data.security.DeviceKeyStore {
        override fun hasKey(alias: String): Boolean = false
        override fun deleteKey(alias: String) = Unit
        override fun getOrCreateClientCertificate(alias: String, commonName: String): X509Certificate? = null
        override fun loadKeyStore() = null
        override fun savePinnedServerFingerprint(deviceId: String, sha256Hex: String) = Unit
        override fun getPinnedServerFingerprint(deviceId: String): String? = null
        override fun removePinnedServerFingerprint(deviceId: String) = Unit
    }

    private class StubX509Certificate(private val derBytes: ByteArray) : X509Certificate() {
        override fun getEncoded(): ByteArray = derBytes
        override fun verify(key: PublicKey?) = Unit
        override fun verify(key: PublicKey?, sigProvider: String?) = Unit
        override fun toString(): String = "StubX509Certificate"
        override fun getPublicKey(): PublicKey = throw UnsupportedOperationException()
        override fun hasUnsupportedCriticalExtension(): Boolean = false
        override fun getCriticalExtensionOIDs(): MutableSet<String>? = null
        override fun getNonCriticalExtensionOIDs(): MutableSet<String>? = null
        override fun getExtensionValue(oid: String?): ByteArray? = null
        override fun checkValidity() = Unit
        override fun checkValidity(date: Date?) = Unit
        override fun getVersion(): Int = 3
        override fun getSerialNumber(): BigInteger = BigInteger.ONE
        override fun getIssuerDN(): Principal = X500Principal("CN=Test")
        override fun getSubjectDN(): Principal = X500Principal("CN=Test")
        override fun getNotBefore(): Date = Date(0)
        override fun getNotAfter(): Date = Date(Long.MAX_VALUE)
        override fun getTBSCertificate(): ByteArray = derBytes
        override fun getSignature(): ByteArray = ByteArray(0)
        override fun getSigAlgName(): String = "SHA256withRSA"
        override fun getSigAlgOID(): String = "1.2.840.113549.1.1.11"
        override fun getSigAlgParams(): ByteArray? = null
        override fun getIssuerUniqueID(): BooleanArray? = null
        override fun getSubjectUniqueID(): BooleanArray? = null
        override fun getKeyUsage(): BooleanArray? = null
        override fun getBasicConstraints(): Int = -1
    }
}
