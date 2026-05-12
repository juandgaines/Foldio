package com.plcoding.foldio.core.database

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `items` (
                `id` TEXT NOT NULL PRIMARY KEY,
                `name` TEXT NOT NULL,
                `type` TEXT NOT NULL,
                `parentId` TEXT,
                `mimeType` TEXT,
                `sizeBytes` INTEGER,
                `currentVersionId` TEXT,
                `createdAt` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }
}

/**
 * Adds the indices flagged during PR #12 review — every paging query / JOIN /
 * REFRESH scope filters by `parentId`, and `getRecents` orders by `updatedAt`.
 * Without these indices SQLite full-scans the `items` table for every operation.
 */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_items_parentId` ON `items` (`parentId`)"
        )
        connection.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_items_updatedAt` ON `items` (`updatedAt`)"
        )
    }
}

/**
 * UPG-002 R3 (UPG-002-009 / -010): rewrite the `items.type` discriminator
 * from the legacy `"FILE"` string to `"REGULAR"`. The backend renamed the
 * enum value (FILE -> REGULAR) and the domain enum + DTO mapping follow
 * suit; this migration brings the cache forward so post-upgrade reads
 * don't see the old string at all.
 *
 * Folder rows are left untouched — `"FOLDER"` is unchanged, and the
 * `ORDER BY CASE WHEN type='FOLDER' THEN 0 ELSE 1 END` clause in
 * `ItemDao.pagingSource` continues to put folders first (UPG-002-010).
 *
 * `parseFileType` still maps `"FILE"` -> `FileType.REGULAR` as a
 * defensive dual-read for the short window where the app may run on
 * a device where the migration hasn't executed yet (e.g. crash on
 * first launch after upgrade).
 */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("UPDATE `items` SET `type` = 'REGULAR' WHERE `type` = 'FILE'")
    }
}
