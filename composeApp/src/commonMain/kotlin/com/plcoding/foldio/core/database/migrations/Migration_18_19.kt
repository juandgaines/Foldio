package com.plcoding.foldio.core.database.migrations

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * v18 → v19 migration (ADR-038): adds `export_jobs.localDek`, the per-job DEK sealed under
 * the device key. Rows queued before the upgrade get `''` and fail cleanly at decrypt.
 * Also creates `external_edit_keys`; a save-back queued before the upgrade has no row, so
 * its Worker keeps the temp until the next edit-open prepares one.
 */
val MIGRATION_18_19: Migration = object : Migration(18, 19) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "ALTER TABLE `export_jobs` ADD COLUMN `localDek` TEXT NOT NULL DEFAULT ''",
        )
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `external_edit_keys` (" +
                "`docId` TEXT NOT NULL, `wrappedDek` TEXT NOT NULL, `localDek` TEXT NOT NULL, " +
                "`createdAt` INTEGER NOT NULL, PRIMARY KEY(`docId`))",
        )
    }
}
