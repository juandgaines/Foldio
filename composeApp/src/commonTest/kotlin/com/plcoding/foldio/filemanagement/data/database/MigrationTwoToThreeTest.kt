package com.plcoding.foldio.filemanagement.data.database

import com.plcoding.foldio.core.database.migrations.MIGRATION_2_3

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pins the v2 → v3 migration for the `recent_searches` table. Mirrors the
 * approach in `MigrationOneToTwoTest`: a fake connection captures the SQL the
 * migration issues so any regression (wrong column type, dropped NOT NULL,
 * missing index) fails fast. A real on-device migration test would need
 * `androidx.room:room-testing` (Android-instrumented only) or
 * `BundledSQLiteDriver` wired into commonTest — neither is configured here.
 */
class MigrationTwoToThreeTest {

    @Test
    fun `MIGRATION_2_3 issues a CREATE TABLE then a CREATE INDEX`() {
        val connection = CapturingConnection()

        MIGRATION_2_3.migrate(connection)

        assertEquals(2, connection.executedSql.size, "expected two statements: ${connection.executedSql}")
        assertTrue("CREATE TABLE" in connection.executedSql[0].uppercase())
        assertTrue("CREATE INDEX" in connection.executedSql[1].uppercase())
    }

    @Test
    fun `MIGRATION_2_3 declares the full recent_searches schema with NOT NULL columns`() {
        val connection = CapturingConnection()

        MIGRATION_2_3.migrate(connection)

        val create = connection.executedSql[0]
        assertTrue("`recent_searches`" in create, "must target recent_searches: $create")
        assertTrue("`query` TEXT NOT NULL" in create, "query must be NOT NULL: $create")
        assertTrue("`lastUsedAt` INTEGER NOT NULL" in create, "lastUsedAt must be NOT NULL: $create")
        assertTrue("PRIMARY KEY(`query`)" in create, "query must be the primary key: $create")
    }

    @Test
    fun `MIGRATION_2_3 indexes lastUsedAt for DESC ordering`() {
        val connection = CapturingConnection()

        MIGRATION_2_3.migrate(connection)

        val index = connection.executedSql[1]
        assertTrue("`index_recent_searches_lastUsedAt`" in index, "expected Room-style index name: $index")
        assertTrue("`recent_searches` (`lastUsedAt`)" in index, "must index lastUsedAt: $index")
    }

    @Test
    fun `MIGRATION_2_3 uses IF NOT EXISTS for idempotency`() {
        val connection = CapturingConnection()

        MIGRATION_2_3.migrate(connection)

        assertTrue("IF NOT EXISTS" in connection.executedSql[0])
        assertTrue("IF NOT EXISTS" in connection.executedSql[1])
    }

    @Test
    fun `MIGRATION_2_3 declares versions 2 and 3`() {
        assertEquals(2, MIGRATION_2_3.startVersion)
        assertEquals(3, MIGRATION_2_3.endVersion)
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
