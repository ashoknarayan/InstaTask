package com.instatask.core.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy

class DatabaseMigrationConfigTest {
    @Test
    fun exportedV1AndV2SchemasMatchExpectedTablesColumnsAndIndices() {
        val v1File = resolveDatabaseFile(
            "schemas/com.instatask.core.database.InstaTaskDatabase/1.json",
        )
        val v2File = resolveDatabaseFile(
            "schemas/com.instatask.core.database.InstaTaskDatabase/2.json",
        )
        assertNotNull("Expected exported Room v1 schema JSON to exist", v1File)
        assertNotNull("Expected exported Room v2 schema JSON to exist", v2File)

        val v1Schema = v1File!!.readText()
        val v2Schema = v2File!!.readText()
        assertEquals(2, InstaTaskDatabase.CURRENT_VERSION)
        assertTrue(Regex(""""version"\s*:\s*1\b""").containsMatchIn(v1Schema))
        assertTrue(Regex(""""version"\s*:\s*2\b""").containsMatchIn(v2Schema))

        listOf(
            "\"plans\"",
            "\"tasks\"",
            "\"reels\"",
            "\"comments\"",
            "\"chat_messages\"",
            "\"memory_chunks\"",
        ).forEach { table ->
            assertTrue("Expected table $table in v1 schema", v1Schema.contains(table))
            assertTrue("Expected table $table in v2 schema", v2Schema.contains(table))
        }
        assertFalse("v1 schema should not contain focus_sessions", v1Schema.contains("\"focus_sessions\""))
        assertTrue("v2 schema must contain focus_sessions", v2Schema.contains("\"focus_sessions\""))
        assertTrue("v2 schema must contain tasks.updatedAtEpochMs", v2Schema.contains("\"updatedAtEpochMs\""))

        listOf(
            "index_tasks_parentPlanId",
            "index_tasks_status",
            "index_reels_inActiveSessionDeck",
            "index_reels_isStarred",
            "index_reels_linkedPlanId",
            "index_comments_reelId",
            "index_comments_isProcessedByWorker",
            "index_focus_sessions_taskId",
            "index_focus_sessions_state",
        ).forEach { index ->
            assertTrue("Expected index $index in v2 schema", v2Schema.contains(index))
        }
    }

    @Test
    fun migration1To2ExecutesNonDestructiveSqlMatchingV2Schema() {
        val statements = mutableListOf<String>()
        val db = recordingDatabase(statements)

        DatabaseMigrations.MIGRATION_1_2.migrate(db)

        assertEquals(5, statements.size)
        val joined = statements.joinToString("\n")
        assertFalse("Migration must never drop tables", joined.contains("DROP TABLE", ignoreCase = true))
        assertFalse("Migration must never delete rows", joined.contains("DELETE FROM", ignoreCase = true))
        assertTrue(
            statements[0].contains("ALTER TABLE `tasks` ADD COLUMN `updatedAtEpochMs` INTEGER NOT NULL DEFAULT 0"),
        )
        assertTrue(
            statements[1].contains("UPDATE `tasks` SET `updatedAtEpochMs` = `createdAtEpochMs`"),
        )
        assertTrue(statements[2].contains("CREATE TABLE IF NOT EXISTS `focus_sessions`"))
        assertTrue(statements[2].contains("`sessionId` TEXT NOT NULL"))
        assertTrue(statements[2].contains("`taskId` TEXT"))
        assertTrue(statements[2].contains("`startedAtEpochMs` INTEGER NOT NULL"))
        assertTrue(statements[2].contains("`endedAtEpochMs` INTEGER"))
        assertTrue(statements[2].contains("`activeDurationMs` INTEGER NOT NULL"))
        assertTrue(statements[2].contains("`state` TEXT NOT NULL"))
        assertTrue(statements[2].contains("`reflection` TEXT"))
        assertTrue(statements[2].contains("PRIMARY KEY(`sessionId`)"))
        assertTrue(
            statements[3].contains("CREATE INDEX IF NOT EXISTS `index_focus_sessions_taskId` ON `focus_sessions` (`taskId`)"),
        )
        assertTrue(
            statements[4].contains("CREATE INDEX IF NOT EXISTS `index_focus_sessions_state` ON `focus_sessions` (`state`)"),
        )
    }

    @Test
    fun databaseModuleRegistersAndValidatesExplicitMigrationsWithoutDestructiveFallback() {
        val moduleFile = resolveDatabaseFile(
            "src/main/java/com/instatask/core/database/DatabaseModule.kt",
        )
        assertNotNull("Expected DatabaseModule.kt to exist", moduleFile)
        val source = moduleFile!!.readText()
        listOf(
            "fallbackToDestructiveMigration",
            "fallbackToDestructiveMigrationOnDowngrade",
            "fallbackToDestructiveMigrationFrom",
        ).forEach { forbidden ->
            assertFalse("DatabaseModule must not call $forbidden", source.contains(forbidden))
        }
        assertTrue(source.contains("DatabaseMigrations.validateChain("))
        assertTrue(source.contains("addMigrations(*DatabaseMigrations.ALL)"))
    }

    @Test
    fun databaseExportsSchemaIncludesFocusSessionsAndUsesCurrentVersion() {
        val dbFile = resolveDatabaseFile("src/main/java/com/instatask/core/database/Database.kt")
        val gradleFile = resolveDatabaseFile("build.gradle.kts")
        assertNotNull("Expected Database.kt to exist", dbFile)
        assertNotNull("Expected core/database/build.gradle.kts to exist", gradleFile)

        val dbSource = dbFile!!.readText()
        assertTrue(Regex("""exportSchema\s*=\s*true""").containsMatchIn(dbSource))
        assertTrue(dbSource.contains("version = InstaTaskDatabase.CURRENT_VERSION"))
        assertTrue(dbSource.contains("FocusSessionEntity::class"))
        assertTrue(gradleFile!!.readText().contains("room.schemaLocation"))
    }

    @Test
    fun registeredMigrationsFormAValidNonDestructiveChain() {
        DatabaseMigrations.validateChain(
            DatabaseMigrations.ALL,
            currentVersion = InstaTaskDatabase.CURRENT_VERSION,
        )
    }

    @Test
    fun validateChainAcceptsContiguousAndDirectJumpChains() {
        DatabaseMigrations.validateChain(
            arrayOf(migration(1, 2), migration(2, 3)),
            currentVersion = 3,
        )
        DatabaseMigrations.validateChain(
            arrayOf(migration(1, 3), migration(2, 3)),
            currentVersion = 3,
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun validateChainRejectsIncompleteIntermediateGap() {
        DatabaseMigrations.validateChain(arrayOf(migration(1, 2)), currentVersion = 3)
    }

    @Test(expected = IllegalArgumentException::class)
    fun validateChainRejectsMissingBaselineUpgradePath() {
        DatabaseMigrations.validateChain(arrayOf(migration(2, 3)), currentVersion = 3)
    }

    @Test(expected = IllegalArgumentException::class)
    fun validateChainRejectsMigrationPastCurrentVersion() {
        DatabaseMigrations.validateChain(arrayOf(migration(1, 2)), currentVersion = 1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun validateChainRejectsInvalidStartVersion() {
        DatabaseMigrations.validateChain(arrayOf(migration(0, 1)), currentVersion = 1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun validateChainRejectsDuplicateMigrations() {
        DatabaseMigrations.validateChain(
            arrayOf(migration(1, 2), migration(1, 2)),
            currentVersion = 2,
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun validateChainRejectsNonAdvancingMigrations() {
        DatabaseMigrations.validateChain(arrayOf(migration(2, 2)), currentVersion = 2)
    }

    private fun migration(startVersion: Int, endVersion: Int): Migration =
        object : Migration(startVersion, endVersion) {
            override fun migrate(db: SupportSQLiteDatabase) = Unit
        }

    private fun recordingDatabase(executedSql: MutableList<String>): SupportSQLiteDatabase =
        Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java),
        ) { _, method, args ->
            if (method.name == "execSQL" && !args.isNullOrEmpty()) {
                executedSql.add(args[0] as String)
                Unit
            } else {
                throw UnsupportedOperationException("Unexpected call: ${method.name}")
            }
        } as SupportSQLiteDatabase

    private fun resolveDatabaseFile(relativeToModule: String): File? =
        listOf(
            File(relativeToModule),
            File("core/database/$relativeToModule"),
        ).firstOrNull { it.exists() }
}
