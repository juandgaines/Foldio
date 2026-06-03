package com.plcoding.foldio.core.database.migrations

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * v9 → v10 migration: introduces the detection-kind discriminator on the
 * `conflicts` table so we can model the W5' D2 "DeletedElsewhere" path
 * alongside the original D1 "EditEdit" path.
 *
 * Two column changes for one logical alter:
 *  1. `theirsVersionId TEXT NOT NULL` becomes `theirsVersionId TEXT NULL` —
 *     DeletedElsewhere conflicts have no remote version.
 *  2. New `detectionKind TEXT NOT NULL DEFAULT 'EDIT_EDIT'` — backfilled to
 *     EDIT_EDIT for every pre-v10 row (R4 only modeled D1).
 *
 * SQLite doesn't support `ALTER COLUMN ... DROP NOT NULL`, so we use the
 * canonical "rename + create new + copy + drop + rename" pattern.
 *
 * `items` and other tables are unchanged — only `conflicts` is rewritten. Per
 * [[feedback_room_migration_collision]] this is the ONLY migration shipped at
 * v10; `pending_uploads.keepBothToken` was added by `Migration_3_4` and is
 * unrelated.
 *
 * **Source set:** `core/database/migrations/` (EXT-019). Migrations are
 * referenced from `FoldioDatabase`/`CoreModule` — co-locating them with the
 * `core/database/` package keeps `core` from reaching into a feature module
 * for the migration list.
 */
val MIGRATION_9_10: Migration = object : Migration(9, 10) {
    override fun migrate(connection: SQLiteConnection) {
        // 1) Rename the old table aside so we can drop into the new schema.
        connection.execSQL("ALTER TABLE `conflicts` RENAME TO `conflicts_v9`")

        // 2) Create the v10 schema. Column order must match the @Entity declaration
        //    so Room's identityHash matches what the compiled @Database expects.
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `conflicts` (" +
                "`fileId` TEXT NOT NULL, " +
                "`mineVersionId` TEXT, " +
                "`theirsVersionId` TEXT, " +
                "`detectionKind` TEXT NOT NULL, " +
                "`kind` TEXT, " +
                "`status` TEXT NOT NULL, " +
                "`detectedAt` TEXT NOT NULL, " +
                "`mineDeviceName` TEXT, " +
                "`theirsDeviceName` TEXT, " +
                "`mineSizeBytes` INTEGER, " +
                "`theirsSizeBytes` INTEGER, " +
                "PRIMARY KEY(`fileId`))"
        )

        // 3) Copy existing rows. Every pre-v10 row was an EditEdit conflict (R4
        //    only modeled the D1 path), so we backfill detectionKind = 'EDIT_EDIT'
        //    unconditionally. The old NOT NULL theirsVersionId carries over as-is.
        connection.execSQL(
            "INSERT INTO `conflicts` " +
                "(`fileId`, `mineVersionId`, `theirsVersionId`, `detectionKind`, " +
                "`kind`, `status`, `detectedAt`, `mineDeviceName`, `theirsDeviceName`, " +
                "`mineSizeBytes`, `theirsSizeBytes`) " +
                "SELECT `fileId`, `mineVersionId`, `theirsVersionId`, 'EDIT_EDIT', " +
                "`kind`, `status`, `detectedAt`, `mineDeviceName`, `theirsDeviceName`, " +
                "`mineSizeBytes`, `theirsSizeBytes` " +
                "FROM `conflicts_v9`"
        )

        // 4) Drop the renamed legacy table.
        connection.execSQL("DROP TABLE `conflicts_v9`")
    }
}
