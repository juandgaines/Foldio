package com.plcoding.foldio.core.database.migrations

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pins the v13→v14 migration shape (W5b / ADR-027):
 *
 *  - Adds a single nullable `partialPath` column to the `downloads` table for
 *    the resumable `.bin.part` cursor.
 *  - Pure `ALTER TABLE ... ADD COLUMN` — adding a nullable column is one of the
 *    few in-place ALTERs SQLite supports; no rename/copy/drop dance.
 *  - The column stays nullable (no `DEFAULT`) so existing rows round-trip with
 *    `partialPath = null`.
 *
 * Captures the SQL the migration issues against a `CapturingConnection` — a real
 * on-device migration round-trip lives in `DownloadMigrationOnDeviceTest`.
 */
class MigrationThirteenToFourteenTest {

    @Test
    fun `MIGRATION_13_14 declares versions 13 and 14`() {
        assertEquals(13, MIGRATION_13_14.startVersion)
        assertEquals(14, MIGRATION_13_14.endVersion)
    }

    @Test
    fun `MIGRATION_13_14 issues a single ALTER TABLE ADD COLUMN on downloads`() {
        val connection = CapturingConnection()

        MIGRATION_13_14.migrate(connection)

        assertEquals(
            1, connection.executedSql.size,
            "expected exactly one statement (ALTER TABLE ADD COLUMN), got: ${connection.executedSql}",
        )
        val stmt = connection.executedSql[0]
        assertTrue(
            "ALTER TABLE `downloads`" in stmt,
            "must target the downloads table: $stmt",
        )
        assertTrue(
            "ADD COLUMN `partialPath` TEXT" in stmt,
            "must add the nullable partialPath TEXT column: $stmt",
        )
    }

    @Test
    fun `MIGRATION_13_14 keeps partialPath nullable`() {
        // A NOT NULL column without a DEFAULT would fail ALTER TABLE on a
        // populated table because Room can't backfill. partialPath must stay
        // nullable so existing download rows round-trip with partialPath = null.
        val connection = CapturingConnection()

        MIGRATION_13_14.migrate(connection)

        val stmt = connection.executedSql[0]
        assertTrue(
            "NOT NULL" !in stmt,
            "partialPath must remain nullable: $stmt",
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
