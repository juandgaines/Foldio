package com.plcoding.foldio.core.database.migrations

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * v3 → v4 migration: adds the `pending_uploads` table for R5.1 resume support.
 *
 * Stacks on top of [MIGRATION_2_3][com.plcoding.foldio.core.database.migrations.MIGRATION_2_3]
 * (recent_searches added in v3 by W6 Search). Non-destructive — existing
 * `items`, `remote_keys`, `conflicts`, and `recent_searches` rows are untouched
 * so offline browsing of previously cached folders + history continues to work
 * (per CLAUDE.md §Offline).
 *
 * The CREATE TABLE statement matches the schema Room generates for
 * [PendingUploadEntity] (`uploadId TEXT PRIMARY KEY NOT NULL`, 16 total
 * columns). The single `(fileId)` index matches the entity's `@Index`.
 */
val MIGRATION_3_4: Migration = object : Migration(3, 4) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `pending_uploads` (" +
                "`uploadId` TEXT NOT NULL, " +
                "`fileId` TEXT NOT NULL, " +
                "`versionId` TEXT NOT NULL, " +
                "`plaintextSize` INTEGER NOT NULL, " +
                "`chunkSize` INTEGER NOT NULL, " +
                "`chunkCount` INTEGER NOT NULL, " +
                "`lastSuccessfulChunk` INTEGER NOT NULL, " +
                "`temporaryCipherFilePath` TEXT NOT NULL, " +
                "`displayName` TEXT NOT NULL, " +
                "`mimeType` TEXT NOT NULL, " +
                "`parentId` TEXT, " +
                "`baseVersionId` TEXT, " +
                "`keepBothToken` TEXT, " +
                "`expectedCiphertextSha256` TEXT NOT NULL, " +
                "`expiresAt` TEXT NOT NULL, " +
                "`createdAt` INTEGER NOT NULL, " +
                "PRIMARY KEY(`uploadId`))"
        )
        connection.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_pending_uploads_fileId` " +
                "ON `pending_uploads` (`fileId`)"
        )
    }
}
