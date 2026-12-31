package com.pocketpilot.core.hid.di

import com.pocketpilot.core.hid.AndroidHidCapabilityChecker
import com.pocketpilot.core.hid.AndroidHidController
import com.pocketpilot.core.hid.HidCapabilityChecker
import com.pocketpilot.core.hid.HidController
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

    @Binds
    @Singleton
    abstract fun bindHidController(
        impl: AndroidHidController,
    ): HidController
}
