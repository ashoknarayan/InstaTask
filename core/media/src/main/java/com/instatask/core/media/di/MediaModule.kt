package com.instatask.core.media.di

import com.instatask.core.media.SharedPreferencesStopwatchSessionStore
import com.instatask.core.media.StopwatchSessionStore
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class MediaModule {
    @Binds
    @Singleton
    abstract fun bindStopwatchSessionStore(
        store: SharedPreferencesStopwatchSessionStore,
    ): StopwatchSessionStore
}
