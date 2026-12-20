package com.instatask.core.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Registry of explicit, non-destructive Room [Migration]s for [InstaTaskDatabase].
 *
 * When making future coordinated schema changes:
 * 1. Increment [InstaTaskDatabase.CURRENT_VERSION] in `Database.kt`.
 * 2. Add explicit `Migration(oldVersion, newVersion)` objects preserving all existing rows
 *    and indices (use `ALTER TABLE ... ADD COLUMN` with defaults for additive changes, or
 *    the SQLite create-copy-drop-rename pattern for structural changes).
 * 3. Register every migration in [ALL] so [DatabaseModule] validates and applies it on upgrade.
 */
object DatabaseMigrations {
    /**
     * Migrates v1 -> v2 (coordinated Issue #6 & Issue #8 schema changes):
     * - Adds `tasks.updatedAtEpochMs` and backfills it from `createdAtEpochMs`.
     * - Creates the `focus_sessions` table and its indices (`taskId`, `state`).
     * - Preserves all existing `plans`, `tasks`, `reels`, `comments`, `chat_messages`,
     *   and `memory_chunks` records intact.
     */
    val MIGRATION_1_2: Migration = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE `tasks` ADD COLUMN `updatedAtEpochMs` INTEGER NOT NULL DEFAULT 0",
            )
            db.execSQL(
                "UPDATE `tasks` SET `updatedAtEpochMs` = `createdAtEpochMs`",
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `focus_sessions` (
                    `sessionId` TEXT NOT NULL,
                    `taskId` TEXT,
                    `startedAtEpochMs` INTEGER NOT NULL,
                    `endedAtEpochMs` INTEGER,
                    `activeDurationMs` INTEGER NOT NULL,
                    `state` TEXT NOT NULL,
                    `reflection` TEXT,
                    PRIMARY KEY(`sessionId`)
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_focus_sessions_taskId` ON `focus_sessions` (`taskId`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_focus_sessions_state` ON `focus_sessions` (`state`)",
            )
        }
    }

    val ALL: Array<Migration> = arrayOf(
        MIGRATION_1_2,
    )

    internal fun validateChain(migrations: Array<Migration>, currentVersion: Int) {
        require(currentVersion >= 1) {
            "Database currentVersion must be >= 1, was $currentVersion"
        }

        val seenPairs = mutableSetOf<Pair<Int, Int>>()
        val adjacency = mutableMapOf<Int, MutableSet<Int>>()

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
            adjacency.getOrPut(migration.startVersion) { mutableSetOf() }.add(migration.endVersion)
        }

        for (startVersion in 1 until currentVersion) {
            require(canReach(startVersion, currentVersion, adjacency)) {
                "Missing migration path from version $startVersion to $currentVersion"
            }
        }
    }

    private fun canReach(
        startVersion: Int,
        targetVersion: Int,
        adjacency: Map<Int, Set<Int>>,
    ): Boolean {
        val visited = mutableSetOf<Int>()
        val stack = ArrayDeque<Int>()
        stack.addLast(startVersion)

        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            if (current == targetVersion) return true
            if (!visited.add(current)) continue
            adjacency[current]?.forEach { next ->
                if (next !in visited) stack.addLast(next)
            }
        }
        return false
    }
}
