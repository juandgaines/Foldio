package com.plcoding.foldio.conflicts.data.database

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * `fileId` is the primary key — one row per file in conflict, with upsert
 * semantics enforced by the PK constraint (UPG-R4-011). Room auto-indexes
 * primary-key columns, so no explicit `@Index` is needed for the
 * `deleteConflict(fileId)` and upsert lookups R4 performs.
 *
 * ## W5' schema (v9 → v10)
 *
 * Splits the original `theirsVersionId: String` (NOT NULL) into a typed pair:
 *  - [detectionKind] — `"EDIT_EDIT"` or `"DELETED_ELSEWHERE"` per
 *    `ConflictRecord.Companion.DETECTION_*`. Migration_9_10 backfills existing
 *    rows with the EDIT_EDIT default (R4 only modeled the D1 path).
 *  - [theirsVersionId] — now nullable; null for `DELETED_ELSEWHERE`, non-null
 *    for `EDIT_EDIT`. The mapper enforces this invariant at the domain boundary.
 *
 * ## EXT-014 schema (v10 → v11)
 *
 * Adds the [minePlatform] column — nullable `DevicePlatform.name`-encoded
 * String. Populated only on the D2 synthesis path so the presentation layer
 * can resolve a localized device label; null on the D1 path where the
 * backend-supplied [mineDeviceName] is authoritative. `MIGRATION_10_11` is
 * a pure `ALTER TABLE ... ADD COLUMN` — existing rows default to NULL
 * (the D1 backend-string semantics).
 */
@Entity(tableName = "conflicts")
data class ConflictEntity(
    @PrimaryKey val fileId: String,
    val mineVersionId: String?,
    val theirsVersionId: String?,
    val detectionKind: String,
    val kind: String?,
    val status: String,
    val detectedAt: String,
    val mineDeviceName: String?,
    val theirsDeviceName: String?,
    val mineSizeBytes: Long?,
    val theirsSizeBytes: Long?,
    val minePlatform: String? = null,
)
