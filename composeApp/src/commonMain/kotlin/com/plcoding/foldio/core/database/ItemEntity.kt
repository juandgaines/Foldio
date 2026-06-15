package com.plcoding.foldio.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Indices:
 * - `parentId` — every paging query, `clearByParent`, and the RemoteKeys JOIN filters
 *   by this column. Without the index SQLite full-scans `items` each time.
 * - `updatedAt` — `getRecents` orders by this descending; without the index we full-scan
 *   + sort in memory.
 * - `kind` — the file-type filter predicate (`kind = :kindFilter`) on every paging query;
 *   indexed so the filtered read stays index-backed alongside `parentId`.
 */
@Entity(
    tableName = "items",
    indices = [
        Index("parentId"),
        Index("updatedAt"),
        Index("kind"),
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
    /**
     * Persisted `FileKind.wire` (IMAGE/VIDEO/…), computed from [mimeType] at
     * write time so the file-type filter can run locally against the cache.
     * `null` for folders — they are not a `FileKind`, so a non-null `kindFilter`
     * predicate naturally excludes them.
     */
    val kind: String? = null,
)
