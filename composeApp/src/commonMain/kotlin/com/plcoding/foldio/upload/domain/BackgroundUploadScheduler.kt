package com.plcoding.foldio.upload.domain

/**
 * Schedules upload work to run in a platform background runner that survives
 * process death and (on Android) device restart. Android binds to WorkManager;
 * iOS to `BGTaskScheduler`.
 *
 * ## Contract (R5.2c)
 *
 * The foreground caller (the upload-initiating ViewModel) does NOT wait on
 * completion: [UploadRepository.upload] persists a `PendingUploadEntity`,
 * calls [enqueueUpload], and returns the `uploadId` immediately. Observers
 * watch terminal state via `WorkManager.getWorkInfosByTagFlow("upload")` on
 * Android or the iOS-equivalent progress bridge — the
 * `PendingUploadEntity` row is the canonical source of truth for "what
 * should be running".
 *
 * The Worker / BGTask handler reads the master key from
 * [WorkerMasterKeyProvider] (R5.2b) and runs the chunk loop via
 * [UploadRepository.resumeUpload] — the Worker NEVER touches
 * [com.plcoding.foldio.core.domain.crypto.MasterKeyVault] because the
 * in-memory vault is empty after process death (ADR-011).
 *
 * Modelled as an interface (rather than `expect class`) so platform DI
 * modules bind their own concrete implementation and test fakes are trivial.
 * Android binding lives in `PlatformModule.android.kt`; iOS binding in
 * `PlatformModule.ios.kt`.
 *
 * @see UploadRepository.upload
 * @see UploadRepository.resumeUpload
 * @see UploadRepository.cancelAllUploads
 */
interface BackgroundUploadScheduler {

    /**
     * Schedule the Worker / BGTask for [uploadId]. Idempotent — a duplicate
     * enqueue for the same id is a no-op on Android (`ExistingWorkPolicy.KEEP`)
     * and a replace on iOS.
     *
     * Suspends only as long as the platform scheduling call requires
     * (typically a couple of milliseconds); does NOT await Worker completion.
     */
    suspend fun enqueueUpload(uploadId: String)

    /**
     * Cancel a specific in-flight Worker / BGTask by upload id. Safe to call
     * if no Worker is running for that id.
     */
    suspend fun cancelUpload(uploadId: String)

    /**
     * Cancel every in-flight upload Worker / BGTask. Called BEFORE
     * `MasterKeyStore.clearWorkerKey()` at session-loss sites
     * ([com.plcoding.foldio.auth.data.AuthRepositoryImpl.logout],
     * `confirmPasswordChange`, [com.plcoding.foldio.auth.data.token.TokenRefresher]
     * clear paths) so any Worker mid-chunk-read terminates cooperatively
     * before the key vanishes — reverse order risks a Worker on its next
     * read finding a missing key and surfacing as a real-looking failure.
     *
     * Best-effort: implementations MUST swallow non-cancellation failures
     * and never block the calling logout flow.
     */
    suspend fun cancelAllUploads()

    /**
     * Edit save-back (#10): schedule the new-version upload from an external
     * editor close-listener through the background runner instead of running
     * encrypt+initiate on the SAF callback thread. The temp file at
     * [tempFilePath] holds the editor's plaintext output and is wiped by the
     * runner after the encrypt pass — the caller MUST NOT wipe it.
     *
     * The Worker / BGTask resolves the rest of the upload params:
     *  - displayName / mimeType / parentId from
     *    [com.plcoding.foldio.filemanagement.domain.FileRepository.getCachedItem]
     *    keyed on [existingFileId];
     *  - the master key from
     *    [com.plcoding.foldio.upload.data.WorkerMasterKeyProvider] (ADR-011);
     *  - the OCC base via [baseVersionId] which is the open-time versionId
     *    pinned by the coordinator at decrypt-to-temp time (spec 007).
     *
     * The new pipeline:
     *  1. Encrypt the temp → temp cipher blob (one streaming pass).
     *  2. `POST /uploads/initiate` to mint the server `uploadId`.
     *  3. Persist `PendingUploadEntity` — at this point the Sync feed
     *     (`observeActivity()`) surfaces the upload row.
     *  4. Enqueue the regular upload Worker for the chunk PUT loop.
     *  5. Wipe the edit temp file.
     *
     * Idempotency keys on [existingFileId] — re-enqueueing the same Edit
     * save-back (e.g. user closes the editor twice) is a no-op.
     *
     * iOS impl is a no-op (External Edit is Android-only per ADR-020 —
     * `IosExternalEditor` never reaches the save-back path).
     */
    suspend fun enqueueExternalEditUpload(
        existingFileId: String,
        tempFilePath: String,
        baseVersionId: String,
    )

    /**
     * #145 — re-enqueue every active upload so a change to the Wi-Fi-only sync
     * preference takes effect on work already in flight. Called by the app-scoped
     * `WifiOnlyRequeueCoordinator` when `SyncPreferences.syncWifiOnly` flips.
     *
     * Android re-enqueues each IN_FLIGHT row with `ExistingWorkPolicy.REPLACE` so
     * the freshly-chosen `NetworkType` constraint applies (WorkManager freezes
     * constraints at enqueue time — a KEEP re-enqueue would not update them).
     * Safe because uploads resume from the last persisted chunk. iOS is a no-op:
     * the runtime metered gate inside the BGTask drain already re-reads the
     * preference on every wake, so there is nothing to re-enqueue.
     */
    suspend fun rescheduleActiveWork()

    /**
     * Issue 1 — `true` when an external-edit save-back is still pending for
     * [fileId] (its unique Worker is enqueued / running / retrying), i.e. a
     * local edit that hasn't reached `/uploads/initiate` yet — the offline case,
     * where there is NO `pending_uploads` row to detect it by. Lets the editor
     * serve the unresolved edit on re-open and the sync layer avoid clobbering
     * it. Android queries WorkManager by the unique work name; iOS returns false
     * (External Edit is Android-only, ADR-020).
     *
     * Defaults to `false` so only the Android scheduler overrides it — iOS and
     * test fakes inherit the no-pending-edit answer.
     */
    suspend fun hasPendingExternalEditUpload(fileId: String): Boolean = false
}
