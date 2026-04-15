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
