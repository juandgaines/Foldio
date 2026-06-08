package com.plcoding.foldio.upload.data.database

import com.plcoding.foldio.upload.domain.UploadTerminalEvent

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One row per in-progress encrypted upload session.
 *
 * Persisted at `/uploads/initiate` time so that:
 *
 *  - Cold-start resume can re-derive nonce + AAD per chunk from
 *    `(fileId, versionId, chunkIndex, chunkCount)` — these inputs are
 *    stable across upload-session lifetimes per ZK-guide §10.
 *  - The temp ciphertext file path is recoverable after process death.
 *
 * Stored columns (per R5.1 delta § Resume semantics):
 *
 *  - `uploadId` — server-side session id, PK.
 *  - `fileId` / `versionId` — 36-char canonical UUID strings, stored as TEXT
 *    (not BLOB) so the table is human-debuggable.
 *  - `plaintextSize`, `chunkSize`, `chunkCount` — chunking plan.
 *  - `lastSuccessfulChunk` — local mirror of the server's resume cursor.
 *    Updated after each successful chunk PUT so a cold start can resume
 *    without a `GET /uploads/{id}/status` round trip (the status call is
 *    still issued as a sanity check, but the local mirror is the canonical
 *    starting point).
 *  - `temporaryCipherFilePath` — absolute path to the on-disk temp file
 *    holding the encrypted chunks. Survives process death; deleted on
 *    success / cancel.
 *  - `parentId`, `displayName`, `mimeType`, `baseVersionId`,
 *    `keepBothToken` — re-issued verbatim on `/uploads/initiate` retry.
 *  - `expectedCiphertextSha256` — cached so a resume doesn't need to
 *    re-stream the temp file through SHA-256 again.
 *  - `lastErrorCode` — W5a (ADR-017): the stable [UploadError.toErrorCode]
 *    string persisted by the Worker / BGTask just before it returns a
 *    terminal failure. Lets the durable Sync feed reconstruct the real
 *    failure reason for a Failed row that survived process death (the
 *    transient `UploadTerminalEvent.Failed` is gone after a restart).
 *    `null` while the upload is Queued / Uploading or never failed.
 *
 * Index on `(lastSuccessfulChunk, expiresAt)` is omitted — the table is
 * expected to hold at most a handful of rows at any time (one per
 * concurrent upload) and is queried only by `uploadId` (PK lookup) or
 * fully scanned during cold-start resume discovery.
 */
@Entity(
    tableName = "pending_uploads",
    indices = [Index(value = ["fileId"])],
)
data class PendingUploadEntity(
    @PrimaryKey val uploadId: String,
    val fileId: String,
    val versionId: String,
    val plaintextSize: Long,
    val chunkSize: Int,
    val chunkCount: Int,
    val lastSuccessfulChunk: Int,
    val temporaryCipherFilePath: String,
    val displayName: String,
    val mimeType: String,
    val parentId: String?,
    val baseVersionId: String?,
    val keepBothToken: String?,
    val expectedCiphertextSha256: String,
    val expiresAt: String,
    val createdAt: Long,
    val lastErrorCode: String? = null,
    /**
     * Base64-encoded wrapped DEK for this upload session (ADR-023). The
     * unwrapped DEK is what `streamChunksFrom` and any resume path use to
     * AEAD-seal / AEAD-open chunks; the wrapped form is what the worker
     * unwraps under the worker-accessible masterKey slot after process death
     * (ADR-011).
     *
     * Always present — greenfield rollout, no nullable migration path
     * (per ADR-023).
     */
    val wrappedDek: String,
    /**
     * Lifecycle state of this pending-upload row (ADR-025). Values:
     *
     *  - [STATUS_IN_FLIGHT] — the normal case. The row was just persisted by
     *    `/uploads/initiate` and the Worker / BGTask is expected to drain it
     *    chunk-by-chunk. Cold-start sweeps re-enqueue these rows; the
     *    durable Sync feed classifies them as Queued / Uploading / Failed
     *    per the existing ADR-017 rules.
     *  - [STATUS_AWAITING_CONFLICT_RESOLUTION] — the row has been quarantined
     *    pending a user-facing conflict-resolution decision. The temp
     *    ciphertext blob is intact on disk; the Worker / BGTask MUST skip
     *    these rows (early-exit with success on Android, filter out of the
     *    batch loop on iOS) so the upload pipeline does not destroy the
     *    user's encrypted plaintext while the user decides between Keep
     *    Mine / Save As New / Discard. The only legitimate exits from this
     *    state are user-driven via [ConflictRepository.keepMine],
     *    [ConflictRepository.saveAsNew], or [ConflictRepository.discardLocal]
     *    — never a transition back to `IN_FLIGHT`.
     */
    @ColumnInfo(name = "status", defaultValue = "'IN_FLIGHT'")
    val status: String = STATUS_IN_FLIGHT,
) {
    companion object {
        /** Normal in-progress upload — Worker / BGTask should drain it. */
        const val STATUS_IN_FLIGHT: String = "IN_FLIGHT"

        /**
         * Quarantined pending user conflict resolution (D1 EditEdit at initiate /
         * complete time, or D2 DeletedElsewhere). Worker / BGTask MUST skip;
         * the temp ciphertext blob is preserved so Keep Mine / Save As New can
         * re-upload it. Only [ConflictRepositoryImpl] is allowed to clear
         * this status (by deleting the row + temp via cancelPendingUploadFor).
         */
        const val STATUS_AWAITING_CONFLICT_RESOLUTION: String = "AWAITING_CONFLICT_RESOLUTION"
    }
}
