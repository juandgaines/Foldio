package com.plcoding.foldio.core.database.migrations

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pins the v9→v10 migration shape:
 *
 *  - Drops the NOT NULL constraint on `theirsVersionId` (DeletedElsewhere D2
 *    conflicts have no remote version).
 *  - Adds `detectionKind` NOT NULL.
 *  - Backfills every legacy row with `detectionKind = 'EDIT_EDIT'` (R4 only
 *    modeled the D1 path; any data already on disk is a D1 conflict).
 *  - Preserves all other columns + the PK + every existing row.
 *
 * Same caveat as `MigrationOneToTwoTest`: this captures the SQL the migration
 * issues against a `CapturingConnection` — a real on-device migration round-trip
 * would need `androidx.room:room-testing` which isn't configured for commonTest.
 */
class MigrationNineToTenTest {

    @Test
    fun `MIGRATION_9_10 declares versions 9 and 10`() {
        assertEquals(9, MIGRATION_9_10.startVersion)
        assertEquals(10, MIGRATION_9_10.endVersion)
    }

    @Test
    fun `MIGRATION_9_10 follows the rename + create + copy + drop pattern`() {
        val connection = CapturingConnection()

        MIGRATION_9_10.migrate(connection)

        assertEquals(
            4, connection.executedSql.size,
            "expected 4 statements (rename, create, copy, drop), got: ${connection.executedSql}",
        )
        assertTrue(
            "RENAME TO `conflicts_v9`" in connection.executedSql[0],
            "first statement must rename the legacy table: ${connection.executedSql[0]}",
        )
        assertTrue(
            "CREATE TABLE" in connection.executedSql[1].uppercase() &&
                "`conflicts`" in connection.executedSql[1],
            "second statement must CREATE TABLE conflicts: ${connection.executedSql[1]}",
        )
        assertTrue(
            "INSERT INTO `conflicts`" in connection.executedSql[2] &&
                "FROM `conflicts_v9`" in connection.executedSql[2],
            "third statement must copy from legacy table: ${connection.executedSql[2]}",
        )
        assertTrue(
            "DROP TABLE `conflicts_v9`" in connection.executedSql[3],
            "fourth statement must drop the legacy table: ${connection.executedSql[3]}",
        )
    }

    @Test
    fun `MIGRATION_9_10 new schema makes theirsVersionId nullable and adds detectionKind`() {
        val connection = CapturingConnection()

        MIGRATION_9_10.migrate(connection)

        val createStmt = connection.executedSql[1]
        // theirsVersionId no longer NOT NULL — the comma-after-TEXT is the
        // canonical Room-emitted shape for nullable TEXT columns.
        assertTrue(
            "`theirsVersionId` TEXT," in createStmt,
            "theirsVersionId must be nullable in v10: $createStmt",
        )
        assertTrue(
            "`detectionKind` TEXT NOT NULL" in createStmt,
            "detectionKind must be NOT NULL in v10: $createStmt",
        )
        assertTrue(
            "PRIMARY KEY(`fileId`)" in createStmt,
            "fileId must remain the primary key in v10: $createStmt",
        )
    }

    @Test
    fun `MIGRATION_9_10 backfills legacy rows with EDIT_EDIT`() {
        val connection = CapturingConnection()

        MIGRATION_9_10.migrate(connection)

        val insertStmt = connection.executedSql[2]
        assertTrue(
            "'EDIT_EDIT'" in insertStmt,
            "INSERT must hard-code detectionKind = 'EDIT_EDIT' for legacy rows: $insertStmt",
        )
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
