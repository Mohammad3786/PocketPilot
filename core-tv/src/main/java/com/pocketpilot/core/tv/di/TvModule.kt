package com.pocketpilot.core.tv.di

import com.pocketpilot.core.tv.AndroidTvNetworkCapabilityChecker
import com.pocketpilot.core.tv.TvController
import com.pocketpilot.core.tv.TvNetworkCapabilityChecker
import com.pocketpilot.core.tv.UnconfiguredTvController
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
    abstract fun bindTvController(
        impl: UnconfiguredTvController,
    ): TvController
}
