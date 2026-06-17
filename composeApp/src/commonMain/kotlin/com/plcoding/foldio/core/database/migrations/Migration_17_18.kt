package com.plcoding.foldio.core.database.migrations

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * v17 → v18 migration: creates the `export_jobs` table backing the iOS
 * background-URLSession Files-Downloads export (#298).
 *
 * Pure additive change — a brand-new table, no existing data touched (DUR-003:
 * existing rows in every other table survive untouched). The column set mirrors
 * [com.plcoding.foldio.core.database.ExportJobEntity] exactly, including the
 * `urlSessionTaskId` index the URLSession delegate seeks on after a relaunch.
 *
 * `NOT NULL` matches the entity's non-null Kotlin types; `cipherPath` and
 * `errorReason` are the only nullable columns (null until the bytes land /
 * a terminal failure). No `DEFAULT` is needed because the table is empty after
 * creation — every row is inserted by the iOS scheduler with all columns set.
 *
 * Although only iOS writes this table, the migration lives in commonMain and is
 * registered in `coreModule` (after `MIGRATION_16_17`) so the Android schema
 * also advances to v18 — Room validates the full schema on both targets and
 * would reject a divergent version.
 *
 * **Source set:** `core/database/migrations/` — co-located with the rest of the
 * database migrations and registered in `coreModule` (after `MIGRATION_16_17`).
 */
val MIGRATION_17_18: Migration = object : Migration(17, 18) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `export_jobs` (
                `jobId` TEXT NOT NULL,
                `fileId` TEXT NOT NULL,
                `versionId` TEXT NOT NULL,
                `displayName` TEXT NOT NULL,
                `mimeType` TEXT NOT NULL,
                `wrappedDek` TEXT NOT NULL,
                `urlSessionTaskId` INTEGER NOT NULL,
                `cipherPath` TEXT,
                `state` TEXT NOT NULL,
                `createdAt` INTEGER NOT NULL,
                `errorReason` TEXT,
                PRIMARY KEY(`jobId`)
            )
            """.trimIndent(),
        )
        connection.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_export_jobs_urlSessionTaskId` " +
                "ON `export_jobs` (`urlSessionTaskId`)",
        )
    }
}
