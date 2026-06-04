package com.plcoding.foldio.core.database.migrations

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * v11 → v12 migration: adds the `status` column to the `pending_uploads`
 * table (ADR-025).
 *
 * Pure additive change — a single `ALTER TABLE ... ADD COLUMN` with a
 * `DEFAULT 'IN_FLIGHT'` clause so every pre-existing row backfills to the
 * normal in-flight state (the only state pre-v12 rows could have been in —
 * `AWAITING_CONFLICT_RESOLUTION` did not exist before this migration). The
 * column is `TEXT NOT NULL DEFAULT 'IN_FLIGHT'`, matching the entity-level
 * `@ColumnInfo(name = "status", defaultValue = "'IN_FLIGHT'")`.
 *
 * SQLite's `ALTER TABLE ADD COLUMN` is well-supported and does not need
 * the rename + create + copy + drop dance used by `MIGRATION_9_10`.
 *
 * **Source set:** `core/database/migrations/` — co-located with the rest of
 * the database migrations and referenced from `coreModule` (alongside the
 * v10→v11 migration). The migration is independent of feature-module
 * loading so it never deadlocks app startup.
 */
val MIGRATION_11_12: Migration = object : Migration(11, 12) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "ALTER TABLE `pending_uploads` ADD COLUMN `status` TEXT NOT NULL DEFAULT 'IN_FLIGHT'"
        )
    }
}
