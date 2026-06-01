package com.plcoding.foldio.upload.data.database

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * v7 → v8 migration: adds the nullable `wrappedDek` column to
 * `pending_uploads` and to `versions` for the per-version DEK envelope model
 * (ADR-023).
 *
 * Non-destructive `ALTER TABLE … ADD COLUMN` — every existing row keeps its
 * data and gets `wrappedDek = NULL` (matching the entity nullability). All
 * other tables are untouched (offline browsing / history continue to work).
 *
 * The columns are `TEXT` (nullable) to mirror the entities'
 * `wrappedDek: String?` fields. Pre-migration `pending_uploads` rows surface
 * as `SessionExpired` on resume (the worker has no DEK to encrypt under,
 * forcing the user to re-pick the file). Pre-migration `versions` rows
 * surface as decrypt failures (the user re-fetches the version list to
 * repopulate). For a greenfield backend rollout there should be no
 * pre-migration data — this is the defensive "schema bump survives app
 * upgrade" shape per AC-DEK-UPLOAD-004.
 */
val MIGRATION_7_8: Migration = object : Migration(7, 8) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "ALTER TABLE `pending_uploads` ADD COLUMN `wrappedDek` TEXT"
        )
        connection.execSQL(
            "ALTER TABLE `versions` ADD COLUMN `wrappedDek` TEXT"
        )
    }
}
