package com.plcoding.foldio.upload.domain

import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.filemanagement.domain.Item
import kotlinx.coroutines.flow.Flow

/**
 * R5.1 entry point into the encrypted upload pipeline.
 *
 * Lifecycle:
 *
 * 1. `upload(...)` is called by the file-picker UI (R5.2). The implementation
 *    encrypts the entire file to a temp ciphertext file, computes
 *    `expectedCiphertextSha256`, then initiates the session and streams
 *    chunks. On a clean run it returns the resulting `Item` (mapped from
 *    `CompleteUploadDto`).
 *
 * 2. `resume(uploadId)` is invoked after process death / network loss. The
 *    implementation calls `GET /uploads/{id}/status`, jumps to chunk
 *    `lastSuccessfulChunk + 1`, and re-derives nonce + AAD per chunk from
 *    the persisted `pending_uploads` row (which carries the stable
 *    `(fileId, versionId, chunkSize, chunkCount)`).
 *
 * 3. `cancel(uploadId)` calls `DELETE /uploads/{id}` and clears the
 *    `pending_uploads` row.
 *
 * 4. `observeProgress(uploadId)` emits [UploadProgress] snapshots while
 *    the upload is in flight; closes when the upload reaches a terminal
 *    state.
 *
 * @see UploadError for the failure surface
 */
interface UploadRepository {

    /**
     * Encrypt and upload [source] to the backend.
     *
     * @param source The plaintext file to upload (one read pass into a temp
     *               ciphertext file, then streamed off the temp file).
     * @param parentId Optional parent folder UUID. `null` ⇒ root.
     * @param baseVersionId If updating an existing file, the version id the
     *                      client last saw. Initiate-time OCC check.
     * @param keepBothToken Set when re-uploading after a `POST /resolve/keep-both`
     *                      flow (R5.3 consumer). R5.1 forwards this value
     *                      to `/uploads/initiate` verbatim — no client-side
     *                      business logic is required.
     * @return The newly created / updated [Item] on success; an [UploadError]
     *         describing the failure on the unhappy path.
     */
    suspend fun upload(
        source: SourceFile,
        parentId: String?,
        baseVersionId: String? = null,
        keepBothToken: String? = null,
    ): Result<Item, UploadError>

    /**
     * Resume a previously-initiated upload session. The associated
     * `pending_uploads` row supplies `(fileId, versionId, plaintextSize,
     * chunkSize, chunkCount, sourceRef)`; the implementation re-opens the
     * source, skips to `lastSuccessfulChunk + 1`, and streams the remainder.
     */
    suspend fun resume(uploadId: String): Result<Item, UploadError>

    /** Cancel an in-progress session (server-side) and clear local state. */
    suspend fun cancel(uploadId: String): Result<Unit, UploadError>

    /**
     * Emits progress snapshots for an upload while it is in flight. Closes
     * normally when the upload reaches a terminal state ([UploadProgress.Phase.DONE]
     * or failure).
     *
     * ## Correlation-id contract
     *
     * The upload pipeline produces progress events keyed on two different
     * identifiers depending on the phase:
     *
     * - **Pre-session phases** ([UploadProgress.Phase.ENCRYPTING],
     *   [UploadProgress.Phase.INITIATING]): keyed on the **client-generated
     *   `fileId`** (a UUID string the implementation mints at the very start
     *   of `upload(...)`). The server-side `uploadId` does not exist yet at
     *   this point — `/uploads/initiate` returns it only after the entire
     *   ciphertext has been hashed.
     *
     * - **Post-session phases** ([UploadProgress.Phase.UPLOADING],
     *   [UploadProgress.Phase.FINALIZING], [UploadProgress.Phase.DONE]): keyed
     *   on the **server-issued `uploadId`** returned by `/uploads/initiate`.
     *
     * To render a stuck-free progress bar across the whole lifecycle, R5.2
     * ViewModels should subscribe to `observeProgress(fileId)` immediately
     * after kicking off `upload(...)` (the call returns `fileId` synchronously
     * via the [SourceFile] / call site — see R5.2 wiring), then re-subscribe
     * to `observeProgress(uploadId)` once they have the server id. The
     * implementation emits the SAME total/completed counts via both keys
     * during ENCRYPTING so a swap is seamless.
     *
     * The `resume(uploadId)` path uses only the server id — no fileId-keyed
     * events are emitted because encryption is skipped.
     */
    fun observeProgress(correlationId: String): Flow<UploadProgress>
}
