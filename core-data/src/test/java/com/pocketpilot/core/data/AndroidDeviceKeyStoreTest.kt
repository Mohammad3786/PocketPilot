package com.pocketpilot.core.data

import com.pocketpilot.core.data.security.AndroidDeviceKeyStore
import java.io.IOException
import java.security.KeyStore
import java.security.KeyStoreException
import org.junit.Assert.assertFalse
import org.junit.Test

class AndroidDeviceKeyStoreTest {

    @Test
    fun `blank alias returns false and delete is safe no-op`() {
        var providerCalls = 0
        val keyStore = AndroidDeviceKeyStore {
            providerCalls++
            KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null, null) }
        }

        assertFalse(keyStore.hasKey(""))
        assertFalse(keyStore.hasKey("   "))
        keyStore.deleteKey("")
        keyStore.deleteKey("   ")

        assert(providerCalls == 0) { "Provider should not be invoked for blank aliases" }
    }

    @Test
    fun `missing alias returns false and delete is safe no-op`() {
        val backing = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null, null) }
        val keyStore = AndroidDeviceKeyStore { backing }

        assertFalse(keyStore.hasKey("tv-pairing-missing"))
        keyStore.deleteKey("tv-pairing-missing")
        assertFalse(keyStore.hasKey("tv-pairing-missing"))
    }

    @Test
    fun `keystore errors fail closed without crashing`() {
        val keyStoreExceptionStore = AndroidDeviceKeyStore {
            throw KeyStoreException("unavailable")
        }
        assertFalse(keyStoreExceptionStore.hasKey("tv-1"))
        keyStoreExceptionStore.deleteKey("tv-1")

        val ioExceptionStore = AndroidDeviceKeyStore {
            throw IOException("io failure")
        }
        assertFalse(ioExceptionStore.hasKey("tv-1"))
        ioExceptionStore.deleteKey("tv-1")
    }
}
