package com.plcoding.foldio.conflicts.data.database

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * `fileId` is the primary key — one row per file in conflict, with upsert
 * semantics enforced by the PK constraint (UPG-R4-011). Room auto-indexes
 * primary-key columns, so no explicit `@Index` is needed for the
 * `deleteConflict(fileId)` and upsert lookups R4 performs.
 */
@Entity(tableName = "conflicts")
data class ConflictEntity(
    @PrimaryKey val fileId: String,
    val mineVersionId: String?,
    val theirsVersionId: String,
    val kind: String?,
    val status: String,
    val detectedAt: String,
    val mineDeviceName: String?,
    val theirsDeviceName: String?,
    val mineSizeBytes: Long?,
    val theirsSizeBytes: Long?,
)
