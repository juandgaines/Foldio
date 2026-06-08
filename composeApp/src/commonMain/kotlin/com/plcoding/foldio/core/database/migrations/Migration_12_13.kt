package com.plcoding.foldio.core.database.migrations

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * v12 → v13 migration: creates the `edit_envelope_cache` table (ADR-026).
 *
 * The warm-cache table is a **new** table holding metadata for ciphertext
 * envelopes that live transiently on disk under `cacheDir` (Android) /
 * `NSCachesDirectory` (iOS). No foreign keys, no relations to other tables
 * — the row's lifetime is decoupled from any owning entity. Tied to a
 * specific `(fileId, versionId)` so a single file with multiple cached
 * versions has multiple rows.
 *
 * Pure additive change — a single `CREATE TABLE` statement with the
 * composite primary key. SQLite generates the implicit ROWID index off the
 * PK columns so `byFileVersion(fileId, versionId)` lookups are an index
 * seek. No additional explicit indexes — `lastAccessedAt`-ordered sweeps
 * read the full row set anyway (the sweeper iterates everything).
 *
 * Schema mirrors [com.plcoding.foldio.externaledit.data.database.EditEnvelopeEntity].
 * Match Room's NOT NULL inference for non-nullable Kotlin types and the
 * absence of `defaultValue` clauses (new table; no backfill needed).
 *
 * **Source set:** `core/database/migrations/` — co-located with sibling
 * migrations. Registered in `coreModule` alongside the v11→v12 entry.
 */
val MIGRATION_12_13: Migration = object : Migration(12, 13) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `edit_envelope_cache` (
                `fileId` TEXT NOT NULL,
                `versionId` TEXT NOT NULL,
                `wrappedDek` TEXT NOT NULL,
                `byteSize` INTEGER NOT NULL,
                `lastAccessedAt` INTEGER NOT NULL,
                `createdAt` INTEGER NOT NULL,
                PRIMARY KEY(`fileId`, `versionId`)
            )
            """.trimIndent()
        )
    }
}
