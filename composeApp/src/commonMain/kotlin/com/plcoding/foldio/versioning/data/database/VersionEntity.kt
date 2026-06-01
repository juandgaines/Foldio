package com.plcoding.foldio.versioning.data.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One row per file version, keyed by the server-assigned `versionId`. Backs
 * the cache-first `VersionRepository.observeVersions(fileId)` flow so the
 * version-history screen renders the last-fetched list on the first frame
 * (REL-001, AC-005-008) — opening the list while offline shows the cached
 * rows without a network call (OFF-001).
 *
 * Indexed on [fileId] so the per-file flow query (`WHERE fileId = ? ORDER BY
 * versionNumber DESC`) is an index seek, not a table scan.
 *
 * Stored columns mirror `FileVersionDto` from `docs/backend-api/06-versions.md`:
 *
 *  - [versionId] — server UUID, PK; upserts are idempotent on burst SSE events.
 *  - [fileId] — owning file UUID, indexed for the per-file query.
 *  - [versionNumber] — monotonic Int (1, 2, 3, …); list order is DESC.
 *  - [sizeBytes] — encrypted-envelope byte count (NOT the value rendered in
 *    the UI; use [plaintextSize] for that).
 *  - [plaintextSize] — cleartext byte count, surfaced in the version row.
 *  - [chunkSize] / [chunkCount] — used to compute Range offsets for
 *    decrypt-on-access (R5.4 / ADR-019) when previewing a past version.
 *  - [createdAt] — epoch millis (kotlin.time.Instant is mapped via
 *    `.toEpochMilliseconds()` at the DTO boundary).
 *  - [deviceName] — nullable per the DTO; presentation falls back to a stable
 *    string (AC-005-005 / ERR-001).
 *  - [isPinned] — protected from bulk cleanup.
 *  - [isCurrent] — true for exactly one row per file at a time.
 *
 * The whole `FoldioDatabase` is SQLCipher-encrypted at rest, so these
 * structure columns are encrypted on disk per CLAUDE.md §Security.
 *
 * Versions are server-canonical and re-downloadable — the v6→v7 migration
 * uses a plain `CREATE TABLE` (no data to preserve on first run); a future
 * column addition would need a real migration.
 */
@Entity(
    tableName = "versions",
    indices = [Index(value = ["fileId"])],
)
data class VersionEntity(
    @PrimaryKey val versionId: String,
    val fileId: String,
    val versionNumber: Int,
    val sizeBytes: Long,
    val plaintextSize: Long,
    val chunkSize: Int,
    val chunkCount: Int,
    val createdAt: Long,
    val deviceName: String?,
    val isPinned: Boolean,
    val isCurrent: Boolean,
    /**
     * Per-version DEK envelope (ADR-023) — base64-encoded, non-null. Carried
     * so the version-history screen can decrypt a past version offline (from
     * the at-rest cache) without re-issuing the download-url call.
     *
     * Nullable for the v7→v8 schema migration: rows persisted pre-migration
     * carry `null` and surface as decryption failures (the user re-fetches
     * the version-list to repopulate). For a greenfield backend rollout
     * there should be no pre-migration data.
     */
    val wrappedDek: String?,
)
