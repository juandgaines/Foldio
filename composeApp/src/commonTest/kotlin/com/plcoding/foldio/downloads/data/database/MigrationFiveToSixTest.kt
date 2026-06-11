package com.plcoding.foldio.downloads.data.database

import com.plcoding.foldio.core.database.migrations.MIGRATION_5_6

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pins the v5 → v6 migration that creates the `downloads` table (R5.4 /
 * ADR-019). Mirrors `MigrationTwoToThreeTest`: a fake connection captures the
 * SQL so any regression (wrong column type, dropped NOT NULL, missing index)
 * fails fast. A real on-device migration test needs `androidx.room:room-testing`
 * (instrumented only) or `BundledSQLiteDriver` in commonTest — neither is
 * configured here.
 */
class MigrationFiveToSixTest {

    @Test
    fun `MIGRATION_5_6 issues a CREATE TABLE then a CREATE INDEX`() {
        val connection = CapturingConnection()

        MIGRATION_5_6.migrate(connection)

        assertEquals(2, connection.executedSql.size, "expected two statements: ${connection.executedSql}")
        assertTrue("CREATE TABLE" in connection.executedSql[0].uppercase())
        assertTrue("CREATE INDEX" in connection.executedSql[1].uppercase())
    }

    @Test
    fun `MIGRATION_5_6 declares the downloads schema matching DownloadEntity`() {
        val connection = CapturingConnection()

        MIGRATION_5_6.migrate(connection)

        val create = connection.executedSql[0]
        assertTrue("`downloads`" in create, "must target downloads: $create")
        assertTrue("`downloadId` TEXT NOT NULL" in create, "downloadId NOT NULL: $create")
        assertTrue("`fileId` TEXT NOT NULL" in create, "fileId NOT NULL: $create")
        assertTrue("`versionId` TEXT NOT NULL" in create, "versionId NOT NULL: $create")
        assertTrue("`state` TEXT NOT NULL" in create, "state NOT NULL: $create")
        assertTrue("`bytesDownloaded` INTEGER NOT NULL" in create, "bytesDownloaded NOT NULL: $create")
        assertTrue("`createdAt` INTEGER NOT NULL" in create, "createdAt NOT NULL: $create")
        // Nullable columns must NOT carry NOT NULL.
        assertTrue("`totalBytes` INTEGER," in create, "totalBytes nullable: $create")
        assertTrue("`localCiphertextPath` TEXT," in create, "localCiphertextPath nullable: $create")
        assertTrue("`sizeBytes` INTEGER," in create, "sizeBytes nullable: $create")
        assertTrue("`lastAccessedAt` INTEGER," in create, "lastAccessedAt nullable: $create")
        assertTrue("`errorReason` TEXT" in create, "errorReason present: $create")
        assertTrue("PRIMARY KEY(`downloadId`)" in create, "downloadId is PK: $create")
    }

    @Test
    fun `MIGRATION_5_6 indexes fileId with the Room-style name`() {
        val connection = CapturingConnection()

        MIGRATION_5_6.migrate(connection)

        val index = connection.executedSql[1]
        assertTrue("`index_downloads_fileId`" in index, "expected Room-style index name: $index")
        assertTrue("`downloads` (`fileId`)" in index, "must index fileId: $index")
    }

    @Test
    fun `MIGRATION_5_6 uses IF NOT EXISTS for idempotency`() {
        val connection = CapturingConnection()

        MIGRATION_5_6.migrate(connection)

        assertTrue("IF NOT EXISTS" in connection.executedSql[0])
        assertTrue("IF NOT EXISTS" in connection.executedSql[1])
    }

    @Test
    fun `MIGRATION_5_6 declares versions 5 and 6`() {
        assertEquals(5, MIGRATION_5_6.startVersion)
        assertEquals(6, MIGRATION_5_6.endVersion)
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
