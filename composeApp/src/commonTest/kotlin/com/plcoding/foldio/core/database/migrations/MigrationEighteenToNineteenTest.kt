package com.plcoding.foldio.core.database.migrations

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pins the v18→v19 migration (ADR-038): `export_jobs` gains a NOT NULL `localDek`
 * defaulting to `''`, so rows queued before the upgrade read as "no localDek" and fail
 * cleanly instead of crashing the decrypt; `external_edit_keys` holds each edit session's
 * save-back key. `schemas/.../19.json` is the cross-check.
 */
class MigrationEighteenToNineteenTest {

    @Test
    fun `MIGRATION_18_19 declares versions 18 and 19`() {
        assertEquals(18, MIGRATION_18_19.startVersion)
        assertEquals(19, MIGRATION_18_19.endVersion)
    }

    @Test
    fun `MIGRATION_18_19 adds export_jobs localDek as NOT NULL DEFAULT empty`() {
        val connection = CapturingConnection()

        MIGRATION_18_19.migrate(connection)

        val alter = connection.executedSql.single { "`export_jobs`" in it }
        assertTrue("ALTER TABLE `export_jobs` ADD COLUMN `localDek`" in alter, "must add localDek: $alter")
        assertTrue("TEXT NOT NULL DEFAULT ''" in alter, "localDek must be NOT NULL DEFAULT '': $alter")
    }

    @Test
    fun `MIGRATION_18_19 creates external_edit_keys keyed by docId`() {
        val connection = CapturingConnection()

        MIGRATION_18_19.migrate(connection)

        val create = connection.executedSql.single { "`external_edit_keys`" in it }
        assertTrue("CREATE TABLE IF NOT EXISTS `external_edit_keys`" in create, "must create the table: $create")
        assertTrue("`docId` TEXT NOT NULL" in create, create)
        assertTrue("`wrappedDek` TEXT NOT NULL" in create, create)
        assertTrue("`localDek` TEXT NOT NULL" in create, create)
        assertTrue("`createdAt` INTEGER NOT NULL" in create, create)
        assertTrue("PRIMARY KEY(`docId`)" in create, create)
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
