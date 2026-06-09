package com.plcoding.foldio.core.database.migrations

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * v14 → v15 migration: adds the `refresh_budget` table (Phase J / issue #199).
 *
 * Pure additive change — a single `CREATE TABLE IF NOT EXISTS` for the new
 * proactive-refresh queue. No existing table is touched, so there is no
 * rename + create + copy + drop dance (cf. `MIGRATION_9_10`) and no risk to the
 * populated `items` / `conflicts` / `downloads` / `pending_uploads` user data.
 *
 * The column set mirrors `RefreshBudgetEntity` exactly: `fileId TEXT NOT NULL`
 * PK, `targetVersionId TEXT NOT NULL`, `status TEXT NOT NULL` (the
 * `RefreshBudgetStatus` name string), `lastRefreshAt INTEGER` (nullable epoch
 * ms backing the 5-min rate limit), `createdAt INTEGER NOT NULL`. The NOT NULL /
 * nullable split must match the entity's nullability or Room's schema validation
 * fails at open time.
 *
 * **Source set:** `core/database/migrations/` — co-located with the rest of the
 * database migrations and registered in `coreModule` (after `MIGRATION_13_14`).
 * The migration is independent of feature-module loading so it never deadlocks
 * app startup.
 */
val MIGRATION_14_15: Migration = object : Migration(14, 15) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `refresh_budget` (
                `fileId` TEXT NOT NULL,
                `targetVersionId` TEXT NOT NULL,
                `status` TEXT NOT NULL,
                `lastRefreshAt` INTEGER,
                `createdAt` INTEGER NOT NULL,
                PRIMARY KEY(`fileId`)
            )
            """.trimIndent()
        )
    }
}
