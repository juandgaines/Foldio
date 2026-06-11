package com.plcoding.foldio.core.database.migrations

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * v6 → v7 migration: creates the `versions` table for the file-versioning
 * cache (AC-005).
 *
 * Purely additive — `CREATE TABLE` + `CREATE INDEX`, no existing table is
 * touched. `IF NOT EXISTS` makes the migration idempotent.
 *
 * The column SQL must match exactly what Room generates for [VersionEntity]
 * or Room's runtime schema validation throws on first open: non-null Kotlin
 * properties → `NOT NULL`, nullable → no constraint, the index name follows
 * Room's `index_<table>_<column>` convention.
 */
val MIGRATION_6_7: Migration = object : Migration(6, 7) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `versions` (
                `versionId` TEXT NOT NULL,
                `fileId` TEXT NOT NULL,
                `versionNumber` INTEGER NOT NULL,
                `sizeBytes` INTEGER NOT NULL,
                `plaintextSize` INTEGER NOT NULL,
                `chunkSize` INTEGER NOT NULL,
                `chunkCount` INTEGER NOT NULL,
                `createdAt` INTEGER NOT NULL,
                `deviceName` TEXT,
                `isPinned` INTEGER NOT NULL,
                `isCurrent` INTEGER NOT NULL,
                PRIMARY KEY(`versionId`)
            )
            """.trimIndent()
        )
        connection.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_versions_fileId` ON `versions` (`fileId`)"
        )
    }
}
