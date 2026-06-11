package com.plcoding.foldio.core.database.migrations

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * v7 → v8 migration: adds the `wrappedDek` column to `pending_uploads` and
 * `versions` for the per-version DEK envelope model (ADR-023).
 *
 * Greenfield rollout — `wrappedDek` is `NOT NULL` (matching the entities'
 * non-null `wrappedDek: String` fields). Any rows that existed pre-migration
 * get `''` per the `DEFAULT ''` clause; on read those rows surface as
 * `MALFORMED_ENVELOPE` at decrypt time and the user re-fetches data. The
 * backend ships against pre-production data and the client expects users to
 * clear cache on upgrade — there should be no pre-migration rows in
 * practice.
 */
val MIGRATION_7_8: Migration = object : Migration(7, 8) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "ALTER TABLE `pending_uploads` ADD COLUMN `wrappedDek` TEXT NOT NULL DEFAULT ''"
        )
        connection.execSQL(
            "ALTER TABLE `versions` ADD COLUMN `wrappedDek` TEXT NOT NULL DEFAULT ''"
        )
    }
}
