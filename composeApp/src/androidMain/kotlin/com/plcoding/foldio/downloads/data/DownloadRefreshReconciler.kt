package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * App-start catch-up trigger for proactive offline-pin refresh (Phase J / issue
 * #199). Bound as a `createdAtStart` Koin `single` so it's constructed during
 * `initKoin` — its [init] launches a SINGLE [DownloadsAligner.reconcileAll] pass
 * on the process-lifetime [applicationScope] (the same scope the SSE dispatcher /
 * EditTempSweeper use), so the reconcile is structured-concurrency clean
 * (WARN-002) rather than a floating `CoroutineScope(...)`.
 *
 * Why a reconcile at boot: the live SSE `ITEM_UPDATED` path only fires while the
 * app is running. Events that advanced a pinned file's version while the app was
 * killed (beyond SSE `Last-Event-ID` replay) would otherwise leave the pin stale
 * until the user taps Edit. [reconcileAll] iterates the COMPLETED downloads,
 * compares each against the freshly-synced `currentVersionId`, and funnels stale
 * pins through the SAME budget gate as the live path — so a launch-time burst is
 * still rate-/bandwidth-limited and can't storm the network.
 *
 * Mirrors [com.plcoding.foldio.externaledit.data.EditTempSweeper]: fire-and-forget,
 * fires exactly once per launch (one construction per process), failures absorbed
 * inside the aligner and never blocking boot.
 */
internal class DownloadRefreshReconciler(
    aligner: DownloadsAligner,
    applicationScope: CoroutineScope,
    dispatchers: DispatcherProvider,
) {
    init {
        applicationScope.launch(dispatchers.io) {
            aligner.reconcileAll()
        }
    }
}
