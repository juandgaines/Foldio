package com.plcoding.foldio.core.database.migrations

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pins the v10→v11 migration shape (EXT-014):
 *
 *  - Adds a single `minePlatform` column to the `conflicts` table.
 *  - Pure `ALTER TABLE ... ADD COLUMN` — no rename/copy/drop dance,
 *    because adding a nullable column is one of the few in-place
 *    ALTERs SQLite supports.
 *  - Preserves every existing row + the PK + every other column.
 *
 * Same caveat as the v9→v10 test: this captures the SQL the migration
 * issues against a `CapturingConnection` — a real on-device migration
 * round-trip would need `androidx.room:room-testing` which isn't
 * configured for commonTest.
 */
class MigrationTenToElevenTest {

    @Test
    fun `MIGRATION_10_11 declares versions 10 and 11`() {
        assertEquals(10, MIGRATION_10_11.startVersion)
        assertEquals(11, MIGRATION_10_11.endVersion)
    }

    @Test
    fun `MIGRATION_10_11 issues a single ALTER TABLE ADD COLUMN`() {
        val connection = CapturingConnection()

        MIGRATION_10_11.migrate(connection)

        assertEquals(
            1, connection.executedSql.size,
            "expected exactly one statement (ALTER TABLE ADD COLUMN), got: ${connection.executedSql}",
        )
        val stmt = connection.executedSql[0]
        assertTrue(
            "ALTER TABLE `conflicts`" in stmt,
            "must target the conflicts table: $stmt",
        )
        assertTrue(
            "ADD COLUMN `minePlatform` TEXT" in stmt,
            "must add the nullable minePlatform TEXT column: $stmt",
        )
    }

    @Test
    fun `MIGRATION_10_11 does not declare minePlatform NOT NULL`() {
        // Sanity check — a NOT NULL column without a DEFAULT would fail
        // ALTER TABLE on a populated table because Room can't backfill.
        // The schema must keep the column nullable so existing D1 rows
        // round-trip with `minePlatform = null` (= no structured platform,
        // fall back to mineDeviceName at the VM boundary).
        val connection = CapturingConnection()

        MIGRATION_10_11.migrate(connection)

        val stmt = connection.executedSql[0]
        assertTrue(
            "NOT NULL" !in stmt,
            "minePlatform must remain nullable: $stmt",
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
