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
 *    These hit the three resolve endpoints documented in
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
     * server-side and any resolve call would return 404.
     */
    suspend fun discardLocal(
        fileId: String,
    ): Result<Unit, ConflictResolutionError>

    /**
     * D2 "Save as new" — enqueues a brand-new upload (`baseVersionId = null`,
     * `keepBothToken = null`) under a fresh `fileId` with the display name
     * `"{original} (recovered)"`, cancels the now-stale pending update-upload,
     * and deletes the local conflict row. No server resolve call — the
     * file is gone server-side.
     */
    suspend fun saveAsNew(
        fileId: String,
    ): Result<Unit, ConflictResolutionError>

    /**
     * D2 client-side synthesis. Cross-references `PendingUploadQuery` and, if
     * a pending update-upload exists for [fileId] (`baseVersionId != null`),
     * upserts a `ConflictRecord` with `Detection.DeletedElsewhere` so the
     * user sees an actionable Discard / Save-as-new dialog.
     *
     * Single helper for all three D2 triggers:
     *  - Path X — live SSE `ITEM_DELETED` (called from `SyncEventDispatcher`).
     *  - Path II — `POST /uploads/initiate` returns 404 with
     *    `baseVersionId != null && keepBothToken == null` (called from
     *    `UploadRepositoryImpl` initiate / re-initiate sites).
     *  - Path III — `FULL_SYNC_REQUIRED` catch-up reconcile: per pending
     *    fileId, `GET /files/{id}` returns 404 (called from
     *    `SyncEventDispatcher.handleFullSync`).
     *
     * Returns:
     *  - `Result.Success(ConflictStatus.CONFLICT)` — a row was synthesized.
     *  - `Result.Success(ConflictStatus.NO_CONFLICT)` — skipped (no pending
     *    row, or the pending row's `baseVersionId` is null).
     *  - `Result.Failure(...)` — only on a true error (e.g., DB throw —
     *    extremely unlikely; mapped to [ConflictResolutionError.Unknown]).
     *
     * De-dup is implicit via the `conflicts` table PK on `fileId` + `@Upsert`
     * — duplicate calls across the three trigger paths overwrite the same
     * row with semantically identical data.
     */
    suspend fun synthesizeDeletedElsewhere(
        fileId: String,
    ): Result<ConflictStatus, ConflictResolutionError>

    /**
     * D1 EditEdit client-side synthesis from a 409 `FILE_VERSION_CONFLICT`
     * response body. Writes a `ConflictRecord` to Room with
     * `Detection.EditEdit(theirsVersionId)` so the Sync screen surfaces the
     * conflict **immediately** off the 409 — the user no longer waits for the
     * SSE `FILE_VERSION_CONFLICT_DETECTED` round-trip to surface the row on
     * their own device. The SSE handler still drives cross-device fan-out
     * unchanged; when it eventually arrives on the conflicted device, the
     * upsert refreshes the same row by `fileId` PK (semantically identical
     * data — backend fanned out the same wire payload).
     *
     * Called from `UploadRepositoryImpl` at the `/uploads/initiate` and
     * `/uploads/{id}/complete` failure paths when the typed error is
     * `UploadErrorCode.VersionConflict` AND the response body carries the
     * structured `conflictDetected` block (spec-015+ servers always do; older
     * servers fall back to the SSE-only path which still works via the
     * dispatcher).
     *
     * Fire-and-forget at the call site — synthesis failure must NOT mask the
     * upload error.
     *
     * @param fileId            target file the upload was hitting
     * @param theirsVersionId   the server's current version (the side the
     *                          server kept; non-null per the 409 contract)
     * @param mineVersionId     the local pending version (often null at
     *                          initiate-stage 409 — the client hadn't minted
     *                          one yet)
     * @param mineDeviceName    free-form device label for the local side
     *                          (often null at initiate-stage 409)
     * @param theirsDeviceName  free-form device label for the server side
     *                          (e.g. "Pixel 7", "iPhone 14 Pro")
     * @param mineSizeBytes     plaintext size the client tried to upload
     * @param theirsSizeBytes   plaintext size of the server's current version
     */
    suspend fun recordEditEditConflict(
        fileId: String,
        theirsVersionId: String,
        mineVersionId: String?,
        mineDeviceName: String?,
        theirsDeviceName: String?,
        mineSizeBytes: Long?,
        theirsSizeBytes: Long?,
    ): Result<Unit, ConflictResolutionError>
}
