package com.plcoding.foldio.core.database.migrations

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * v10 → v11 migration: adds the `minePlatform` column to the `conflicts`
 * table for EXT-014.
 *
 * Pure additive change — a single `ALTER TABLE ... ADD COLUMN`. The new
 * column is nullable `TEXT`; existing rows default to NULL which the
 * `ConflictEntityMapper.toDomain` mapper interprets as "no structured
 * platform, fall back to the D1 backend-supplied `mineDeviceName`
 * string". This preserves the wire-string semantics for every pre-v11
 * row (all of which predate the D2-platform synthesis path's switch
 * away from hardcoded English labels).
 *
 * SQLite's ALTER TABLE ADD COLUMN is well-supported and does not require
 * the rename + create + copy + drop dance used by `MIGRATION_9_10` (which
 * had to drop a NOT NULL constraint — a structural change SQLite
 * doesn't support in-place).
 *
 * **Source set:** `core/database/migrations/` (EXT-019). Migrations are
 * referenced from `FoldioDatabase`/`CoreModule` — co-locating them with the
 * `core/database/` package keeps `core` from reaching into a feature module
 * for the migration list.
 */
val MIGRATION_10_11: Migration = object : Migration(10, 11) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "ALTER TABLE `conflicts` ADD COLUMN `minePlatform` TEXT"
        )
    }
}
