package com.plcoding.foldio.filemanagement.data.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Indices:
 * - `parentId` — every paging query, `clearByParent`, and the RemoteKeys JOIN filters
 *   by this column. Without the index SQLite full-scans `items` each time.
 * - `updatedAt` — `getRecents` orders by this descending; without the index we full-scan
 *   + sort in memory.
 */
@Entity(
    tableName = "items",
    indices = [
        Index("parentId"),
        Index("updatedAt"),
    ],
)
data class ItemEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: String,
    val parentId: String?,
    val mimeType: String?,
    val sizeBytes: Long?,
    val currentVersionId: String?,
    val createdAt: Long,
    val updatedAt: Long,
)
