package com.pocketpilot.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.pocketpilot.core.data.model.ThemeMode
import java.io.IOException
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Parses a persisted theme string into a [ThemeMode].
 *
 * Uses strict matching against [ThemeMode.name] and safely falls back to
 * [ThemeMode.DARK] for null, blank, or unrecognized values (dark-first PRD default).
 */
fun parseThemeMode(raw: String?): ThemeMode {
    if (raw.isNullOrBlank()) return ThemeMode.DARK
    return ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.DARK
}

@Singleton
class DataStoreSettingsRepository @Inject constructor(
    @Named("settings") private val dataStore: DataStore<Preferences>,
) : SettingsRepository {

    override val themeMode: Flow<ThemeMode> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            parseThemeMode(preferences[KEY_THEME_MODE])
        }
        .distinctUntilChanged()

    override suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { preferences ->
            preferences[KEY_THEME_MODE] = mode.name
        }
    }

    companion object {
        const val DATASTORE_NAME: String = "pocketpilot_settings"
        internal val KEY_THEME_MODE: Preferences.Key<String> = stringPreferencesKey("theme_mode")
    }
}
