package com.pocketpilot.core.hid.di

import com.pocketpilot.core.hid.AndroidHidCapabilityChecker
import com.pocketpilot.core.hid.HidCapabilityChecker
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class HidModule {

    @Binds
    @Singleton
    abstract fun bindHidCapabilityChecker(
        impl: AndroidHidCapabilityChecker,
    ): HidCapabilityChecker
}
