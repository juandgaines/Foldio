package com.plcoding.foldio.core.database.migrations

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * v8 → v9 migration: adds the `wrappedDek` column to the `downloads` table so
 * the External-Edit cache-hit decrypt path (issue #188) can recover the
 * per-version DEK locally instead of issuing an extra `GET /download-url`
 * round-trip every time the user opens a cached file in an editor.
 *
 * Greenfield rollout — same shape as the v7→v8 migration that introduced
 * `wrappedDek` on `pending_uploads` and `versions` (ADR-023, PR #189):
 * `NOT NULL DEFAULT ''`. Any rows that existed pre-migration get the empty
 * string; on read those rows route through the network leg of
 * `ExternalEditCoordinator.resolvePlaintext` (the legacy fallback that fetches
 * `wrappedDek` from `/download-url`), so the user does NOT lose their cached
 * download — only the cache-hit shortcut is unavailable until the row is
 * re-cached on the next download.
 */
val MIGRATION_8_9: Migration = object : Migration(8, 9) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "ALTER TABLE `downloads` ADD COLUMN `wrappedDek` TEXT NOT NULL DEFAULT ''"
        )
    }
}
