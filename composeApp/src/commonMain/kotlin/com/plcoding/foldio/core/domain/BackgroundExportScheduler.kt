package com.plcoding.foldio.core.domain

/**
 * Schedules the platform background runner that exports a decrypted file copy to
 * the device's public Downloads folder (#298). Mirrors `BackgroundDownloadScheduler`:
 * an `interface` (NOT an `expect class`) so the platform editors'
 * `download` depend on the abstraction. Android binds WorkManager, iOS a
 * background-URLSession engine.
 *
 * Unlike `BackgroundDownloadScheduler` this is a **transient** export — it does
 * NOT create a `downloads` pin row (no Offline-list entry); the only durable
 * artifact is the plaintext file the user sees in `Download/Foldio/`.
 *
 * ADR-038: the caller must be in the foreground with an unlocked vault. The DEK
 * is sealed into a per-job `localDek` at enqueue, so the background half never
 * needs the master key.
 */
interface BackgroundExportScheduler {

    /**
     * Schedule the Worker / BGTask to decrypt [fileId] at [versionId] and write
     * the plaintext to the public Downloads folder as [displayName] tagged with
     * [mimeType]. Idempotent — a duplicate enqueue for the same `(fileId,
     * versionId)` is a no-op (Android `ExistingWorkPolicy.KEEP` on an
     * `export:$fileId:$versionId` unique key). Suspends only to seal the
     * `localDek` (which may fetch the download URL) and schedule; does NOT await
     * the export.
     *
     * @throws IllegalStateException when the vault is locked, so no `localDek` can
     *   be sealed. Android also throws when the version's `wrappedDek` can't be
     *   resolved (no usable download row and the download-URL request failed).
     */
    suspend fun enqueueExport(
        fileId: String,
        versionId: String,
        displayName: String,
        mimeType: String,
    )
}
