package com.plcoding.foldio.externaledit.domain

/**
 * Schedules the platform background runner that exports a decrypted file copy to
 * the device's public Downloads folder (#298). Mirrors `BackgroundDownloadScheduler`:
 * an `interface` (NOT an `expect class`) so the commonMain consumer
 * (`AndroidExternalEditor.download`) depends on the abstraction while Android
 * (WorkManager) binds the real actual and iOS binds a no-op.
 *
 * Unlike `BackgroundDownloadScheduler` this is a **transient** export — it does
 * NOT create a `downloads` pin row (no Offline-list entry); the only durable
 * artifact is the plaintext file the user sees in `Download/Foldio/`.
 *
 * iOS has no public Downloads folder; its export is the in-process,
 * user-initiated share sheet (`IosExternalEditor.download`), so the iOS actual
 * is a logged no-op and is never invoked.
 */
interface BackgroundExportScheduler {

    /**
     * Schedule the Worker / BGTask to decrypt [fileId] at [versionId] and write
     * the plaintext to the public Downloads folder as [displayName] tagged with
     * [mimeType]. Idempotent — a duplicate enqueue for the same `(fileId,
     * versionId)` is a no-op (Android `ExistingWorkPolicy.KEEP` on an
     * `export:$fileId:$versionId` unique key). Suspends only for the scheduling
     * call; does NOT await the export.
     */
    suspend fun enqueueExport(
        fileId: String,
        versionId: String,
        displayName: String,
        mimeType: String,
    )
}
