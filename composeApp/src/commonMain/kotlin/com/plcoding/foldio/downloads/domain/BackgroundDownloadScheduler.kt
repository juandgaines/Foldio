package com.plcoding.foldio.downloads.domain

/**
 * Schedules the platform background runner that drains a queued offline download
 * (W5b / Gap B). Mirrors `BackgroundUploadScheduler`: an interface (NOT an
 * `expect class`) so the commonMain repository depends on the abstraction while
 * Android (`WorkManager`) and iOS (`BGProcessingTask`) bind their actuals
 * platform-side.
 *
 * The repository's `queueDownload` upserts the durable `downloads` row then calls
 * [enqueueDownload] and returns immediately (fire-and-forget) — the actual
 * ranged fetch runs in the Worker / BGTask via `DownloadRepository.resumeDownload`.
 */
interface BackgroundDownloadScheduler {

    /**
     * Schedule the Worker / BGTask to resume the download of [fileId] at
     * [versionId]. Idempotent — a duplicate enqueue for the same pair is a no-op
     * (Android `ExistingWorkPolicy.KEEP` on a `download-$fileId-$versionId`
     * unique key; iOS dedups by identifier). Suspends only for the scheduling
     * call; does NOT await completion.
     */
    suspend fun enqueueDownload(fileId: String, versionId: String)

    /**
     * Cancel a specific in-flight download Worker / BGTask. Safe if none runs.
     *
     * **Platform note:** Android honours per-`(fileId, versionId)` granularity
     * (it cancels that unique work key). iOS CANNOT — `BGTaskScheduler` keys by a
     * single shared identifier, so the iOS actual collapses this to
     * [cancelAllDownloads]. This is not lossy: the caller (`DownloadRepository`)
     * has already mutated the one targeted `downloads` row, and the iOS handler
     * re-drains any surviving QUEUED / DOWNLOADING rows on its next wake. Callers
     * must therefore treat per-item cancel as best-effort on iOS.
     */
    suspend fun cancelDownload(fileId: String, versionId: String)

    /** Cancel every in-flight download Worker / BGTask. Best-effort. */
    suspend fun cancelAllDownloads()

    /**
     * #145 — re-enqueue every active download so a change to the Wi-Fi-only sync
     * preference takes effect on work already in flight. Called by the app-scoped
     * `WifiOnlyRequeueCoordinator` when `SyncPreferences.syncWifiOnly` flips.
     *
     * Android re-enqueues each QUEUED / DOWNLOADING row with
     * `ExistingWorkPolicy.REPLACE` so the freshly-chosen `NetworkType` constraint
     * applies. Safe because downloads resume from their durable `.part` cursor.
     * iOS is a no-op: the runtime metered gate inside the BGTask drain already
     * re-reads the preference on every wake.
     */
    suspend fun rescheduleActiveWork()
}

/**
 * Placeholder scheduler bound in BOTH platform modules (`PlatformModule.android.kt`
 * / `PlatformModule.ios.kt`) for W5b PR2, so `DownloadRepository` resolves while
 * the stack rolls out. PR3 / PR4 EDIT that single binding line to the real
 * scheduler (Android WorkManager / iOS BGProcessingTask) — no commonMain default
 * (which would collide with the platform binding under Koin `allowOverride=false`,
 * matching the `BackgroundUploadScheduler` convention). Until PR3/PR4 land a
 * queued download persists its row but nothing drains it — intentional.
 */
internal object NoOpBackgroundDownloadScheduler : BackgroundDownloadScheduler {
    override suspend fun enqueueDownload(fileId: String, versionId: String) = Unit
    override suspend fun cancelDownload(fileId: String, versionId: String) = Unit
    override suspend fun cancelAllDownloads() = Unit
    override suspend fun rescheduleActiveWork() = Unit
}
