package com.plcoding.foldio.upload.domain

import com.plcoding.foldio.upload.domain.UploadTerminalEvent

import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler

import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.filemanagement.domain.Item
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * R5.1 / R5.2c entry point into the encrypted upload pipeline.
 *
 * Lifecycle:
 *
 * 1. `upload(...)` is called by the file-picker UI (R5.2). The implementation
 *    encrypts the entire file to a temp ciphertext file, persists a
 *    `PendingUploadEntity`, enqueues a Worker / BGTask via
 *    [com.plcoding.foldio.upload.domain.BackgroundUploadScheduler], and returns
 *    the freshly minted `uploadId` IMMEDIATELY — it does NOT block on the
 *    Worker-driven chunk upload finishing. The ViewModel observes terminal
 *    state via `WorkManager.getWorkInfosByTagFlow("upload")` on Android (or
 *    the iOS-equivalent progress bridge) keyed by the returned id.
 *
 * 2. [resume] is the legacy foreground resume path. Reads the master key from
 *    `MasterKeyVault`, jumps to `lastSuccessfulChunk + 1`, and streams the
 *    remainder. Used by R5.1-style foreground retry; preserved unchanged.
 *
 * 3. [resumeUpload] is the Worker-driven resume entry point added in R5.2c.
 *    Accepts the master key as a parameter (read by the Worker from
 *    [com.plcoding.foldio.upload.data.WorkerMasterKeyProvider]) so the
 *    Worker NEVER touches the in-memory foreground vault — see ADR-011.
 *
 * 4. [cancel] calls `DELETE /uploads/{id}` and clears the `pending_uploads`
 *    row for a single in-flight session.
 *
 * 5. [cancelAllUploads] is the R5.2c session-loss cleanup hook. Cancels every
 *    in-flight Worker / BGTask before the master-key Worker slot is wiped at
 *    logout / token-reuse / password-change so a Worker cannot read a
 *    half-erased key mid-chunk. See ADR-011 §Consequences.
 *
 * 6. [observeProgress] emits [UploadProgress] snapshots while a foreground
 *    upload is in flight. Worker-driven uploads do NOT emit on this flow —
 *    observers should use WorkInfo / the iOS progress bridge instead.
 *
 * @see UploadError for the failure surface
 */
interface UploadRepository {

    /**
     * Encrypt [source] to a temp ciphertext blob, persist a
     * `PendingUploadEntity`, enqueue a background Worker / BGTask, and
     * return the started-upload's id.
     *
     * **Enqueue-and-return contract (R5.2c).** This method does NOT await
     * the Worker; the chunk PUT loop runs entirely inside the
     * Worker / BGTask. Callers (the ViewModel) observe terminal state via
     * `WorkManager.getWorkInfosByTagFlow("upload")` (Android) or the
     * iOS-equivalent bridge keyed on the returned `uploadId`. The
     * `PendingUploadEntity` row is the canonical source of truth for "this
     * upload should be running".
     *
     * @param source The plaintext file to upload (encrypted to a temp
     *               ciphertext file by this method; the Worker streams off
     *               the temp file).
     * @param parentId Optional parent folder UUID. `null` ⇒ root.
     * @param baseVersionId If updating an existing file, the version id the
     *                      client last saw. Initiate-time OCC check.
     * @param keepBothToken Set when re-uploading after a `POST /resolve/keep-both`
     *                      flow (R5.3 consumer). R5.1 forwards this value
     *                      to `/uploads/initiate` verbatim — no client-side
     *                      business logic is required.
     * @return The server-issued `uploadId` once the session has been
     *         initiated and the Worker has been enqueued; an [UploadError]
     *         describing the failure on the encryption / `/uploads/initiate`
     *         path. Worker-side failures are NOT returned here — the VM
     *         picks them up via WorkInfo.
     */
    suspend fun upload(
        source: SourceFile,
        parentId: String?,
        baseVersionId: String? = null,
        keepBothToken: String? = null,
        /**
         * ZK §10: when uploading a NEW VERSION of an existing file, the chunk
         * nonce/AAD must be sealed against that file's EXISTING `fileId` (the
         * server keeps it; only the version id changes). Pass `item.id` here.
         * `null` (default) ⇒ brand-new file ⇒ a fresh `fileId` is generated.
         * Sealing a new version with a fresh fileId would make it undecryptable
         * (the server stores it under the existing file's id).
         */
        existingFileId: String? = null,
        /**
         * ADR-025 — when `true`, the server skips OCC and advances
         * `currentVersionId` unconditionally on `/uploads/complete`. Set by
         * the Keep Mine conflict-resolution path (and only that path) to
         * promote the client's preserved bytes over the server's current
         * version without an OCC round-trip. `false` (default) for every
         * other caller.
         */
        overwrite: Boolean = false,
    ): Result<String, UploadError>

    /**
     * R5.2d multi-file batch entry point. For each [sources] element:
     *
     *  1. Encrypt the plaintext to its own temp cipher blob.
     *  2. `POST /uploads/initiate` to mint a server `uploadId`.
     *  3. Persist a separate `PendingUploadEntity` row.
     *  4. Enqueue a separate Worker / BGTask via
     *     [BackgroundUploadScheduler.enqueueUpload] keyed on `uploadId`.
     *
     * Sources are processed **sequentially** in pick order: encryption is
     * CPU-bound (chunked AES-GCM) and per-file temp cipher disk writes
     * compete for the same I/O bus, so a serial loop avoids N-times burst
     * pressure (PERF-001). The chunk PUT loops themselves run inside the
     * platform Workers and can interleave per WorkManager / BGTask policy.
     *
     * ## One-failure-doesn't-affect-siblings
     *
     * If encryption or `/uploads/initiate` fails for source N, sources
     * 0..N-1 that have already been persisted and enqueued continue
     * uploading unaffected; sources N+1..end-1 are STILL attempted. The
     * returned list contains only the `uploadId`s for sources that
     * successfully enqueued. The first failure is captured and returned
     * inside `Result.Failure` ONLY if every source failed; otherwise the
     * method returns `Result.Success(uploadIds)` and per-row failures are
     * surfaced via `WorkInfo` / `IosUploadTerminalEventBus` for the
     * sources that succeeded enqueue but failed mid-Worker.
     *
     * Each returned [BatchUploadEntry] pairs an `uploadId` with the
     * originating source's `displayName`, so the ViewModel can render
     * per-row state without re-aligning by positional index (positional
     * pairing would misalign every row after the first failure since the
     * returned list is shorter than the source list).
     *
     * @param sources files to upload, in pick order. Must be `<= MAX_BATCH_FILES`
     *                — the picker enforces this; the repository does not
     *                re-check.
     * @param parentId Optional parent folder UUID. `null` ⇒ root. Applied
     *                 to every source in the batch.
     * @return `Result.Success(entries)` when at least one source enqueued,
     *         where each entry carries the `(uploadId, displayName)` pair;
     *         `Result.Failure(firstError)` only when every source failed.
     */
    suspend fun uploadBatch(
        sources: List<SourceFile>,
        parentId: String?,
        onEachEnqueued: suspend (BatchUploadEntry) -> Unit = {},
    ): Result<List<BatchUploadEntry>, UploadError>

    /**
     * Legacy foreground resume. The associated `pending_uploads` row supplies
     * `(fileId, versionId, plaintextSize, chunkSize, chunkCount, sourceRef)`;
     * the implementation re-opens the source from the temp cipher store, skips
     * to `lastSuccessfulChunk + 1`, and streams the remainder. Reads the
     * master key from `MasterKeyVault`. Used by foreground retry; Worker
     * code paths MUST use [resumeUpload] instead.
     */
    suspend fun resume(uploadId: String): Result<Item, UploadError>

    /**
     * R5.2c Worker-driven chunk loop. Accepts an externally-provided
     * [masterKey] (sourced from
     * [com.plcoding.foldio.upload.data.WorkerMasterKeyProvider]) so the
     * Worker NEVER reads `MasterKeyVault` — the in-memory vault is empty
     * after process death, which is exactly when the Worker is running.
     *
     * Resume semantics mirror [resume]: `GET /uploads/{id}/status` first,
     * then re-stream `lastSuccessfulChunk + 1..chunkCount-1` from the temp
     * cipher blob recorded on `PendingUploadEntity.temporaryCipherFilePath`.
     * Re-encryption is explicitly prohibited — the temp blob is the
     * canonical record of "what the server is expecting" (per
     * [com.plcoding.foldio.upload.data.UploadRepositoryImpl] §Resume semantics).
     */
    suspend fun resumeUpload(
        uploadId: String,
        masterKey: MasterKey,
    ): Result<Item, UploadError>

    /**
     * Edit save-back Worker entry point (#10): performs the encrypt → initiate
     * → persist → enqueue-chunk-Worker pipeline of [upload] under a DEK prepared
     * at edit-open, so it needs neither `MasterKeyVault` nor the master key
     * (ADR-038 §4).
     *
     * Used by `ExternalEditUploadWorker` (Android only — External Edit is
     * Android-only per ADR-020), which opens the session's `localDek` to get [dek].
     *
     * Returns the server-issued `uploadId` once initiate lands (the same
     * contract as [upload]). The chunk PUT loop runs in the regular
     * [com.plcoding.foldio.upload.data.UploadWorker] enqueued by this method;
     * the Worker that called this finishes once initiate completes.
     *
     * @param source the editor temp file wrapped as a [SourceFile].
     * @param parentId the parent folder of the existing item (resolved from
     *                 `FileRepository.getCachedItem(existingFileId)` by the
     *                 calling Worker).
     * @param baseVersionId the open-time version the editor decrypted from
     *                      (OCC base — spec 007).
     * @param existingFileId the file's existing id; ZK §10 requires sealing
     *                       the new version against it.
     * @param dek the raw per-version DEK the chunks are sealed under. Zeroed by
     *            this method after the encrypt pass, so pass a fresh copy per call.
     * @param wrappedDek [dek] wrapped under the master key; sent on `/uploads/initiate`.
     */
    suspend fun uploadExternalEdit(
        source: SourceFile,
        parentId: String?,
        baseVersionId: String,
        existingFileId: String,
        dek: ByteArray,
        wrappedDek: String,
    ): Result<String, UploadError>

    /**
     * W5a — re-initiate a session-expired upload by opening a FRESH server
     * session and re-uploading the EXISTING encrypted chunks. No re-encryption.
     *
     * Used by the Sync feed's Retry action on a Failed row whose underlying
     * failure was [UploadError.SessionExpired]: the original server `uploadId`
     * is dead (past its `expiresAt`), but the temp cipher blob — keyed by
     * `fileId` (`tmp-$fileId`), not by the server session — survives across
     * sessions on disk. Re-initiate therefore re-runs ONLY the
     * initiate → persist → enqueue steps of [upload], reusing the dead row's
     * blob + metadata and swapping in the new server `uploadId`.
     *
     * Mechanics:
     *  1. Look up the dead `pending_uploads` row by [uploadId].
     *  2. `POST /uploads/initiate` with the row's persisted metadata
     *     (displayName, plaintextSize, chunkSize, ciphertextSha256, parentId,
     *     baseVersionId, keepBothToken). On failure the old row is left
     *     untouched so the user can retry again.
     *  3. Upsert a new row reusing the same `fileId` / `versionId` / temp blob,
     *     with the new server `uploadId`, a reset cursor
     *     (`lastSuccessfulChunk = -1`), a cleared `lastErrorCode`, and the new
     *     `expiresAt`; delete the dead row.
     *  4. Enqueue the Worker / BGTask on the new id. The Worker's resume reads
     *     the existing temp blob from chunk 0 and completes against the same
     *     `expectedCiphertextSha256` — no master key needed in this method
     *     (the Worker pulls its own per ADR-011).
     *
     * If the temp blob is gone, no upfront check is made — the Worker's resume
     * fails naturally with [UploadError.SourceUnreadable].
     *
     * @param uploadId the dead (expired) session's id, as persisted on the
     *                 Failed `pending_uploads` row.
     * @return the new server-issued `uploadId` on success; the mapped
     *         [UploadError] from `/uploads/initiate` on failure (old row
     *         preserved).
     */
    suspend fun reinitiate(uploadId: String): Result<String, UploadError>

    /**
     * Clear the persisted terminal error on a failed `pending_uploads` row
     * (sets `lastErrorCode = null`). Called when a normal (non-session-expired)
     * failed upload is re-enqueued for resume: the durable feed classifies a
     * row as Failed while `lastErrorCode != null`, so without clearing it the
     * iOS feed keeps the row in the Failed section until BGTask next wakes
     * (ADR-017). The `reinitiate` path doesn't need this — it replaces the row
     * wholesale with a fresh one whose code is already null.
     */
    suspend fun clearErrorCode(uploadId: String)

    /** Cancel an in-progress session (server-side) and clear local state. */
    suspend fun cancel(uploadId: String): Result<Unit, UploadError>

    /**
     * #299 — list the caller's in-flight upload sessions across all their
     * devices (`GET /uploads`). Drives the quota-recovery sheet so the user
     * can reclaim reserved quota when an initiate hits
     * `409 STORAGE_QUOTA_EXCEEDED` with `reclaimableBytes > 0`.
     */
    suspend fun listActiveUploads(): Result<List<ActiveUpload>, DataError>

    /**
     * #280 — reactive per-fileId upload activity for the file-row sync badge:
     * the durable `pending_uploads` feed projected to `fileId → status`
     * (Uploading / Failed). A row is present while an upload (typically a
     * new version of an already-cached file) is in flight and is deleted on
     * success, so absence = no upload activity. Default empty so test fakes
     * need no override.
     */
    fun observeUploadsByFileId(): Flow<Map<String, UploadActivityStatus>> = flowOf(emptyMap())

    /**
     * #299 — cancel a REMOTE upload session (one belonging to another device)
     * via `DELETE /uploads/{id}`. Unlike [cancel], this does NOT touch any
     * local WorkManager / BGTask state or temp-cipher blob — the session is
     * owned by a different device, so there is no local Worker to tear down
     * (REG-004 / SEC-Q001). Used by the cancel-one / cancel-all recovery loop.
     */
    suspend fun cancelRemote(uploadId: String): Result<Unit, UploadError>

    /**
     * Cancel every in-flight upload Worker / BGTask. Called by session-loss
     * sites ([com.plcoding.foldio.auth.data.AuthRepositoryImpl.logout],
     * `confirmPasswordChange`, and the
     * [com.plcoding.foldio.auth.data.token.TokenRefresher] clear paths)
     * BEFORE `MasterKeyStore.clearWorkerKey()` so any Worker mid-chunk-read
     * terminates cooperatively before the key vanishes. Best-effort — does
     * NOT block the calling logout flow on failure.
     */
    suspend fun cancelAllUploads()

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
     * R5.2c note: Worker-driven uploads (which is now the only path on
     * Android / iOS post-R5.2c) do NOT emit on this flow because the chunk
     * loop runs in a different process scope. Observers should use
     * `WorkManager.getWorkInfosByTagFlow` (Android) or the iOS-equivalent
     * progress bridge for chunk-by-chunk progress. This flow is kept for
     * R5.1-style foreground uploads and legacy callers.
     */
    fun observeProgress(correlationId: String): Flow<UploadProgress>
}
