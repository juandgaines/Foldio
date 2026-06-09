package com.plcoding.foldio.core.database.migrations

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * v13 → v14 migration: adds the nullable `partialPath` column to the
 * `downloads` table (W5b / ADR-027).
 *
 * Pure additive change — a single `ALTER TABLE ... ADD COLUMN` adding a
 * *nullable* `TEXT` column (no `DEFAULT` needed: existing rows backfill to
 * `NULL`, matching the entity-level `partialPath: String?`). `partialPath`
 * holds the opaque `file://…` handle to the in-progress `.bin.part` partial
 * download so a resumable Worker download can pick up where it left off after
 * app-kill / reboot; it is null for QUEUED / COMPLETED / FAILED rows and any
 * pre-migration row.
 *
 * SQLite's `ALTER TABLE ADD COLUMN` of a nullable column is supported in-place
 * and does not need the rename + create + copy + drop dance used by
 * `MIGRATION_9_10`.
 *
 * **Source set:** `core/database/migrations/` — co-located with the rest of the
 * database migrations and registered in `coreModule` (after `MIGRATION_12_13`).
 * The migration is independent of feature-module loading so it never deadlocks
 * app startup.
 */
val MIGRATION_13_14: Migration = object : Migration(13, 14) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "ALTER TABLE `downloads` ADD COLUMN `partialPath` TEXT"
        )
    }
}
