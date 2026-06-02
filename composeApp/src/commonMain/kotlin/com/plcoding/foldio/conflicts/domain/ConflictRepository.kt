package com.plcoding.foldio.conflicts.domain

import com.plcoding.foldio.core.domain.util.Result
import kotlinx.coroutines.flow.Flow

/**
 * Domain interface for the conflict store. R4 scope was the data-layer stub —
 * the SSE dispatcher upserts on `FILE_VERSION_CONFLICT_DETECTED` and deletes
 * on `FILE_VERSION_CONFLICT_RESOLVED`.
 *
 * W5' extends it with the resolution surface that the
 * `ConflictResolutionDialog` calls:
 *  - [keepMine], [keepTheirs], [keepBoth] for the D1 EditEdit branch.
 *    These hit the three `/resolve/*` endpoints documented in
 *    `docs/backend-api/10-conflict-resolution.md`.
 *  - [discardLocal], [saveAsNew] for the D2 DeletedElsewhere branch.
 *    Client-side only — D2 conflicts are synthesized client-side from
 *    `FILE_DELETED` SSE events when a pending update-upload exists, and the
 *    server has no resolve endpoint for them (the file is already gone
 *    server-side).
 */
interface ConflictRepository {

    suspend fun upsertConflict(conflict: ConflictRecord)

    suspend fun deleteConflict(fileId: String)

    fun observeConflicts(): Flow<List<ConflictRecord>>

    /**
     * KEEP_MINE — promote the user's version to current via
     * `POST /resolve/keep-mine`. Compare-and-swap; surfaces
     * [ConflictResolutionError.VersionMismatch] on 409 stale-base. The
     * SSE `FILE_VERSION_CONFLICT_RESOLVED` clears the local conflict row.
     */
    suspend fun keepMine(
        fileId: String,
        baseVersionId: String,
        mineVersionId: String,
    ): Result<Unit, ConflictResolutionError>

    /**
     * KEEP_THEIRS — drop the user's pending version via
     * `POST /resolve/keep-theirs`. Validation only on the server. The
     * pending [PendingUploadEntity] (if any) is cancelled and removed
     * locally so the user's queued upload doesn't keep retrying against
     * a server-side state that's no longer relevant. The user's lost
     * `FileVersion` is preserved in version history per Constitution §XIII
     * and can be restored / deleted later.
     */
    suspend fun keepTheirs(
        fileId: String,
        baseVersionId: String,
    ): Result<Unit, ConflictResolutionError>

    /**
     * KEEP_BOTH — orchestrates `POST /resolve/keep-both` + a brand-new
     * background upload of the user's plaintext version under a fresh
     * `fileId` via [com.plcoding.foldio.upload.domain.BackgroundUploadScheduler].
     *
     * Returns `Result.Success(Unit)` as soon as the re-upload is ENQUEUED
     * (the Worker pipeline drives the actual chunked upload). The conflict
     * row clears on the SSE `FILE_VERSION_CONFLICT_RESOLVED(KEEP_BOTH,
     * FINALIZED)` after the upload completes server-side; the new file
     * surfaces via the standard `ITEM_CREATED` SSE.
     */
    suspend fun keepBoth(
        fileId: String,
        baseVersionId: String,
        mineVersionId: String,
    ): Result<Unit, ConflictResolutionError>

    /**
     * D2 "Discard" — cancels the pending update-upload for [fileId] (if
     * in-flight), wipes the cached plaintext / pending row, and deletes
     * the local conflict row. No server call — the file is already gone
     * server-side and `/resolve/*` would return 404.
     */
    suspend fun discardLocal(
        fileId: String,
    ): Result<Unit, ConflictResolutionError>

    /**
     * D2 "Save as new" — enqueues a brand-new upload (`baseVersionId = null`,
     * `keepBothToken = null`) under a fresh `fileId` with the display name
     * `"{original} (recovered)"`, cancels the now-stale pending update-upload,
     * and deletes the local conflict row. No server `/resolve/*` call — the
     * file is gone server-side.
     */
    suspend fun saveAsNew(
        fileId: String,
    ): Result<Unit, ConflictResolutionError>
}
