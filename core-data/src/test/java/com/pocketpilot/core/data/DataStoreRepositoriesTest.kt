package com.pocketpilot.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.pocketpilot.core.data.model.DeviceType
import com.pocketpilot.core.data.model.SavedDevice
import com.pocketpilot.core.data.model.ThemeMode
import com.pocketpilot.core.data.repository.DataStoreDeviceRepository
import com.pocketpilot.core.data.repository.DataStoreSettingsRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class DataStoreRepositoriesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun createDataStore(name: String, scope: TestScope): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(
            scope = scope.backgroundScope,
            produceFile = { tempFolder.newFile("$name.preferences_pb") },
        )

    @Test
    fun `settings repository defaults to DARK persists updates and recovers from invalid raw value`() =
        runTest(UnconfinedTestDispatcher()) {
            val dataStore = createDataStore("settings_test", this)
            val repository = DataStoreSettingsRepository(dataStore)

            assertEquals(ThemeMode.DARK, repository.themeMode.first())

            repository.setThemeMode(ThemeMode.LIGHT)
            assertEquals(ThemeMode.LIGHT, repository.themeMode.first())

            repository.setThemeMode(ThemeMode.SYSTEM)
            assertEquals(ThemeMode.SYSTEM, repository.themeMode.first())

            dataStore.edit { prefs ->
                prefs[DataStoreSettingsRepository.KEY_THEME_MODE] = "INVALID_THEME"
            }
            assertEquals(ThemeMode.DARK, repository.themeMode.first())
        }

    @Test
    fun `device repository saves upserts renames and removes devices`() =
        runTest(UnconfinedTestDispatcher()) {
            val dataStore = createDataStore("devices_test", this)
            val repository = DataStoreDeviceRepository(dataStore)

            assertEquals(emptyList<SavedDevice>(), repository.savedDevices.first())

            val tablet = SavedDevice("tab-1", "Desk Tablet", DeviceType.TABLET, "1A:2B")
            val tv = SavedDevice("tv-1", "Living Room | TV", DeviceType.TV, "192.168.1.20")

            repository.save(tablet)
            repository.save(tv)
            assertEquals(listOf(tablet, tv), repository.savedDevices.first())

            // Upsert existing id replaces metadata without duplicating.
            val updatedTv = tv.copy(addressHint = "192.168.1.25")
            repository.save(updatedTv)
            assertEquals(listOf(tablet, updatedTv), repository.savedDevices.first())

            // Rename trims whitespace and updates matching device only.
            repository.rename("tv-1", "  Den TV  ")
            assertEquals(
                listOf(tablet, updatedTv.copy(name = "Den TV")),
                repository.savedDevices.first(),
            )

            // Rename for unknown id is a no-op.
            repository.rename("missing-id", "Ghost Device")
            assertEquals(
                listOf(tablet, updatedTv.copy(name = "Den TV")),
                repository.savedDevices.first(),
            )

            // Remove deletes matching device.
            repository.remove("tab-1")
            assertEquals(listOf(updatedTv.copy(name = "Den TV")), repository.savedDevices.first())
        }

    @Test
    fun `device repository rejects blank names on rename and save`() =
        runTest(UnconfinedTestDispatcher()) {
            val dataStore = createDataStore("devices_validation", this)
            val repository = DataStoreDeviceRepository(dataStore)

            val device = SavedDevice("tv-1", "Main TV", DeviceType.TV, "192.168.1.30")
            repository.save(device)

            assertThrows(IllegalArgumentException::class.java) {
                kotlinx.coroutines.runBlocking { repository.rename("tv-1", "") }
            }
            assertThrows(IllegalArgumentException::class.java) {
                kotlinx.coroutines.runBlocking { repository.rename("tv-1", "   ") }
            }
            assertThrows(IllegalArgumentException::class.java) {
                kotlinx.coroutines.runBlocking {
                    repository.save(device.copy(name = "  "))
                }
            }
            assertThrows(IllegalArgumentException::class.java) {
                kotlinx.coroutines.runBlocking {
                    repository.save(device.copy(id = ""))
                }
            }

            // Original device remains untouched.
            assertEquals(listOf(device), repository.savedDevices.first())
        }
}
