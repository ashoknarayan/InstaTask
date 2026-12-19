package com.instatask.core.database

import androidx.room.migration.Migration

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
    val ALL: Array<Migration> = emptyArray()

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
