package com.pocketpilot.core.tv.di

import com.pocketpilot.core.tv.AndroidTvController
import com.pocketpilot.core.tv.AndroidTvNetworkCapabilityChecker
import com.pocketpilot.core.tv.AndroidTvPairingController
import com.pocketpilot.core.tv.NsdTvDiscovery
import com.pocketpilot.core.tv.TvController
import com.pocketpilot.core.tv.TvDiscovery
import com.pocketpilot.core.tv.TvNetworkCapabilityChecker
import com.pocketpilot.core.tv.TvPairingController
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class TvModule {

    @Binds
    @Singleton
    abstract fun bindTvNetworkCapabilityChecker(
        impl: AndroidTvNetworkCapabilityChecker,
    ): TvNetworkCapabilityChecker

    @Binds
    @Singleton
    abstract fun bindTvDiscovery(
        impl: NsdTvDiscovery,
    ): TvDiscovery

    @Binds
    @Singleton
    abstract fun bindTvPairingController(
        impl: AndroidTvPairingController,
    ): TvPairingController

    @Binds
    @Singleton
    abstract fun bindTvController(
        impl: AndroidTvController,
    ): TvController
}
