package com.plcoding.foldio.filemanagement.data.database

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * v2 → v3 migration: adds the `recent_searches` table for W6 search recents.
 * `items`, `remote_keys`, and `conflicts` are unchanged. Non-destructive — losing
 * cached items here would force a network refresh and break offline browsing
 * (CLAUDE.md §Offline).
 *
 * The CREATE TABLE + CREATE INDEX strings match the schema Room generates for
 * [RecentSearchEntity] (single TEXT primary key + lastUsedAt INTEGER + index on
 * lastUsedAt). Any drift here means a runtime schema mismatch on next launch.
 */
val MIGRATION_2_3: Migration = object : Migration(2, 3) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `recent_searches` (" +
                "`query` TEXT NOT NULL, " +
                "`lastUsedAt` INTEGER NOT NULL, " +
                "PRIMARY KEY(`query`))"
        )
        connection.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_recent_searches_lastUsedAt` " +
                "ON `recent_searches` (`lastUsedAt`)"
        )
    }
}
