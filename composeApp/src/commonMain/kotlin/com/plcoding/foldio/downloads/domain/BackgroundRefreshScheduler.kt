package com.plcoding.foldio.downloads.domain

import com.plcoding.foldio.core.logging.FoldioLogger

/**
 * Schedules the platform background runner that drains the durable
 * `refresh_budget` queue and proactively refreshes a pinned (offline) file to
 * the server's current version (Phase J / issue #199). Mirrors
 * [BackgroundDownloadScheduler]: an interface (NOT an `expect class`) so the
 * commonMain trigger (`DownloadsAligner`) depends on the abstraction while
 * Android (`WorkManager`) and iOS (`BGProcessingTask`) bind their actuals
 * platform-side in Slices 3 / 4.
 *
 * The Slice 2 gate (`DownloadsAligner.onItemUpdated` / `reconcileAll`) upserts
 * the durable `refresh_budget` row FIRST, then calls [enqueueRefresh] and
 * returns immediately (fire-and-forget) — the actual `refreshDownload` runs in
 * the Worker / BGTask, which is the only writer of the live `downloads` row's
 * `(versionId, wrappedDek, localCiphertextPath)` triple (no-break-offline
 * invariant, ADR-026 §5). This scheduler MUST NOT mutate the `downloads` row or
 * call `refreshDownload` itself.
 */
interface BackgroundRefreshScheduler {

    /**
     * Schedule the Worker / BGTask to drain the pending proactive refresh of
     * [fileId]. Idempotent — a duplicate enqueue for the same file is a no-op
     * (Android `ExistingWorkPolicy.KEEP` on a `refresh-$fileId` unique key —
     * NEVER the `download-$fileId-$versionId` key, which would collide with a
     * live W5b download; iOS dedups by its own identifier). Suspends only for
     * the scheduling call; does NOT await completion.
     */
    suspend fun enqueueRefresh(fileId: String)

    /** Cancel every in-flight refresh Worker / BGTask. Best-effort. */
    suspend fun cancelAll()
}

/**
 * Placeholder scheduler bound in `downloadsModule` (commonMain) for Slice 2 so
 * `DownloadsAligner` resolves while the stack rolls out. Slices 3 / 4 REPLACE
 * this commonMain binding with the real platform actual (Android WorkManager /
 * iOS BGProcessingTask) bound in `PlatformModule.android.kt` / `.ios.kt` — same
 * forward-ref-avoidance pattern W5b used for [BackgroundDownloadScheduler].
 * Until then a queued refresh persists its `refresh_budget` row but nothing
 * drains it — intentional (the trigger + gate is the only thing Slice 2 ships).
 */
class NoOpBackgroundRefreshScheduler(
    private val logger: FoldioLogger,
) : BackgroundRefreshScheduler {

    override suspend fun enqueueRefresh(fileId: String) {
        logger.debug(
            TAG,
            "enqueueRefresh(fileId=${fileId.take(8)}) — no-op placeholder, row persisted; " +
                "platform runner lands in Slice 3/4",
        )
    }

    override suspend fun cancelAll() {
        logger.debug(TAG, "cancelAll() — no-op placeholder")
    }

    private companion object {
        const val TAG = "BackgroundRefreshScheduler"
    }
}
