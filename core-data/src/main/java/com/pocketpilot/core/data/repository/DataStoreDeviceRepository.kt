package com.pocketpilot.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.pocketpilot.core.data.model.DeviceType
import com.pocketpilot.core.data.model.SavedDevice
import java.io.IOException
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Pure Kotlin, delimiter-safe serializer for non-secret [SavedDevice] metadata.
 *
 * Format:
 * - Empty list encodes to `""`.
 * - Non-empty list starts with version line `v1`, followed by one record per line.
 * - Each record has 4 `|`-separated escaped fields: `id|name|type|addressHint`.
 * - Escaping is bijective for `\`, `|`, `\n`, and `\r`.
 * - Corrupt or unrecognized individual records are skipped safely; unknown versions
 *   decode to an empty list rather than throwing.
 */
object DeviceCodec {
    private const val FORMAT_VERSION = "v1"
    private const val RECORD_SEPARATOR = '\n'
    private const val FIELD_SEPARATOR = '|'
    private const val ESCAPE_CHAR = '\\'
    private const val FIELD_COUNT = 4

    fun encode(devices: List<SavedDevice>): String {
        if (devices.isEmpty()) return ""
        return buildString {
            append(FORMAT_VERSION)
            for (device in devices) {
                append(RECORD_SEPARATOR)
                append(encodeField(device.id))
                append(FIELD_SEPARATOR)
                append(encodeField(device.name))
                append(FIELD_SEPARATOR)
                append(encodeField(device.type.name))
                append(FIELD_SEPARATOR)
                append(encodeField(device.addressHint))
            }
        }
    }

    fun decode(raw: String?): List<SavedDevice> {
        if (raw.isNullOrBlank()) return emptyList()
        val lines = raw.split(RECORD_SEPARATOR)
        if (lines.firstOrNull() != FORMAT_VERSION) return emptyList()

        val result = ArrayList<SavedDevice>(lines.size - 1)
        for (i in 1 until lines.size) {
            val line = lines[i]
            if (line.isEmpty()) continue
            val device = decodeRecord(line) ?: continue
            result.add(device)
        }
        return result
    }

    private fun decodeRecord(line: String): SavedDevice? {
        val rawFields = splitEscapedFields(line) ?: return null
        if (rawFields.size != FIELD_COUNT) return null

        val id = decodeField(rawFields[0]) ?: return null
        val name = decodeField(rawFields[1]) ?: return null
        val rawType = decodeField(rawFields[2]) ?: return null
        val addressHint = decodeField(rawFields[3]) ?: return null

        if (id.isBlank() || name.isBlank()) return null
        val type = DeviceType.entries.firstOrNull { it.name == rawType } ?: return null

        return SavedDevice(
            id = id,
            name = name,
            type = type,
            addressHint = addressHint,
        )
    }

    private fun encodeField(value: String): String = buildString(value.length) {
        for (ch in value) {
            when (ch) {
                ESCAPE_CHAR -> append("\\\\")
                FIELD_SEPARATOR -> append("\\|")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                else -> append(ch)
            }
        }
    }

    private fun splitEscapedFields(line: String): List<String>? {
        val fields = ArrayList<String>(FIELD_COUNT)
        val current = StringBuilder()
        var escaped = false

        for (ch in line) {
            if (escaped) {
                current.append(ch)
                escaped = false
            } else {
                when (ch) {
                    ESCAPE_CHAR -> {
                        current.append(ch)
                        escaped = true
                    }
                    FIELD_SEPARATOR -> {
                        fields.add(current.toString())
                        current.setLength(0)
                    }
                    else -> current.append(ch)
                }
            }
        }
        if (escaped) return null
        fields.add(current.toString())
        return fields
    }

    private fun decodeField(encoded: String): String? {
        val out = StringBuilder(encoded.length)
        var i = 0
        while (i < encoded.length) {
            val ch = encoded[i]
            if (ch == ESCAPE_CHAR) {
                if (i + 1 >= encoded.length) return null
                when (encoded[i + 1]) {
                    ESCAPE_CHAR -> out.append(ESCAPE_CHAR)
                    FIELD_SEPARATOR -> out.append(FIELD_SEPARATOR)
                    'n' -> out.append('\n')
                    'r' -> out.append('\r')
                    else -> return null
                }
                i += 2
            } else {
                out.append(ch)
                i += 1
            }
        }
        return out.toString()
    }
}

@Singleton
class DataStoreDeviceRepository @Inject constructor(
    @Named("devices") private val dataStore: DataStore<Preferences>,
) : DeviceRepository {

    override val savedDevices: Flow<List<SavedDevice>> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            DeviceCodec.decode(preferences[KEY_SAVED_DEVICES])
        }
        .distinctUntilChanged()

    override suspend fun save(device: SavedDevice) {
        require(device.id.isNotBlank()) { "Device id must not be blank" }
        require(device.name.isNotBlank()) { "Device name must not be blank" }
        dataStore.edit { preferences ->
            val current = DeviceCodec.decode(preferences[KEY_SAVED_DEVICES])
            val index = current.indexOfFirst { it.id == device.id }
            val updated = if (index >= 0) {
                current.toMutableList().apply { set(index, device) }
            } else {
                current + device
            }
            preferences[KEY_SAVED_DEVICES] = DeviceCodec.encode(updated)
        }
    }

    override suspend fun rename(id: String, newName: String) {
        val trimmedName = newName.trim()
        require(trimmedName.isNotEmpty()) { "Device name must not be blank" }
        dataStore.edit { preferences ->
            val current = DeviceCodec.decode(preferences[KEY_SAVED_DEVICES])
            if (current.none { it.id == id }) return@edit
            val updated = current.map { device ->
                if (device.id == id) device.copy(name = trimmedName) else device
            }
            preferences[KEY_SAVED_DEVICES] = DeviceCodec.encode(updated)
        }
    }

    override suspend fun remove(id: String) {
        dataStore.edit { preferences ->
            val current = DeviceCodec.decode(preferences[KEY_SAVED_DEVICES])
            val updated = current.filterNot { it.id == id }
            if (updated.size != current.size) {
                preferences[KEY_SAVED_DEVICES] = DeviceCodec.encode(updated)
            }
        }
    }

    companion object {
        const val DATASTORE_NAME: String = "pocketpilot_devices"
        internal val KEY_SAVED_DEVICES: Preferences.Key<String> =
            stringPreferencesKey("saved_devices_v1")
    }
}
