package com.pocketpilot.core.cast.di

import com.pocketpilot.core.cast.AndroidCastCapabilityChecker
import com.pocketpilot.core.cast.CastCapabilityChecker
import com.pocketpilot.core.cast.GoogleCastMediaController
import com.pocketpilot.core.cast.MediaCastController
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class CastModule {

    @Binds
    @Singleton
    abstract fun bindCastCapabilityChecker(
        impl: AndroidCastCapabilityChecker,
    ): CastCapabilityChecker

    @Binds
    @Singleton
    abstract fun bindMediaCastController(
        impl: GoogleCastMediaController,
    ): MediaCastController
}
