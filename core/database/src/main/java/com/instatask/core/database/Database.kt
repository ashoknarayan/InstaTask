package com.instatask.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        PlanEntity::class,
        TaskEntity::class,
        ReelEntity::class,
        CommentEntity::class,
        ChatMessageEntity::class,
        MemoryChunkEntity::class,
        FocusSessionEntity::class,
    ],
    version = InstaTaskDatabase.CURRENT_VERSION,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class InstaTaskDatabase : RoomDatabase() {
    abstract fun dao(): InstaTaskDao

    companion object {
        const val CURRENT_VERSION = 2
    }
}
