package com.instatask.core.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy

class DatabaseMigrationConfigTest {
    @Test
    fun exportedV1SchemaContainsAllCoreTablesAndIndices() {
        val schemaFile = resolveDatabaseFile(
            "schemas/com.instatask.core.database.InstaTaskDatabase/1.json",
        )
        assertNotNull("Expected exported Room v1 schema JSON to exist", schemaFile)

        val schema = schemaFile!!.readText()
        listOf(
            "\"plans\"",
            "\"tasks\"",
            "\"reels\"",
            "\"comments\"",
            "\"chat_messages\"",
            "\"memory_chunks\"",
        ).forEach { table ->
            assertTrue("Expected table $table in exported schema", schema.contains(table))
        }
        assertTrue(schema.contains("index_tasks_parentPlanId"))
        assertTrue(schema.contains("index_tasks_status"))
        assertTrue(schema.contains("index_reels_inActiveSessionDeck"))
        assertTrue(schema.contains("index_reels_isStarred"))
        assertTrue(schema.contains("index_reels_linkedPlanId"))
        assertTrue(schema.contains("index_comments_reelId"))
        assertTrue(schema.contains("index_comments_isProcessedByWorker"))
    }

    @Test
    fun exportedV2SchemaContainsTaskManagementColumns() {
        val schemaFile = resolveDatabaseFile(
            "schemas/com.instatask.core.database.InstaTaskDatabase/2.json",
        )
        assertNotNull("Expected exported Room v2 schema JSON to exist", schemaFile)

        val schema = schemaFile!!.readText()
        listOf(
            "\"description\"",
            "\"dueAtEpochMs\"",
            "\"estimatedMinutes\"",
            "\"priority\"",
            "\"updatedAtEpochMs\"",
        ).forEach { column ->
            assertTrue("Expected column $column in exported v2 schema", schema.contains(column))
        }
    }

    @Test
    fun databaseModuleRegistersExplicitMigrationsWithoutDestructiveFallback() {
        val moduleFile = resolveDatabaseFile(
            "src/main/java/com/instatask/core/database/DatabaseModule.kt",
        )
        assertNotNull("Expected DatabaseModule.kt to exist", moduleFile)
        val source = moduleFile!!.readText()
        assertFalse(
            "DatabaseModule must not call fallbackToDestructiveMigration",
            source.contains("fallbackToDestructiveMigration"),
        )
        assertTrue(
            "DatabaseModule must register DatabaseMigrations.ALL",
            source.contains("addMigrations(*DatabaseMigrations.ALL)"),
        )
    }

    @Test
    fun registeredMigrationsFormAValidNonDestructiveChain() {
        DatabaseMigrations.validateChain(DatabaseMigrations.ALL, currentVersion = 2)
    }

    @Test(expected = IllegalArgumentException::class)
    fun validateChainRejectsDuplicateMigrations() {
        val m1 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) = Unit
        }
        val m2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) = Unit
        }
        DatabaseMigrations.validateChain(arrayOf(m1, m2), currentVersion = 2)
    }

    @Test(expected = IllegalArgumentException::class)
    fun validateChainRejectsNonAdvancingMigrations() {
        val bad = object : Migration(2, 2) {
            override fun migrate(db: SupportSQLiteDatabase) = Unit
        }
        DatabaseMigrations.validateChain(arrayOf(bad), currentVersion = 2)
    }

    @Test
    fun migration1To2ExecutesNonDestructiveAdditiveSqlAlignedWithV2Schema() {
        val executedStatements = mutableListOf<String>()
        val db = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java),
        ) { _, method, args ->
            if (method.name == "execSQL" && args != null && args.isNotEmpty()) {
                executedStatements.add(args[0] as String)
            }
            null
        } as SupportSQLiteDatabase

        DatabaseMigrations.MIGRATION_1_2.migrate(db)

        assertTrue(executedStatements.isNotEmpty())
        assertTrue(
            "Expected only non-destructive ALTER TABLE / UPDATE statements",
            executedStatements.none { sql ->
                sql.contains("DROP TABLE", ignoreCase = true) ||
                    sql.contains("DELETE FROM", ignoreCase = true)
            },
        )
        listOf(
            "description",
            "dueAtEpochMs",
            "estimatedMinutes",
            "priority",
            "updatedAtEpochMs",
        ).forEach { column ->
            assertTrue(
                "Expected MIGRATION_1_2 to add column $column",
                executedStatements.any { it.contains("ADD COLUMN $column", ignoreCase = true) },
            )
        }
        assertTrue(
            "Expected MIGRATION_1_2 to backfill updatedAtEpochMs from createdAtEpochMs",
            executedStatements.any { it.contains("SET updatedAtEpochMs = createdAtEpochMs") },
        )
    }

    private fun resolveDatabaseFile(relativeToModule: String): File? =
        listOf(
            File(relativeToModule),
            File("core/database/$relativeToModule"),
        ).firstOrNull { it.exists() }
}
