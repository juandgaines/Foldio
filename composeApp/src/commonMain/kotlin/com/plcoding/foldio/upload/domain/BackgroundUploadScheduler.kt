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
}
