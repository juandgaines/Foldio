package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.downloads.domain.BackgroundRefreshScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * App-start catch-up trigger for proactive offline-pin refresh (Phase J / issue
 * #199). Shared across platforms — bound as a `createdAtStart` Koin `single` in
 * each platform module so it's constructed during `initKoin`. Its [init] launches
 * a SINGLE [DownloadsAligner.reconcileAll] pass on the process-lifetime
 * [applicationScope] (the same scope the SSE dispatcher / `EditTempSweeper` use),
 * so the reconcile is structured-concurrency clean (WARN-002) rather than a
 * floating `CoroutineScope(...)`.
 *
 * Why a reconcile at launch: the live SSE `ITEM_UPDATED` path only fires while the
 * app is running. Events that advanced a pinned file's version while the app was
 * killed (beyond SSE `Last-Event-ID` replay) would otherwise leave the pin stale
 * until the user taps Edit. [reconcileAll] iterates the COMPLETED downloads,
 * compares each against the freshly-synced `currentVersionId`, and funnels stale
 * pins through the SAME budget gate as the live path — so a launch-time burst is
 * still rate-/bandwidth-limited and can't storm the network.
 *
 * On iOS there is a second reconcile site inside `IosDownloadRefreshBGTaskHandler`
 * (granted background window); the two do NOT double-fire — this one runs once per
 * FOREGROUND process construction, the BGTask one inside a BACKGROUND window, and
 * the budget gate's 5-minute per-file rate limit deduplicates any overlap.
 *
 * Mirrors [com.plcoding.foldio.externaledit.data.EditTempSweeper]: fire-and-forget,
 * fires exactly once per launch (one construction per process), failures absorbed
 * inside the aligner and never blocking boot.
 *
 * It also (re)registers the recurring [BackgroundRefreshScheduler.schedulePeriodic]
 * catch-up on every cold start (idempotent) — the 15-minute periodic worker that
 * bounds worst-case staleness for `ITEM_UPDATED` events missed while the app was
 * backgrounded past the SSE replay window on a never-killed process. The periodic
 * registration is done FIRST so it's in place even if the immediate
 * [DownloadsAligner.reconcileAll] pass is slow.
 */
internal class DownloadRefreshReconciler(
    aligner: DownloadsAligner,
    scheduler: BackgroundRefreshScheduler,
    applicationScope: CoroutineScope,
    dispatchers: DispatcherProvider,
) {
    init {
        applicationScope.launch(dispatchers.io) {
            scheduler.schedulePeriodic()
            aligner.reconcileAll()
        }
    }
}
