package com.plcoding.foldio.conflicts.data.database

import com.plcoding.foldio.core.database.migrations.MIGRATION_1_2

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pins UPG-R4-022 / -023 / -025: the v1→v2 migration creates the `conflicts`
 * table with the exact schema Room generates from [ConflictEntity]. A real
 * on-device migration test would need `androidx.room:room-testing` (Android
 * instrumented only) or `BundledSQLiteDriver` wired into commonTest; neither
 * is configured. The fake captures the SQL the migration issues so any
 * regression (wrong column, dropped NOT NULL, wrong primary key) fails fast.
 *
 * The expected `createSql` string is identical to the one Room emitted into
 * `composeApp/schemas/com.plcoding.foldio.core.database.FoldioDatabase/2.json`
 * for the `conflicts` table; deviating from it would mean a runtime schema
 * mismatch on next launch after upgrade.
 */
class MigrationOneToTwoTest {

    @Test
    fun `MIGRATION_1_2 issues exactly one CREATE TABLE statement`() {
        val connection = CapturingConnection()

        MIGRATION_1_2.migrate(connection)

        assertEquals(
            1, connection.executedSql.size,
            "expected exactly one statement, got: ${connection.executedSql}",
        )
        val stmt = connection.executedSql.single()
        assertTrue("CREATE TABLE" in stmt.uppercase(), "must be a CREATE TABLE, got: $stmt")
        assertTrue("`conflicts`" in stmt, "must target the conflicts table, got: $stmt")
    }

    @Test
    fun `MIGRATION_1_2 declares the full conflicts schema with correct nullability`() {
        val connection = CapturingConnection()

        MIGRATION_1_2.migrate(connection)

        val stmt = connection.executedSql.single()
        // Required columns (NOT NULL).
        assertTrue("`fileId` TEXT NOT NULL" in stmt, "fileId must be NOT NULL: $stmt")
        assertTrue("`theirsVersionId` TEXT NOT NULL" in stmt, "theirsVersionId must be NOT NULL: $stmt")
        assertTrue("`status` TEXT NOT NULL" in stmt, "status must be NOT NULL: $stmt")
        assertTrue("`detectedAt` TEXT NOT NULL" in stmt, "detectedAt must be NOT NULL: $stmt")
        // Nullable columns — no NOT NULL after the type keyword.
        assertTrue("`mineVersionId` TEXT," in stmt, "mineVersionId must be nullable: $stmt")
        assertTrue("`kind` TEXT," in stmt, "kind must be nullable: $stmt")
        assertTrue("`mineDeviceName` TEXT," in stmt, "mineDeviceName must be nullable: $stmt")
        assertTrue("`theirsDeviceName` TEXT," in stmt, "theirsDeviceName must be nullable: $stmt")
        assertTrue("`mineSizeBytes` INTEGER," in stmt, "mineSizeBytes must be nullable: $stmt")
        // Final nullable column closes before PRIMARY KEY — match the trailing comma + space.
        assertTrue("`theirsSizeBytes` INTEGER, " in stmt, "theirsSizeBytes must be nullable: $stmt")
    }

    @Test
    fun `MIGRATION_1_2 declares fileId as the primary key`() {
        val connection = CapturingConnection()

        MIGRATION_1_2.migrate(connection)

        val stmt = connection.executedSql.single()
        assertTrue("PRIMARY KEY(`fileId`)" in stmt, "fileId must be the primary key: $stmt")
    }

    @Test
    fun `MIGRATION_1_2 uses IF NOT EXISTS for idempotency on re-run`() {
        // Belt-and-braces: Room's destructive fallback could re-issue the migration
        // on a hand-broken database; the IF NOT EXISTS keeps that path safe.
        val connection = CapturingConnection()

        MIGRATION_1_2.migrate(connection)

        val stmt = connection.executedSql.single()
        assertTrue("IF NOT EXISTS" in stmt, "expected IF NOT EXISTS clause: $stmt")
    }

    @Test
    fun `MIGRATION_1_2 declares versions 1 and 2`() {
        // Sanity check: the migration must bridge the version bump declared on
        // FoldioDatabase. If the schema version changes without updating the
        // migration object, callers won't find the migration in addMigrations.
        assertEquals(1, MIGRATION_1_2.startVersion)
        assertEquals(2, MIGRATION_1_2.endVersion)
    }

    private class CapturingConnection : SQLiteConnection {
        val executedSql = mutableListOf<String>()

        override fun prepare(sql: String): SQLiteStatement {
            executedSql += sql
            return NoOpStatement
        }

        override fun close() = Unit
    }

    private object NoOpStatement : SQLiteStatement {
        override fun bindBlob(index: Int, value: ByteArray) = Unit
        override fun bindDouble(index: Int, value: Double) = Unit
        override fun bindLong(index: Int, value: Long) = Unit
        override fun bindText(index: Int, value: String) = Unit
        override fun bindNull(index: Int) = Unit
        override fun getBlob(index: Int): ByteArray = byteArrayOf()
        override fun getDouble(index: Int): Double = 0.0
        override fun getLong(index: Int): Long = 0L
        override fun getText(index: Int): String = ""
        override fun isNull(index: Int): Boolean = true
        override fun getColumnCount(): Int = 0
        override fun getColumnName(index: Int): String = ""
        override fun getColumnType(index: Int): Int = 0
        override fun step(): Boolean = false
        override fun reset() = Unit
        override fun clearBindings() = Unit
        override fun close() = Unit
    }
}
