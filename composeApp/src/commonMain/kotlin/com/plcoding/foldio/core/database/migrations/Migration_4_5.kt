package com.plcoding.foldio.core.database.migrations

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * v4 → v5 migration: adds the nullable `lastErrorCode` column to
 * `pending_uploads` for the W5a durable Sync activity feed (ADR-017).
 *
 * Non-destructive `ALTER TABLE … ADD COLUMN` — every existing
 * `pending_uploads` row keeps its data and gets `lastErrorCode = NULL`
 * (matching the entity default), so an in-flight upload session that
 * survives the app upgrade resumes unchanged. All other tables are
 * untouched (offline browsing / history continue to work).
 *
 * The column is `TEXT` (nullable) to mirror the entity's
 * `lastErrorCode: String? = null`. Room generates the column without a
 * `DEFAULT` clause for a `null`-defaulted Kotlin property, so this manual
 * statement also omits it — the absence of a value on insert is NULL.
 */
val MIGRATION_4_5: Migration = object : Migration(4, 5) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "ALTER TABLE `pending_uploads` ADD COLUMN `lastErrorCode` TEXT"
        )
    }
}
