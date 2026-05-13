package com.plcoding.foldio.conflicts.domain

/**
 * Domain representation of a single open or in-flight file-version conflict.
 *
 * Persisted in the Room `conflicts` table; one row per [fileId] (PK + upsert
 * semantics — receiving `FILE_VERSION_CONFLICT_DETECTED` twice for the same file
 * replaces the row rather than inserting a duplicate per UPG-R4-011).
 *
 * Pure data type — no Room or kotlinx.serialization annotations live here per
 * `kmp-architecture` domain-layer constraints.
 */
data class ConflictRecord(
    val fileId: String,
    val mineVersionId: String?,
    val theirsVersionId: String,
    val kind: String?,
    val status: String,
    val detectedAt: String,
    val mineDeviceName: String?,
    val theirsDeviceName: String?,
    val mineSizeBytes: Long?,
    val theirsSizeBytes: Long?,
) {
    companion object {
        const val STATUS_DETECTED = "DETECTED"
        const val STATUS_RESOLVING = "RESOLVING"
        const val STATUS_RESOLVED = "RESOLVED"
    }
}
