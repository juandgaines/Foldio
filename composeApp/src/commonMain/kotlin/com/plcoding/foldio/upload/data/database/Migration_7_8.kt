package com.plcoding.foldio.upload.data.database

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * v7 → v8 migration: adds the `preInit` flag to `pending_uploads` for the
 * Edit-save-back-visibility fix (Fix-7, user #10 — the upload row needs to
 * surface in the Sync feed during the encrypt + initiate window, before the
 * server-issued `uploadId` exists).
 *
 * Non-destructive `ALTER TABLE … ADD COLUMN` with a `DEFAULT 0` clause so
 * every existing row from a v7 install (a row that has already passed
 * initiate and is in the Worker / BGTask chunk loop) keeps its data and is
 * implicitly NOT a placeholder. Room emits `INTEGER NOT NULL DEFAULT 0` for
 * a Kotlin `val preInit: Boolean = false`, which is what we mirror here.
 *
 * All other tables are untouched (offline browsing / history / version
 * cache continue to work).
 */
val MIGRATION_7_8: Migration = object : Migration(7, 8) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "ALTER TABLE `pending_uploads` ADD COLUMN `preInit` INTEGER NOT NULL DEFAULT 0"
        )
    }
}
