package com.plcoding.foldio.core.database.migrations

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * v15 → v16 migration: adds the `kind` column + index to the `items` table so
 * the file-type filter (`FileKind`) can run locally against the canonical
 * cache instead of relying on a server round-trip.
 *
 * Pure additive change — `ALTER TABLE ... ADD COLUMN` keeps every existing row
 * (no rename + copy + drop dance, cf. `MIGRATION_9_10`), then a single
 * `CREATE INDEX` matching `ItemEntity`'s `Index("kind")` (Room validates the
 * index name/shape at open time).
 *
 * Backfill is **best-effort** and mirrors the prefix rules in
 * `FileKind.fromMimeType`: existing file rows get a `kind` from their
 * `mimeType` so the filter works immediately after upgrade — without it,
 * pre-migration rows would have `kind = NULL` and a non-null filter would hide
 * them until the next refresh. Folders stay `NULL` (not a `FileKind`). The
 * `CASE` only covers the cheap prefix/exact cases; anything it can't classify
 * lands in `OTHER` and self-heals to the precise value on the next upsert.
 */
val MIGRATION_15_16: Migration = object : Migration(15, 16) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE `items` ADD COLUMN `kind` TEXT")
        connection.execSQL("CREATE INDEX IF NOT EXISTS `index_items_kind` ON `items` (`kind`)")
        connection.execSQL(
            """
            UPDATE `items` SET `kind` = CASE
                WHEN mimeType IS NULL OR TRIM(mimeType) = '' THEN 'OTHER'
                WHEN LOWER(mimeType) LIKE 'image/%' THEN 'IMAGE'
                WHEN LOWER(mimeType) LIKE 'video/%' THEN 'VIDEO'
                WHEN LOWER(mimeType) LIKE 'audio/%' THEN 'AUDIO'
                WHEN LOWER(mimeType) LIKE 'text/%' THEN 'DOCUMENT'
                WHEN LOWER(mimeType) IN (
                    'application/pdf', 'application/rtf', 'application/msword',
                    'application/json', 'application/xml'
                ) THEN 'DOCUMENT'
                WHEN LOWER(mimeType) LIKE '%word%'
                    OR LOWER(mimeType) LIKE '%document%'
                    OR LOWER(mimeType) LIKE '%spreadsheet%'
                    OR LOWER(mimeType) LIKE '%excel%'
                    OR LOWER(mimeType) LIKE '%presentation%'
                    OR LOWER(mimeType) LIKE '%powerpoint%'
                    OR LOWER(mimeType) LIKE '%opendocument%' THEN 'DOCUMENT'
                WHEN LOWER(mimeType) IN (
                    'application/zip', 'application/x-zip-compressed',
                    'application/x-rar-compressed', 'application/vnd.rar',
                    'application/x-7z-compressed', 'application/x-tar',
                    'application/gzip', 'application/x-gzip'
                ) THEN 'ARCHIVE'
                ELSE 'OTHER'
            END
            WHERE type != 'FOLDER'
            """.trimIndent()
        )
    }
}
