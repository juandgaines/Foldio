package com.plcoding.foldio.core.database.migrations

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * v5 → v6 migration: creates the `downloads` table for the offline-download
 * cache (R5.4 / ADR-019).
 *
 * Purely additive — `CREATE TABLE` + `CREATE INDEX`, no existing table is
 * touched, so synced items / conflicts / recent searches / in-flight uploads
 * all survive the app upgrade unchanged (CLAUDE.md §Reliability: never drop
 * previously loaded data). `IF NOT EXISTS` makes the migration idempotent.
 *
 * The column SQL must match exactly what Room generates for [DownloadEntity]
 * or Room's runtime schema validation throws on first open: non-null Kotlin
 * properties → `NOT NULL`, nullable → no constraint, the index name follows
 * Room's `index_<table>_<column>` convention.
 */
val MIGRATION_5_6: Migration = object : Migration(5, 6) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `downloads` (
                `downloadId` TEXT NOT NULL,
                `fileId` TEXT NOT NULL,
                `versionId` TEXT NOT NULL,
                `displayName` TEXT NOT NULL,
                `state` TEXT NOT NULL,
                `bytesDownloaded` INTEGER NOT NULL,
                `totalBytes` INTEGER,
                `localCiphertextPath` TEXT,
                `sizeBytes` INTEGER,
                `createdAt` INTEGER NOT NULL,
                `lastAccessedAt` INTEGER,
                `errorReason` TEXT,
                PRIMARY KEY(`downloadId`)
            )
            """.trimIndent()
        )
        connection.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_downloads_fileId` ON `downloads` (`fileId`)"
        )
    }
}
