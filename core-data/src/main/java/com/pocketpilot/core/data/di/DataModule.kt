package com.pocketpilot.core.data.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.pocketpilot.core.data.repository.DataStoreDeviceRepository
import com.pocketpilot.core.data.repository.DataStoreSettingsRepository
import com.pocketpilot.core.data.repository.DeviceRepository
import com.pocketpilot.core.data.repository.SettingsRepository
import com.pocketpilot.core.data.security.AndroidDeviceKeyStore
import com.pocketpilot.core.data.security.DeviceKeyStore
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {

    @Binds
    @Singleton
    abstract fun bindSettingsRepository(
        impl: DataStoreSettingsRepository,
    ): SettingsRepository

    @Binds
    @Singleton
    abstract fun bindDeviceRepository(
        impl: DataStoreDeviceRepository,
    ): DeviceRepository

    @Binds
    @Singleton
    abstract fun bindDeviceKeyStore(
        impl: AndroidDeviceKeyStore,
    ): DeviceKeyStore

    companion object {
        @Provides
        @Singleton
        @Named("settings")
        fun provideSettingsDataStore(
            @ApplicationContext context: Context,
        ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            produceFile = {
                context.preferencesDataStoreFile(DataStoreSettingsRepository.DATASTORE_NAME)
            },
        )

        @Provides
        @Singleton
        @Named("devices")
        fun provideDevicesDataStore(
            @ApplicationContext context: Context,
        ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            produceFile = {
                context.preferencesDataStoreFile(DataStoreDeviceRepository.DATASTORE_NAME)
            },
        )
    }
}
