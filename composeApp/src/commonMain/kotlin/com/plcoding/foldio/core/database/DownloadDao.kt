package com.plcoding.foldio.core.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {

    @Upsert
    suspend fun upsert(entity: DownloadEntity)

    /**
     * Idempotent, race-free enqueue (W5b / ADR-027). Inside a single
     * transaction: if no row exists for [entity]'s `fileId`, upserts [entity]
     * and returns `true`; otherwise leaves the existing row untouched and
     * returns `false`.
     *
     * Wrapping the `byFileId` check + `upsert` in one [Transaction] closes the
     * double-tap race where two near-simultaneous "Available offline" taps both
     * read `null`, then both insert — producing two rows / two Workers / two
     * downloaded envelopes for one file. The caller uses the boolean to decide
     * whether to schedule a Worker (only the winner does).
     */
    @Transaction
    suspend fun queueIfAbsent(entity: DownloadEntity): Boolean {
        if (byFileId(entity.fileId) != null) return false
        upsert(entity)
        return true
    }

    /**
     * Reactive view of every tracked download, oldest first. Backs both
     * `DownloadRepository.observeDownloads()` (durable across restart) and the
     * Sync activity feed projection.
     */
    @Query("SELECT * FROM downloads ORDER BY createdAt ASC")
    fun observeAll(): Flow<List<DownloadEntity>>

    /**
     * One-shot lookup by file. Used by `queueDownload` for the idempotency
     * check (skip if already COMPLETED / DOWNLOADING) and by the External-Edit
     * download-gate. Indexed via [DownloadEntity]'s `fileId` index.
     */
    @Query("SELECT * FROM downloads WHERE fileId = :fileId LIMIT 1")
    suspend fun byFileId(fileId: String): DownloadEntity?

    @Query("UPDATE downloads SET lastAccessedAt = :timestamp WHERE fileId = :fileId")
    suspend fun touchLastAccessed(fileId: String, timestamp: Long)

    /**
     * Sum of plaintext sizes across all COMPLETED downloads — the bytes the
     * Offline Files screen manages. Drives the Settings → Storage "Manage
     * offline files" trailing value (Unit 2 / issue #162,
     * `DeviceStorageReport.manageOfflineBytes`).
     *
     * Filters on `COMPLETED` because only completed rows have a cached envelope
     * on disk; in-flight rows have `sizeBytes = NULL`. `COALESCE(..., 0)` so an
     * empty table returns `0`, not `NULL`. The literal `'COMPLETED'` matches
     * [com.plcoding.foldio.downloads.domain.DownloadState.COMPLETED] stored as
     * its enum `name` (see [DownloadEntity.state]).
     */
    @Query("SELECT COALESCE(SUM(sizeBytes), 0) FROM downloads WHERE state = 'COMPLETED'")
    suspend fun completedSizeBytes(): Long

    /**
     * Updates [DownloadEntity.displayName] if a row exists for [fileId],
     * no-op otherwise. Called by `DownloadsAligner` from the SSE
     * `ITEM_UPDATED` handler so the Offline Files list reflects renames
     * without waiting for a manual evict + re-download.
     *
     * (Phase 6c device triage, issue #150.)
     */
    @Query("UPDATE downloads SET displayName = :displayName WHERE fileId = :fileId")
    suspend fun updateDisplayNameIfPresent(fileId: String, displayName: String)

    @Query("DELETE FROM downloads WHERE fileId = :fileId")
    suspend fun delete(fileId: String)
}
