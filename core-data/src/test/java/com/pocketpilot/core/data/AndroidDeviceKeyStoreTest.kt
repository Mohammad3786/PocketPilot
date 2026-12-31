package com.pocketpilot.core.data

import com.pocketpilot.core.data.security.AndroidDeviceKeyStore
import com.pocketpilot.core.data.security.FingerprintStore
import com.pocketpilot.core.data.security.normalizeSha256Hex
import java.io.IOException
import java.math.BigInteger
import java.security.InvalidAlgorithmParameterException
import java.security.KeyStore
import java.security.KeyStoreException
import java.security.Principal
import java.security.ProviderException
import java.security.PublicKey
import java.security.cert.CertificateExpiredException
import java.security.cert.X509Certificate
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidDeviceKeyStoreTest {

    private class InMemoryFingerprintStore : FingerprintStore {
        val entries = mutableMapOf<String, String>()
        var calls = 0

        override fun save(deviceId: String, normalizedSha256Hex: String) {
            calls++
            entries[deviceId] = normalizedSha256Hex
        }

        override fun get(deviceId: String): String? {
            calls++
            return entries[deviceId]
        }

        override fun remove(deviceId: String) {
            calls++
            entries.remove(deviceId)
        }
    }

    private class StubX509Certificate(
        private val expired: Boolean = false,
    ) : X509Certificate() {
        override fun checkValidity() {
            if (expired) throw CertificateExpiredException("expired")
        }

        override fun checkValidity(date: Date?) {
            if (expired) throw CertificateExpiredException("expired")
        }

        override fun getVersion(): Int = 3
        override fun getSerialNumber(): BigInteger = BigInteger.ONE
        override fun getIssuerDN(): Principal = Principal { "CN=PocketPilot" }
        override fun getSubjectDN(): Principal = Principal { "CN=PocketPilot" }
        override fun getNotBefore(): Date = Date(0L)
        override fun getNotAfter(): Date = Date(if (expired) 1000L else Long.MAX_VALUE / 2)
        override fun getTBSCertificate(): ByteArray = byteArrayOf(1)
        override fun getSignature(): ByteArray = byteArrayOf(2)
        override fun getSigAlgName(): String = "SHA256withRSA"
        override fun getSigAlgOID(): String = "1.2.840.113549.1.1.11"
        override fun getSigAlgParams(): ByteArray? = null
        override fun getIssuerUniqueID(): BooleanArray? = null
        override fun getSubjectUniqueID(): BooleanArray? = null
        override fun getKeyUsage(): BooleanArray? = null
        override fun getBasicConstraints(): Int = -1
        override fun getEncoded(): ByteArray = byteArrayOf(0x30, 0x00)
        override fun verify(key: PublicKey?) = Unit
        override fun verify(key: PublicKey?, sigProvider: String?) = Unit
        override fun toString(): String = "StubX509Certificate(expired=$expired)"
        override fun getPublicKey(): PublicKey = object : PublicKey {
            override fun getAlgorithm(): String = "RSA"
            override fun getFormat(): String = "X.509"
            override fun getEncoded(): ByteArray = byteArrayOf(3)
        }
        override fun hasUnsupportedCriticalExtension(): Boolean = false
        override fun getCriticalExtensionOIDs(): MutableSet<String> = mutableSetOf()
        override fun getNonCriticalExtensionOIDs(): MutableSet<String> = mutableSetOf()
        override fun getExtensionValue(oid: String?): ByteArray? = null
    }

    private fun emptyKeyStore(): KeyStore =
        KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null, null) }

    private fun storeWithCert(alias: String, cert: X509Certificate): KeyStore =
        KeyStore.getInstance("JKS").apply {
            load(null, null)
            setCertificateEntry(alias, cert)
        }

    private val validHex = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"

    @Test
    fun `normalizeSha256Hex accepts valid lowercase hex`() {
        assertEquals(validHex, normalizeSha256Hex(validHex))
    }

    @Test
    fun `normalizeSha256Hex strips colons and whitespace and lowercases`() {
        val formatted = validHex.uppercase().chunked(2).joinToString(":")
        val withWhitespace = "  \n$formatted\t "
        assertEquals(validHex, normalizeSha256Hex(withWhitespace))
    }

    @Test
    fun `normalizeSha256Hex rejects blank wrong length and non-hex strings`() {
        assertNull(normalizeSha256Hex(""))
        assertNull(normalizeSha256Hex("   ::  "))
        assertNull(normalizeSha256Hex(validHex.dropLast(1)))
        assertNull(normalizeSha256Hex(validHex + "a"))
        assertNull(normalizeSha256Hex("g" + validHex.drop(1)))
        assertNull(normalizeSha256Hex(validHex.replace('0', '-')))
    }

    @Test
    fun `blank alias returns false null and safe no-ops without touching provider`() {
        var providerCalls = 0
        var generatorCalls = 0
        val keyStore = AndroidDeviceKeyStore(
            keyStoreProvider = {
                providerCalls++
                emptyKeyStore()
            },
            certificateGenerator = { _, _ ->
                generatorCalls++
                StubX509Certificate()
            },
            fingerprintStore = InMemoryFingerprintStore(),
        )

        assertFalse(keyStore.hasKey(""))
        assertFalse(keyStore.hasKey("   "))
        assertNull(keyStore.getOrCreateClientCertificate(""))
        assertNull(keyStore.getOrCreateClientCertificate("   "))
        keyStore.deleteKey("")
        keyStore.deleteKey("   ")

        assertEquals(0, providerCalls)
        assertEquals(0, generatorCalls)
    }

    @Test
    fun `missing alias returns false and delete is safe no-op`() {
        val backing = emptyKeyStore()
        val keyStore = AndroidDeviceKeyStore(
            keyStoreProvider = { backing },
            certificateGenerator = { _, _ -> null },
            fingerprintStore = InMemoryFingerprintStore(),
        )

        assertFalse(keyStore.hasKey("tv-pairing-missing"))
        keyStore.deleteKey("tv-pairing-missing")
        assertFalse(keyStore.hasKey("tv-pairing-missing"))
    }

    @Test
    fun `loadKeyStore returns store when available and null on error`() {
        val backing = emptyKeyStore()
        val healthy = AndroidDeviceKeyStore(
            keyStoreProvider = { backing },
            certificateGenerator = { _, _ -> null },
            fingerprintStore = InMemoryFingerprintStore(),
        )
        assertSame(backing, healthy.loadKeyStore())

        val failing = AndroidDeviceKeyStore(
            keyStoreProvider = { throw ProviderException("keystore down") },
            certificateGenerator = { _, _ -> null },
            fingerprintStore = InMemoryFingerprintStore(),
        )
        assertNull(failing.loadKeyStore())
    }

    @Test
    fun `getOrCreateClientCertificate generates cert when missing and sanitizes CN`() {
        val generated = StubX509Certificate()
        var capturedAlias: String? = null
        var capturedCn: String? = null
        val keyStore = AndroidDeviceKeyStore(
            keyStoreProvider = { emptyKeyStore() },
            certificateGenerator = { alias, cn ->
                capturedAlias = alias
                capturedCn = cn
                generated
            },
            fingerprintStore = InMemoryFingerprintStore(),
        )

        val cert = keyStore.getOrCreateClientCertificate("pp-client", "Pocket,Pilot\nPhone")
        assertSame(generated, cert)
        assertEquals("pp-client", capturedAlias)
        assertEquals("PocketPilotPhone", capturedCn)

        assertEquals("PocketPilot", AndroidDeviceKeyStore.sanitizeCommonName("  ,,,  "))
    }

    @Test
    fun `getOrCreateClientCertificate reuses valid existing cert without regenerating`() {
        val existing = StubX509Certificate(expired = false)
        val backing = storeWithCert("pp-client", existing)
        var generatorCalls = 0
        val keyStore = AndroidDeviceKeyStore(
            keyStoreProvider = { backing },
            certificateGenerator = { _, _ ->
                generatorCalls++
                StubX509Certificate()
            },
            fingerprintStore = InMemoryFingerprintStore(),
        )

        val cert = keyStore.getOrCreateClientCertificate("pp-client")
        assertSame(existing, cert)
        assertEquals(0, generatorCalls)
    }

    @Test
    fun `getOrCreateClientCertificate deletes expired cert and regenerates`() {
        val expired = StubX509Certificate(expired = true)
        val replacement = StubX509Certificate(expired = false)
        val backing = storeWithCert("pp-client", expired)
        var generatorCalls = 0
        val keyStore = AndroidDeviceKeyStore(
            keyStoreProvider = { backing },
            certificateGenerator = { _, _ ->
                generatorCalls++
                replacement
            },
            fingerprintStore = InMemoryFingerprintStore(),
        )

        val cert = keyStore.getOrCreateClientCertificate("pp-client")
        assertSame(replacement, cert)
        assertEquals(1, generatorCalls)
        assertFalse(backing.containsAlias("pp-client"))
    }

    @Test
    fun `keystore and generator errors fail closed without crashing`() {
        val keyStoreExceptionStore = AndroidDeviceKeyStore(
            keyStoreProvider = { throw KeyStoreException("unavailable") },
            certificateGenerator = { _, _ -> StubX509Certificate() },
            fingerprintStore = InMemoryFingerprintStore(),
        )
        assertFalse(keyStoreExceptionStore.hasKey("tv-1"))
        assertNull(keyStoreExceptionStore.loadKeyStore())
        assertNull(keyStoreExceptionStore.getOrCreateClientCertificate("tv-1"))
        keyStoreExceptionStore.deleteKey("tv-1")

        val ioExceptionStore = AndroidDeviceKeyStore(
            keyStoreProvider = { throw IOException("io failure") },
            certificateGenerator = { _, _ -> StubX509Certificate() },
            fingerprintStore = InMemoryFingerprintStore(),
        )
        assertFalse(ioExceptionStore.hasKey("tv-1"))
        assertNull(ioExceptionStore.getOrCreateClientCertificate("tv-1"))
        ioExceptionStore.deleteKey("tv-1")

        val generatorFailureStore = AndroidDeviceKeyStore(
            keyStoreProvider = { emptyKeyStore() },
            certificateGenerator = { _, _ ->
                throw InvalidAlgorithmParameterException("unsupported spec")
            },
            fingerprintStore = InMemoryFingerprintStore(),
        )
        assertNull(generatorFailureStore.getOrCreateClientCertificate("tv-1"))
    }

    @Test
    fun `pin save get remove round-trip normalizes and rejects invalid values`() {
        val pins = InMemoryFingerprintStore()
        val keyStore = AndroidDeviceKeyStore(
            keyStoreProvider = { emptyKeyStore() },
            certificateGenerator = { _, _ -> null },
            fingerprintStore = pins,
        )

        val colonUppercase = validHex.uppercase().chunked(2).joinToString(":")
        keyStore.savePinnedServerFingerprint("tv-living-room", colonUppercase)
        assertEquals(validHex, keyStore.getPinnedServerFingerprint("tv-living-room"))

        // Invalid hex must not overwrite an existing valid pin.
        keyStore.savePinnedServerFingerprint("tv-living-room", "not-a-sha256")
        assertEquals(validHex, keyStore.getPinnedServerFingerprint("tv-living-room"))

        // Corrupted persisted value must fail closed.
        pins.entries["tv-corrupt"] = "zzzz"
        assertNull(keyStore.getPinnedServerFingerprint("tv-corrupt"))

        keyStore.removePinnedServerFingerprint("tv-living-room")
        assertNull(keyStore.getPinnedServerFingerprint("tv-living-room"))
    }

    @Test
    fun `blank deviceId guards prevent fingerprint store access`() {
        val pins = InMemoryFingerprintStore()
        val keyStore = AndroidDeviceKeyStore(
            keyStoreProvider = { emptyKeyStore() },
            certificateGenerator = { _, _ -> null },
            fingerprintStore = pins,
        )

        keyStore.savePinnedServerFingerprint("", validHex)
        keyStore.savePinnedServerFingerprint("   ", validHex)
        assertNull(keyStore.getPinnedServerFingerprint(""))
        assertNull(keyStore.getPinnedServerFingerprint("   "))
        keyStore.removePinnedServerFingerprint("")
        keyStore.removePinnedServerFingerprint("   ")

        assertEquals(0, pins.calls)
        assertTrue(pins.entries.isEmpty())
    }
}
