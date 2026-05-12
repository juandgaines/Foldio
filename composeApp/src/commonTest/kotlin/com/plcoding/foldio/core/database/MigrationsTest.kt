package com.plcoding.foldio.core.database

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pins UPG-002-009 / -010 / -011: the FILE -> REGULAR migration rewrites the
 * `items.type` discriminator in-place and leaves FOLDER rows untouched. A
 * real on-device migration test would need androidx.room:room-testing
 * (Android instrumented only) or BundledSQLiteDriver wired into commonTest;
 * neither is configured today, and this migration's contract is fully
 * captured by the SQL string it issues. The fake captures the SQL so any
 * regression (wrong column, wrong target value, dropping the WHERE clause)
 * fails fast in unit tests.
 */
class MigrationsTest {

    @Test
    fun `MIGRATION_3_4 rewrites legacy FILE rows to REGULAR`() {
        val connection = CapturingConnection()

        MIGRATION_3_4.migrate(connection)

        val executed = connection.executedSql
        assertEquals(1, executed.size, "expected exactly one statement, got: $executed")
        val stmt = executed.single().uppercase()
        assertTrue("UPDATE" in stmt, "expected an UPDATE, got: $stmt")
        assertTrue("ITEMS" in stmt, "must target the items table, got: $stmt")
        assertTrue("'REGULAR'" in stmt, "must set new value REGULAR, got: $stmt")
        assertTrue("'FILE'" in stmt, "must filter on legacy value FILE, got: $stmt")
        assertTrue(
            "WHERE" in stmt,
            "must include a WHERE — an unguarded UPDATE would also clobber FOLDER rows: $stmt",
        )
    }

    @Test
    fun `MIGRATION_3_4 does not touch FOLDER rows`() {
        // The WHERE on type='FILE' is the only safeguard keeping FOLDER intact.
        // Asserting it explicitly so a future "simplification" of the migration
        // (e.g. dropping the WHERE) cannot regress UPG-002-010 / AC-002-002.
        val connection = CapturingConnection()

        MIGRATION_3_4.migrate(connection)

        val stmt = connection.executedSql.single().uppercase()
        assertTrue("'FOLDER'" !in stmt, "must not reference FOLDER, got: $stmt")
    }

    @Test
    fun `MIGRATION_3_4 declares versions 3 and 4`() {
        // Sanity check: the migration must bridge the version bump declared on
        // FoldioDatabase. If the schema version changes without updating the
        // migration object, callers won't find the migration in `addMigrations`.
        assertEquals(3, MIGRATION_3_4.startVersion)
        assertEquals(4, MIGRATION_3_4.endVersion)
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
