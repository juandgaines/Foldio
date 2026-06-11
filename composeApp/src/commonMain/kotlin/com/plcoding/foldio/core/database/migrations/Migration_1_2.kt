package com.plcoding.foldio.core.database.migrations

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * v1 → v2 migration: adds the `conflicts` table for UPG-R4. The `items` and
 * `remote_keys` tables are unchanged. Non-destructive — losing v1 cached items
 * would force a full network refresh and break offline browsing (per CLAUDE.md
 * §Offline).
 *
 * The CREATE TABLE statement matches the schema Room generates for
 * [ConflictEntity] (`fileId TEXT PRIMARY KEY NOT NULL`, ten total columns).
 */
val MIGRATION_1_2: Migration = object : Migration(1, 2) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `conflicts` (" +
                "`fileId` TEXT NOT NULL, " +
                "`mineVersionId` TEXT, " +
                "`theirsVersionId` TEXT NOT NULL, " +
                "`kind` TEXT, " +
                "`status` TEXT NOT NULL, " +
                "`detectedAt` TEXT NOT NULL, " +
                "`mineDeviceName` TEXT, " +
                "`theirsDeviceName` TEXT, " +
                "`mineSizeBytes` INTEGER, " +
                "`theirsSizeBytes` INTEGER, " +
                "PRIMARY KEY(`fileId`))"
        )
    }
}
