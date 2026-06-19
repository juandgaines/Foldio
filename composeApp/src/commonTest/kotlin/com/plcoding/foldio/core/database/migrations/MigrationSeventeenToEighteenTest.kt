package com.plcoding.foldio.core.database.migrations

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pins the v17→v18 migration shape (#298 — iOS background-URLSession export):
 *
 *  - Creates the new `export_jobs` table (no existing data touched).
 *  - Adds the `urlSessionTaskId` index the URLSession delegate seeks on after a
 *    background relaunch.
 *  - Column set + types match [com.plcoding.foldio.core.database.ExportJobEntity]
 *    exactly; only `cipherPath` + `errorReason` are nullable.
 *
 * Captures the SQL issued against a `CapturingConnection`; the generated
 * `schemas/.../18.json` is the authoritative cross-check that the CREATE TABLE
 * matches Room's expected schema (validated at build time + on real migration).
 */
class MigrationSeventeenToEighteenTest {

    @Test
    fun `MIGRATION_17_18 declares versions 17 and 18`() {
        assertEquals(17, MIGRATION_17_18.startVersion)
        assertEquals(18, MIGRATION_17_18.endVersion)
    }

    @Test
    fun `MIGRATION_17_18 creates export_jobs table and its index`() {
        val connection = CapturingConnection()

        MIGRATION_17_18.migrate(connection)

        assertEquals(
            2, connection.executedSql.size,
            "expected CREATE TABLE + CREATE INDEX, got: ${connection.executedSql}",
        )
        val create = connection.executedSql[0]
        assertTrue("CREATE TABLE" in create && "`export_jobs`" in create, "must create export_jobs: $create")
        // Every non-null entity column declared NOT NULL; nullable ones aren't.
        for (col in listOf("jobId", "fileId", "versionId", "displayName", "mimeType", "wrappedDek", "state")) {
            assertTrue("`$col` TEXT NOT NULL" in create, "$col must be NOT NULL TEXT: $create")
        }
        assertTrue("`urlSessionTaskId` INTEGER NOT NULL" in create, "taskId must be NOT NULL INTEGER: $create")
        assertTrue("`createdAt` INTEGER NOT NULL" in create, "createdAt must be NOT NULL INTEGER: $create")
        assertTrue("`cipherPath` TEXT" in create && "`cipherPath` TEXT NOT NULL" !in create, "cipherPath nullable: $create")
        assertTrue("`errorReason` TEXT" in create && "`errorReason` TEXT NOT NULL" !in create, "errorReason nullable: $create")
        assertTrue("PRIMARY KEY(`jobId`)" in create, "jobId is the PK: $create")

        val index = connection.executedSql[1]
        assertTrue("CREATE INDEX" in index && "index_export_jobs_urlSessionTaskId" in index, "must index taskId: $index")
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
