package com.pocketpilot.core.tv.protocol

import com.pocketpilot.core.tv.TvKey
import java.math.BigInteger
import java.security.MessageDigest

/**
 * Pure-Kotlin Android TV Remote protocol v2 constants, Polo pairing secret math,
 * protobuf message builders/parsers, and certificate fingerprint helper.
 *
 * Security invariants:
 * - Never logs or includes pairing codes, secrets, or typed text in exception messages or `toString()`.
 * - Uses strict SHA-256 verification with constant-time comparison for check byte and fingerprints.
 */
object AndroidTvProtocol {
    const val PAIRING_PORT = 6467
    const val REMOTE_PORT = 6466
    const val NSD_SERVICE_TYPE = "_androidtvremote2._tcp."

    const val PROTOCOL_VERSION = 2
    const val STATUS_OK = 200
    const val STATUS_ERROR = 400
    const val STATUS_BAD_CONFIGURATION = 401
    const val STATUS_BAD_SECRET = 402

    const val CLIENT_ROLE_INPUT = 1
    const val ENCODING_HEXADECIMAL = 3
    const val ENCODING_SYMBOL_LENGTH = 6

    /** Standard Android TV Remote v2 feature bitmask: ping + key + IME + power + volume. */
    const val REMOTE_FEATURES = 622

    const val DIRECTION_START_LONG = 1
    const val DIRECTION_END_LONG = 2
    const val DIRECTION_SHORT = 3

    const val DEFAULT_SERVICE_NAME = "atvremote"
    const val DEFAULT_CLIENT_NAME = "PocketPilot"
    const val DEFAULT_PACKAGE_NAME = "com.pocketpilot"
    const val DEFAULT_APP_VERSION = "1.0.0"
    const val DEFAULT_VENDOR = "PocketPilot"
    const val DEFAULT_MODEL = "Android Phone"

    // Outer PairingMessage field numbers (pairingmessage.proto)
    const val FIELD_PAIRING_PROTOCOL_VERSION = 1
    const val FIELD_PAIRING_STATUS = 2
    const val FIELD_PAIRING_REQUEST = 10
    const val FIELD_PAIRING_REQUEST_ACK = 11
    const val FIELD_PAIRING_OPTION = 20
    const val FIELD_PAIRING_CONFIGURATION = 30
    const val FIELD_PAIRING_CONFIGURATION_ACK = 31
    const val FIELD_PAIRING_SECRET = 40
    const val FIELD_PAIRING_SECRET_ACK = 41

    // RemoteMessage field numbers (remotemessage.proto)
    const val FIELD_REMOTE_CONFIGURE = 1
    const val FIELD_REMOTE_SET_ACTIVE = 2
    const val FIELD_REMOTE_ERROR = 3
    const val FIELD_REMOTE_PING_REQUEST = 8
    const val FIELD_REMOTE_PING_RESPONSE = 9
    const val FIELD_REMOTE_KEY_INJECT = 10
    const val FIELD_REMOTE_IME_KEY_INJECT = 20
    const val FIELD_REMOTE_IME_BATCH_EDIT = 21
    const val FIELD_REMOTE_IME_SHOW_REQUEST = 22
    const val FIELD_REMOTE_START = 40
    const val FIELD_REMOTE_SET_VOLUME_LEVEL = 50

    /**
     * Verified Android `KeyEvent.java` keycodes mapped from [TvKey].
     */
    val KEYCODE: Map<TvKey, Int> = mapOf(
        TvKey.UP to 19,
        TvKey.DOWN to 20,
        TvKey.LEFT to 21,
        TvKey.RIGHT to 22,
        TvKey.OK to 23,
        TvKey.BACK to 4,
        TvKey.HOME to 3,
        TvKey.VOLUME_UP to 24,
        TvKey.VOLUME_DOWN to 25,
        TvKey.MUTE to 164,
        TvKey.POWER to 26,
        TvKey.ENTER to 66,
        TvKey.BACKSPACE to 67,
    )

    fun keyCodeFor(key: TvKey): Int =
        KEYCODE[key] ?: error("Missing Android keycode mapping for $key")

    /**
     * Computes lowercase 64-character SHA-256 hex fingerprint of raw DER certificate bytes.
     */
    fun certificateSha256Hex(certBytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(certBytes)
        return digest.toHexLower()
    }

    // ---- PairingMessage builders ----

    fun buildPairingRequest(
        clientName: String = DEFAULT_CLIENT_NAME,
        serviceName: String = DEFAULT_SERVICE_NAME,
    ): ByteArray {
        val inner = ProtoWire.encodeMessage { out ->
            ProtoWire.writeStringField(out, 1, serviceName)
            ProtoWire.writeStringField(out, 2, clientName)
        }
        return wrapPairingMessage(FIELD_PAIRING_REQUEST, inner)
    }

    fun buildPairingOption(): ByteArray {
        val encoding = buildHexEncoding()
        val inner = ProtoWire.encodeMessage { out ->
            // Field 1: input_encodings (repeated)
            ProtoWire.writeMessageField(out, 1, encoding)
            // Field 3: preferred_role = ROLE_TYPE_INPUT (1)
            ProtoWire.writeVarintField(out, 3, CLIENT_ROLE_INPUT)
        }
        return wrapPairingMessage(FIELD_PAIRING_OPTION, inner)
    }

    fun buildPairingConfiguration(): ByteArray {
        val encoding = buildHexEncoding()
        val inner = ProtoWire.encodeMessage { out ->
            // Field 1: encoding
            ProtoWire.writeMessageField(out, 1, encoding)
            // Field 2: client_role = ROLE_TYPE_INPUT (1)
            ProtoWire.writeVarintField(out, 2, CLIENT_ROLE_INPUT)
        }
        return wrapPairingMessage(FIELD_PAIRING_CONFIGURATION, inner)
    }

    fun buildPairingSecret(secret: ByteArray): ByteArray {
        val inner = ProtoWire.encodeMessage { out ->
            ProtoWire.writeBytesField(out, 1, secret)
        }
        return wrapPairingMessage(FIELD_PAIRING_SECRET, inner)
    }

    private fun buildHexEncoding(): ByteArray = ProtoWire.encodeMessage { out ->
        ProtoWire.writeVarintField(out, 1, ENCODING_HEXADECIMAL)
        ProtoWire.writeVarintField(out, 2, ENCODING_SYMBOL_LENGTH)
    }

    private fun wrapPairingMessage(payloadFieldNumber: Int, payload: ByteArray): ByteArray =
        ProtoWire.encodeMessage { out ->
            ProtoWire.writeVarintField(out, FIELD_PAIRING_PROTOCOL_VERSION, PROTOCOL_VERSION)
            ProtoWire.writeVarintField(out, FIELD_PAIRING_STATUS, STATUS_OK)
            ProtoWire.writeMessageField(out, payloadFieldNumber, payload)
        }

    // ---- PairingMessage parser ----

    fun parsePairingMessage(bytes: ByteArray): ParsedPairingMessage {
        val fields = ProtoWire.parseFields(bytes)
        val status = fields.firstVarint(FIELD_PAIRING_STATUS)?.toInt() ?: STATUS_OK

        fields.firstBytes(FIELD_PAIRING_REQUEST_ACK)?.let { ackBytes ->
            val ackFields = ProtoWire.parseFields(ackBytes)
            return ParsedPairingMessage.PairingRequestAck(
                status = status,
                serverName = ackFields.firstString(1),
            )
        }

        fields.firstBytes(FIELD_PAIRING_OPTION)?.let { optBytes ->
            val optFields = ProtoWire.parseFields(optBytes)
            return ParsedPairingMessage.PairingOption(
                status = status,
                preferredRole = optFields.firstVarint(3)?.toInt() ?: 0,
            )
        }

        if (fields.any { it.fieldNumber == FIELD_PAIRING_CONFIGURATION_ACK }) {
            return ParsedPairingMessage.PairingConfigurationAck(status = status)
        }

        fields.firstBytes(FIELD_PAIRING_SECRET_ACK)?.let { secretAckBytes ->
            val secretAckFields = ProtoWire.parseFields(secretAckBytes)
            return ParsedPairingMessage.PairingSecretAck(
                status = status,
                secret = secretAckFields.firstBytes(1),
            )
        }

        if (status != STATUS_OK) {
            return ParsedPairingMessage.Error(status = status)
        }

        return ParsedPairingMessage.Unknown(
            status = status,
            fieldNumbers = fields.map { it.fieldNumber },
        )
    }

    // ---- RemoteMessage builders ----

    fun buildRemoteConfigure(
        features: Int = REMOTE_FEATURES,
        model: String = DEFAULT_MODEL,
        vendor: String = DEFAULT_VENDOR,
        packageName: String = DEFAULT_PACKAGE_NAME,
        appVersion: String = DEFAULT_APP_VERSION,
    ): ByteArray {
        val deviceInfo = ProtoWire.encodeMessage { out ->
            ProtoWire.writeStringField(out, 1, model)
            ProtoWire.writeStringField(out, 2, vendor)
            ProtoWire.writeVarintField(out, 3, 1)
            ProtoWire.writeStringField(out, 4, "1")
            ProtoWire.writeStringField(out, 5, packageName)
            ProtoWire.writeStringField(out, 6, appVersion)
        }
        val configure = ProtoWire.encodeMessage { out ->
            ProtoWire.writeVarintField(out, 1, features)
            ProtoWire.writeMessageField(out, 2, deviceInfo)
        }
        return ProtoWire.encodeMessage { out ->
            ProtoWire.writeMessageField(out, FIELD_REMOTE_CONFIGURE, configure)
        }
    }

    fun buildRemoteSetActive(active: Int = REMOTE_FEATURES): ByteArray {
        val setActive = ProtoWire.encodeMessage { out ->
            ProtoWire.writeVarintField(out, 1, active)
        }
        return ProtoWire.encodeMessage { out ->
            ProtoWire.writeMessageField(out, FIELD_REMOTE_SET_ACTIVE, setActive)
        }
    }

    fun buildRemotePingResponse(val1: Int): ByteArray {
        val pingResponse = ProtoWire.encodeMessage { out ->
            ProtoWire.writeVarintField(out, 1, val1)
        }
        return ProtoWire.encodeMessage { out ->
            ProtoWire.writeMessageField(out, FIELD_REMOTE_PING_RESPONSE, pingResponse)
        }
    }

    fun buildRemoteKeyInject(
        keyCode: Int,
        direction: Int = DIRECTION_SHORT,
    ): ByteArray {
        val keyInject = ProtoWire.encodeMessage { out ->
            ProtoWire.writeVarintField(out, 1, keyCode)
            ProtoWire.writeVarintField(out, 2, direction)
        }
        return ProtoWire.encodeMessage { out ->
            ProtoWire.writeMessageField(out, FIELD_REMOTE_KEY_INJECT, keyInject)
        }
    }

    fun buildRemoteKeyInject(
        key: TvKey,
        direction: Int = DIRECTION_SHORT,
    ): ByteArray = buildRemoteKeyInject(keyCode = keyCodeFor(key), direction = direction)

    /**
     * Builds a `RemoteImeBatchEdit` replacing `[start, end)` of the active TV text field with [text].
     * Never logs [text].
     */
    fun buildRemoteImeBatchEdit(
        imeCounter: Int,
        fieldCounter: Int,
        text: String,
        start: Int = 0,
        end: Int = 0,
        insert: Int = 1,
    ): ByteArray {
        val imeObject = ProtoWire.encodeMessage { out ->
            ProtoWire.writeVarintField(out, 1, start)
            ProtoWire.writeVarintField(out, 2, end)
            ProtoWire.writeStringField(out, 3, text)
        }
        val editInfo = ProtoWire.encodeMessage { out ->
            ProtoWire.writeVarintField(out, 1, insert)
            ProtoWire.writeMessageField(out, 2, imeObject)
        }
        val batchEdit = ProtoWire.encodeMessage { out ->
            ProtoWire.writeVarintField(out, 1, imeCounter)
            ProtoWire.writeVarintField(out, 2, fieldCounter)
            ProtoWire.writeMessageField(out, 3, editInfo)
        }
        return ProtoWire.encodeMessage { out ->
            ProtoWire.writeMessageField(out, FIELD_REMOTE_IME_BATCH_EDIT, batchEdit)
        }
    }

    // ---- RemoteMessage parser ----

    fun parseRemoteMessage(bytes: ByteArray): ParsedRemoteMessage {
        val fields = ProtoWire.parseFields(bytes)

        fields.firstBytes(FIELD_REMOTE_CONFIGURE)?.let { cfgBytes ->
            val cfgFields = ProtoWire.parseFields(cfgBytes)
            val deviceInfoFields = cfgFields.firstBytes(2)?.let(ProtoWire::parseFields).orEmpty()
            return ParsedRemoteMessage.RemoteConfigure(
                code1 = cfgFields.firstVarint(1)?.toInt() ?: 0,
                serverModel = deviceInfoFields.firstString(1),
                serverVendor = deviceInfoFields.firstString(2),
                packageName = deviceInfoFields.firstString(5),
                appVersion = deviceInfoFields.firstString(6),
            )
        }

        fields.firstBytes(FIELD_REMOTE_SET_ACTIVE)?.let { activeBytes ->
            val activeFields = ProtoWire.parseFields(activeBytes)
            return ParsedRemoteMessage.RemoteSetActive(
                active = activeFields.firstVarint(1)?.toInt() ?: 0,
            )
        }

        fields.firstBytes(FIELD_REMOTE_ERROR)?.let { errBytes ->
            val errFields = ProtoWire.parseFields(errBytes)
            return ParsedRemoteMessage.RemoteError(
                value = (errFields.firstVarint(1) ?: 0L) != 0L,
            )
        }

        fields.firstBytes(FIELD_REMOTE_PING_REQUEST)?.let { pingBytes ->
            val pingFields = ProtoWire.parseFields(pingBytes)
            return ParsedRemoteMessage.RemotePingRequest(
                val1 = pingFields.firstVarint(1)?.toInt() ?: 0,
                val2 = pingFields.firstVarint(2)?.toInt() ?: 0,
            )
        }

        fields.firstBytes(FIELD_REMOTE_IME_KEY_INJECT)?.let { imeBytes ->
            val imeFields = ProtoWire.parseFields(imeBytes)
            val appInfoFields = imeFields.firstBytes(1)?.let(ProtoWire::parseFields).orEmpty()
            val textStatusFields = imeFields.firstBytes(2)?.let(ProtoWire::parseFields).orEmpty()
            return ParsedRemoteMessage.RemoteImeKeyInject(
                imeCounter = appInfoFields.firstVarint(1)?.toInt(),
                appPackage = appInfoFields.firstString(12),
                fieldCounter = textStatusFields.firstVarint(1)?.toInt(),
                // Privacy invariant: track only length, never retain typed/field text content.
                fieldValueLength = textStatusFields.firstString(2)?.length ?: 0,
                selectionStart = textStatusFields.firstVarint(3)?.toInt(),
                selectionEnd = textStatusFields.firstVarint(4)?.toInt(),
            )
        }

        fields.firstBytes(FIELD_REMOTE_IME_SHOW_REQUEST)?.let { showBytes ->
            val showFields = ProtoWire.parseFields(showBytes)
            val textStatusFields = showFields.firstBytes(2)?.let(ProtoWire::parseFields).orEmpty()
            return ParsedRemoteMessage.RemoteImeShowRequest(
                fieldCounter = textStatusFields.firstVarint(1)?.toInt(),
                fieldValueLength = textStatusFields.firstString(2)?.length ?: 0,
                selectionStart = textStatusFields.firstVarint(3)?.toInt(),
                selectionEnd = textStatusFields.firstVarint(4)?.toInt(),
            )
        }

        fields.firstBytes(FIELD_REMOTE_START)?.let { startBytes ->
            val startFields = ProtoWire.parseFields(startBytes)
            return ParsedRemoteMessage.RemoteStart(
                started = (startFields.firstVarint(1) ?: 0L) != 0L,
            )
        }

        fields.firstBytes(FIELD_REMOTE_SET_VOLUME_LEVEL)?.let { volBytes ->
            val volFields = ProtoWire.parseFields(volBytes)
            return ParsedRemoteMessage.RemoteSetVolumeLevel(
                playerModel = volFields.firstString(3),
                volumeMax = volFields.firstVarint(6)?.toInt() ?: 0,
                volumeLevel = volFields.firstVarint(7)?.toInt() ?: 0,
                isMuted = (volFields.firstVarint(8) ?: 0L) != 0L,
            )
        }

        return ParsedRemoteMessage.Unknown(fields.map { it.fieldNumber })
    }
}

/**
 * Polo pairing secret computation and verification (SHA-256 over RSA parameters + nonce bytes).
 */
object PairingSecret {
    private const val EXPECTED_CODE_LENGTH = AndroidTvProtocol.ENCODING_SYMBOL_LENGTH
    const val INVALID_CODE_FORMAT_MESSAGE =
        "Enter the 6-character pairing code shown on your TV (letters A–F and numbers 0–9)."
    const val CODE_MISMATCH_MESSAGE =
        "That pairing code doesn't match what the TV expects. Check the 6 characters on your TV and try again."

    /**
     * Strips leading sign-padding zero bytes from [BigInteger.toByteArray] while keeping at least 1 byte.
     */
    fun stripLeadingZero(bytes: ByteArray): ByteArray {
        var start = 0
        while (start < bytes.size - 1 && bytes[start] == 0.toByte()) {
            start++
        }
        return if (start == 0) bytes else bytes.copyOfRange(start, bytes.size)
    }

    /**
     * Computes `SHA-256(cMod || cExp || sMod || sExp || codeBytes[1..2])` and checks
     * `hash[0] == codeBytes[0]` before returning the 32-byte secret.
     *
     * Never includes [hexCode] in error messages.
     */
    fun computeSecret(
        clientModulus: BigInteger,
        clientExponent: BigInteger,
        serverModulus: BigInteger,
        serverExponent: BigInteger,
        hexCode: String,
    ): Result<ByteArray> {
        val codeBytes = parseHexCode(hexCode)
            ?: return Result.failure(IllegalArgumentException(INVALID_CODE_FORMAT_MESSAGE))

        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(stripLeadingZero(clientModulus.toByteArray()))
        digest.update(stripLeadingZero(clientExponent.toByteArray()))
        digest.update(stripLeadingZero(serverModulus.toByteArray()))
        digest.update(stripLeadingZero(serverExponent.toByteArray()))
        digest.update(codeBytes, 1, 2)
        val hash = digest.digest()

        if (!MessageDigest.isEqual(byteArrayOf(hash[0]), byteArrayOf(codeBytes[0]))) {
            return Result.failure(IllegalArgumentException(CODE_MISMATCH_MESSAGE))
        }
        return Result.success(hash)
    }

    private fun parseHexCode(hexCode: String): ByteArray? {
        if (hexCode.length != EXPECTED_CODE_LENGTH) return null
        val out = ByteArray(EXPECTED_CODE_LENGTH / 2)
        for (i in out.indices) {
            val hi = hexDigit(hexCode[i * 2]) ?: return null
            val lo = hexDigit(hexCode[i * 2 + 1]) ?: return null
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    private fun hexDigit(c: Char): Int? = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> null
    }
}

sealed interface ParsedPairingMessage {
    val status: Int

    data class PairingRequestAck(
        override val status: Int,
        val serverName: String?,
    ) : ParsedPairingMessage

    data class PairingOption(
        override val status: Int,
        val preferredRole: Int,
    ) : ParsedPairingMessage

    data class PairingConfigurationAck(
        override val status: Int,
    ) : ParsedPairingMessage

    class PairingSecretAck(
        override val status: Int,
        val secret: ByteArray?,
    ) : ParsedPairingMessage {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is PairingSecretAck) return false
            if (status != other.status) return false
            return when {
                secret == null && other.secret == null -> true
                secret != null && other.secret != null -> MessageDigest.isEqual(secret, other.secret)
                else -> false
            }
        }

        override fun hashCode(): Int {
            var result = status
            result = 31 * result + (secret?.contentHashCode() ?: 0)
            return result
        }

        override fun toString(): String =
            "PairingSecretAck(status=$status, hasSecret=${secret != null})"
    }

    data class Error(override val status: Int) : ParsedPairingMessage

    data class Unknown(
        override val status: Int,
        val fieldNumbers: List<Int>,
    ) : ParsedPairingMessage
}

sealed interface ParsedRemoteMessage {
    data class RemoteConfigure(
        val code1: Int,
        val serverModel: String?,
        val serverVendor: String?,
        val packageName: String?,
        val appVersion: String?,
    ) : ParsedRemoteMessage

    data class RemoteSetActive(val active: Int) : ParsedRemoteMessage

    data class RemoteError(val value: Boolean) : ParsedRemoteMessage

    data class RemotePingRequest(val val1: Int, val val2: Int) : ParsedRemoteMessage

    data class RemoteImeKeyInject(
        val imeCounter: Int?,
        val appPackage: String?,
        val fieldCounter: Int?,
        val fieldValueLength: Int,
        val selectionStart: Int?,
        val selectionEnd: Int?,
    ) : ParsedRemoteMessage

    data class RemoteImeShowRequest(
        val fieldCounter: Int?,
        val fieldValueLength: Int,
        val selectionStart: Int?,
        val selectionEnd: Int?,
    ) : ParsedRemoteMessage

    data class RemoteStart(val started: Boolean) : ParsedRemoteMessage

    data class RemoteSetVolumeLevel(
        val playerModel: String?,
        val volumeMax: Int,
        val volumeLevel: Int,
        val isMuted: Boolean,
    ) : ParsedRemoteMessage

    data class Unknown(val fieldNumbers: List<Int>) : ParsedRemoteMessage
}

private fun ByteArray.toHexLower(): String {
    val hexChars = "0123456789abcdef"
    val out = CharArray(size * 2)
    for (i in indices) {
        val v = this[i].toInt() and 0xFF
        out[i * 2] = hexChars[v ushr 4]
        out[i * 2 + 1] = hexChars[v and 0x0F]
    }
    return String(out)
}
