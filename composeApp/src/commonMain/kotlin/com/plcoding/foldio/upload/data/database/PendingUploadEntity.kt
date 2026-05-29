package com.plcoding.foldio.upload.data.database

import com.plcoding.foldio.upload.domain.UploadTerminalEvent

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
 *  - `fileId` / `versionId` — 36-char canonical UUID strings; converted to
 *    16-byte big-endian arrays at the call site via [com.plcoding.foldio.upload.data.uuidBytes].
 *    Stored as strings (not BLOB) so the table is human-debuggable.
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
 *  - `preInit` — Fix-7 (Option A, user #10): `true` for the placeholder row
 *    inserted at the start of
 *    [com.plcoding.foldio.upload.data.UploadRepositoryImpl.upload] so the
 *    Sync feed surfaces the upload while encrypt + initiate is running.
 *    The placeholder is keyed on the client-generated `fileId` (the
 *    server-issued `uploadId` doesn't exist until `/uploads/initiate`
 *    returns); on initiate success the placeholder is deleted and the real
 *    row inserted in the same DAO transaction. Observers (Android
 *    WorkInfo + iOS BGTask) classify `preInit = true` rows as Queued
 *    regardless of platform run-state so the placeholder doesn't flicker
 *    through Failed during the encrypt window. The flag also signals
 *    "ignore on cold-start resume" — a placeholder whose host process
 *    died before initiate finished is unrecoverable (no server session
 *    to re-enter) and the temp blob is wiped on the next encrypt pass.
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
    val preInit: Boolean = false,
)
