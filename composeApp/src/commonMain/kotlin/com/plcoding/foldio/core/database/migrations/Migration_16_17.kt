package com.plcoding.foldio.core.database.migrations

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * v16 → v17 migration: adds the nullable `versionNumber` column to the
 * `downloads` table (#162 Unit 4 — Offline Files version label).
 *
 * Pure additive change — a single `ALTER TABLE ... ADD COLUMN` adding a
 * *nullable* `INTEGER` column (no `DEFAULT` needed: existing rows backfill to
 * `NULL`, matching the entity-level `versionNumber: Int?`). `versionNumber`
 * carries the monotonic display number (1, 2, 3, …) of the cached version so
 * the Offline Files row can render `· v{N} ·`; it is best-effort and null for
 * any pre-migration row (DUR-003 — existing `downloads` rows survive, they just
 * render without the version segment until re-pinned).
 *
 * SQLite's `ALTER TABLE ADD COLUMN` of a nullable column is supported in-place
 * and does not need the rename + create + copy + drop dance used by
 * `MIGRATION_9_10`; mirrors the sibling `MIGRATION_13_14` (`partialPath`).
 *
 * **Source set:** `core/database/migrations/` — co-located with the rest of the
 * database migrations and registered in `coreModule` (after `MIGRATION_15_16`).
 */
val MIGRATION_16_17: Migration = object : Migration(16, 17) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "ALTER TABLE `downloads` ADD COLUMN `versionNumber` INTEGER"
        )
    }
}
