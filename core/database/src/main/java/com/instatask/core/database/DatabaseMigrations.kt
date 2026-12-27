package com.instatask.core.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Registry of explicit, non-destructive Room [Migration]s for [InstaTaskDatabase].
 *
 * When coordinated schema changes are made to [PlanEntity], [TaskEntity], [ReelEntity],
 * [CommentEntity], [ChatMessageEntity], or [MemoryChunkEntity]:
 * 1. Increment `@Database(version = ...)` in `Database.kt`.
 * 2. Add a `Migration(oldVersion, newVersion)` preserving all existing rows and indices
 *    (use `ALTER TABLE ... ADD COLUMN` with defaults for additive changes, or the SQLite
 *    create-copy-drop-rename pattern for structural changes).
 * 3. Register the migration in [ALL] so [DatabaseModule] applies it on upgrade.
 */
object DatabaseMigrations {
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE tasks ADD COLUMN description TEXT")
            db.execSQL("ALTER TABLE tasks ADD COLUMN dueAtEpochMs INTEGER")
            db.execSQL("ALTER TABLE tasks ADD COLUMN estimatedMinutes INTEGER")
            db.execSQL("ALTER TABLE tasks ADD COLUMN priority TEXT NOT NULL DEFAULT 'MEDIUM'")
            db.execSQL("ALTER TABLE tasks ADD COLUMN updatedAtEpochMs INTEGER NOT NULL DEFAULT 0")
            db.execSQL("UPDATE tasks SET updatedAtEpochMs = createdAtEpochMs")
        }
    }

    val MIGRATION_2_3: Migration = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `focus_sessions` (`sessionId` TEXT NOT NULL, `taskId` TEXT NOT NULL, `durationMs` INTEGER NOT NULL, `completedAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`sessionId`))",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_focus_sessions_taskId` ON `focus_sessions` (`taskId`)",
            )
            db.execSQL(
                "ALTER TABLE `comments` ADD COLUMN `sessionId` TEXT",
            )
        }
    }

    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3)

    internal fun validateChain(migrations: Array<Migration>, currentVersion: Int) {
        val seenPairs = mutableSetOf<Pair<Int, Int>>()
        for (migration in migrations) {
            require(migration.startVersion >= 1) {
                "Migration startVersion must be >= 1, was ${migration.startVersion}"
            }
            require(migration.endVersion > migration.startVersion) {
                "Migration endVersion (${migration.endVersion}) must exceed startVersion (${migration.startVersion})"
            }
            require(migration.endVersion <= currentVersion) {
                "Migration endVersion (${migration.endVersion}) exceeds database version ($currentVersion)"
            }
            val key = migration.startVersion to migration.endVersion
            require(seenPairs.add(key)) {
                "Duplicate migration registered for ${migration.startVersion} -> ${migration.endVersion}"
            }
        }
    }
}
