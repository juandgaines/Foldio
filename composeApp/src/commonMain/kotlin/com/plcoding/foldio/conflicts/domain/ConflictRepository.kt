package com.plcoding.foldio.conflicts.domain

import com.plcoding.foldio.core.domain.util.Result
import kotlinx.coroutines.flow.Flow

/**
 * Domain interface for the conflict store. R4 scope was the data-layer stub —
 * the SSE dispatcher upserts on `FILE_VERSION_CONFLICT_DETECTED` and deletes
 * on `FILE_VERSION_CONFLICT_RESOLVED`.
 *
 * ADR-025 collapsed resolution to **three client-local paths**, all routed
 * through `/uploads/initiate` (or no server call at all):
 *
 *  - [keepMine] — re-upload preserved temp via `/uploads/initiate` with
 *    `overwrite=true` on the SAME `fileId`. Server skips OCC and advances
 *    `currentVersionId` unconditionally on complete.
 *  - [saveAsNew] — re-upload preserved temp via `/uploads/initiate` with a
 *    renamed display name (`{stem} (recovered){.ext}`) and no
 *    `baseVersionId`. Creates a brand-new file alongside whatever the server
 *    currently has.
 *  - [discardLocal] — purely local cleanup; no server call. Used for both
 *    D1 "Use Server" (accept the server's current version) and D2 "Discard"
 *    (the file was deleted, nothing to accept) — the repository action is
 *    identical in both cases.
 *
 * The phantom `/resolve/keep-mine`, `/resolve/keep-theirs`, and
 * `/resolve/keep-both` endpoints (`ConflictApiService`) have been deleted —
 * the backend never exposed them; see `docs/backend-api/10-conflict-resolution.md`.
 */
interface ConflictRepository {

    suspend fun upsertConflict(conflict: ConflictRecord)

    suspend fun deleteConflict(fileId: String)

    fun observeConflicts(): Flow<List<ConflictRecord>>

    /**
     * Keep Mine — re-upload the preserved temp ciphertext via
     * `/uploads/initiate` with `overwrite=true` on the same `fileId`. The
     * server skips OCC and advances `currentVersionId` unconditionally on
     * `/uploads/complete`. On success, deletes the conflict row + the
     * AWAITING pending-upload row + temp blob.
     *
     * Returns [Result.Success] as soon as the re-upload is ENQUEUED (the
     * Worker drives the chunk loop). [Result.Failure] covers:
     *  - missing pending row / wrong vault state →
     *    [ConflictResolutionError.LocalSourceMissing]
     *  - 404 file deleted server-side → [ConflictResolutionError.FileNotFound]
     *  - 409 another concurrent edit → [ConflictResolutionError.VersionMismatch]
     *  - transport → [ConflictResolutionError.Network]
     */
    suspend fun keepMine(
        fileId: String,
    ): Result<Unit, ConflictResolutionError>

    /**
     * Save As New — re-upload preserved temp under a renamed display name
     * via `/uploads/initiate` with no `baseVersionId`. Creates a brand-new
     * file (fresh `fileId` minted by the upload layer). Used by both D1
     * EditEdit ("save my edits as a separate file") and D2 DeletedElsewhere
     * ("recover my edits to a new file"). On success, deletes the conflict
     * row + the AWAITING pending-upload row + temp blob.
     */
    suspend fun saveAsNew(
        fileId: String,
    ): Result<Unit, ConflictResolutionError>

    /**
     * Discard / Use Server — purely local cleanup. Cancels the pending
     * upload, deletes the temp ciphertext blob, deletes the pending row,
     * and deletes the conflict row. No server call. Used for both D1
     * "Use Server" (accept the server's current version) and D2 "Discard"
     * (the file was deleted, nothing to accept).
     */
    suspend fun discardLocal(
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
