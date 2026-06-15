package com.plcoding.foldio.filemanagement.data.database

import com.plcoding.foldio.core.database.migrations.MIGRATION_15_16

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pins the v15 → v16 migration that adds `items.kind` + its index for the
 * local file-type filter. A fake connection captures the issued SQL so any
 * regression (missing column, dropped index, broken backfill, wrong version)
 * fails fast — a real on-device migration test needs `room-testing`
 * (Android-instrumented only), which is not wired into commonTest here.
 */
class MigrationFifteenToSixteenTest {

    @Test
    fun `adds the kind column then its index then backfills`() {
        val connection = CapturingConnection()

        MIGRATION_15_16.migrate(connection)

        assertEquals(3, connection.executedSql.size, "expected 3 statements: ${connection.executedSql}")
        assertTrue("ALTER TABLE" in connection.executedSql[0].uppercase())
        assertTrue("`kind` TEXT" in connection.executedSql[0], connection.executedSql[0])
        assertTrue("CREATE INDEX" in connection.executedSql[1].uppercase())
        assertTrue("`index_items_kind`" in connection.executedSql[1], connection.executedSql[1])
        assertTrue("UPDATE" in connection.executedSql[2].uppercase())
    }

    @Test
    fun `backfill keeps folders null and classifies common mime prefixes`() {
        val connection = CapturingConnection()

        MIGRATION_15_16.migrate(connection)

        val backfill = connection.executedSql[2]
        assertTrue("type != 'FOLDER'" in backfill, "folders must stay NULL: $backfill")
        assertTrue("'image/%'" in backfill && "'IMAGE'" in backfill, backfill)
        assertTrue("'video/%'" in backfill && "'VIDEO'" in backfill, backfill)
        assertTrue("'audio/%'" in backfill && "'AUDIO'" in backfill, backfill)
        assertTrue("'DOCUMENT'" in backfill && "'ARCHIVE'" in backfill, backfill)
    }

    @Test
    fun `declares versions 15 and 16`() {
        assertEquals(15, MIGRATION_15_16.startVersion)
        assertEquals(16, MIGRATION_15_16.endVersion)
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
