package com.instatask.core.database

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): InstaTaskDatabase {
        DatabaseMigrations.validateChain(
            migrations = DatabaseMigrations.ALL,
            currentVersion = InstaTaskDatabase.CURRENT_VERSION,
        )
        return Room.databaseBuilder(context, InstaTaskDatabase::class.java, "instatask.db")
            .addMigrations(*DatabaseMigrations.ALL)
            .build()
    }

    @Provides
    fun provideDao(database: InstaTaskDatabase): InstaTaskDao = database.dao()
}
