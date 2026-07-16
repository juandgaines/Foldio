package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.data.lifecycle.AppLifecycleObserver
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result as DomainResult
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.core.database.DownloadDao
import com.plcoding.foldio.core.database.RefreshBudgetDao
import com.plcoding.foldio.downloads.domain.BackgroundRefreshScheduler
import com.plcoding.foldio.downloads.domain.DownloadRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import kotlin.time.Clock

/**
 * iOS [BackgroundRefreshScheduler] backed by `BGTaskScheduler` using a silent
 * [BGProcessingTaskRequest] — the parity sibling of Android's WorkManager
 * [AndroidBackgroundRefreshScheduler] (Phase J Slice 3) and the iOS counterpart
 * shape of [IosBackgroundDownloadScheduler] (W5b PR4).
 *
 * ## Why `BGProcessingTask` (silent)
 *
 * Proactive refresh of pinned (offline) files is fire-and-forget housekeeping the
 * user never asked for and does not actively watch, so — like the silent W5b
 * offline-download drain — a [BGProcessingTaskRequest] is correct (NOT the
 * `BGContinuedProcessingTask` the upload side uses for a Control Center pill):
 *
 *  - `requiresNetworkConnectivity = true` — the refresh re-fetches the new
 *    encrypted envelope; the OS defers us until connectivity is available.
 *  - `requiresExternalPower = false` — a small envelope re-fetch does not warrant
 *    gating on the charger; the budget/rate-limit/bandwidth gate in
 *    [DownloadsAligner] already protects the device before anything is enqueued.
 *  - No Control Center / Live Activity surface — silent.
 *
 * ## Distinct identifier — never the W5b download key
 *
 * Uses a NEW identifier [TASK_IDENTIFIER] (`com.plcoding.foldio.downloadRefresh`),
 * distinct from [IosBackgroundDownloadScheduler.TASK_IDENTIFIER]
 * (`com.plcoding.foldio.downloadFetch`), so a refresh submission can NEVER
 * cancel/dedup a live W5b download (the iOS analog of Android's `refresh-$fileId`
 * vs `download-$fileId-$versionId` unique-work-key separation). This identifier
 * MUST also be declared in `iosApp/iosApp/Info.plist`'s
 * `BGTaskSchedulerPermittedIdentifiers` AND registered in `iOSApp.swift`, or
 * [BgRefreshTaskSubmitter.submit] fails silently.
 *
 * ## Single shared identifier per task type
 *
 * As with the download scheduler, `BGTaskScheduler` permits only the handful of
 * identifiers declared in `Info.plist`; the durable `refresh_budget` Room table is
 * the canonical per-file queue and the BGTask is just a "wake me when there's
 * work" signal. [enqueueRefresh]'s `fileId` is meaningful only in the foreground
 * fallback drain — the granted-BG handler reads the table itself.
 *
 * ## Foreground refresh routes immediately (issue #199 follow-up)
 *
 * When an SSE `ITEM_UPDATED` for a pinned file arrives while the app is OPEN, we
 * refresh NOW over the same URLSession transport the foreground Download uses —
 * we do NOT defer to a background window. [enqueueRefresh] routes by the injected
 * [AppLifecycleObserver]:
 *
 *  - foreground → latch the reactive [refreshTrigger] so the drain runs now over
 *    URLSession;
 *  - background → submit the silent BGProcessingTask via [submitter], with the
 *    existing reject-fallback drain (latch [refreshTrigger]) if the OS refuses.
 *
 * The two paths are MUTUALLY EXCLUSIVE by construction: a foreground call never
 * submits a BGTask, so a single enqueue can never both drain AND run a BGTask for
 * the same row — which would double-count [RefreshBandwidthStore.add] against the
 * 500 MB/day cap. This matches Android, where the WorkManager `OneTimeWorkRequest`
 * runs promptly whether foreground or background.
 *
 * The foreground check reads [AppLifecycleObserver.isInForeground] via `.first()`.
 * That flow is a cold `callbackFlow` that reads `UIApplication.applicationState`
 * fresh at each subscription, so `.first()` is a genuine point-in-time foreground
 * read (no staleness window) — the same abstraction the SSE gate and the other
 * background schedulers already consume, injected rather than a direct
 * `UIApplication` call so the routing stays unit-testable.
 *
 * ## Reactive drain — one conflated channel, one long-lived collector
 *
 * A single collector launched on the injected application scope consumes a
 * [Channel.CONFLATED] `refreshTrigger`: `for (trigger in refreshTrigger) {
 * drainAllPending() }`. This replaces the old imperative `while(true)` + `Mutex` +
 * `draining`/`rescanRequested` single-flight machinery:
 *
 *  - ONE collector means the drain is never run concurrently with itself, so the
 *    same PENDING row can never be processed (and its bytes tallied) twice — the
 *    invariant the old `Mutex`/`draining` flag enforced by hand.
 *  - Conflation coalesces a burst of triggers into at most one buffered wake, and
 *    a trigger that arrives WHILE a drain is in flight re-latches the channel so
 *    the collector loops once more and re-snapshots `pending()` — picking up rows
 *    inserted during the previous pass (`DownloadsAligner` upserts PENDING before
 *    calling `enqueueRefresh`). This is what the old `rescanRequested` flag did.
 *  - A row marked DONE in one pass drops out of the next pass's `pending()`
 *    snapshot, so the re-latch never re-processes an already-drained row.
 */
internal class IosBackgroundRefreshScheduler(
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
    private val appLifecycleObserver: AppLifecycleObserver,
    private val submitter: BgRefreshTaskSubmitter,
    applicationScope: CoroutineScope,
) : BackgroundRefreshScheduler, KoinComponent {

    // Lazy-injected to avoid any Scheduler ⇄ Repository/aligner constructor cycle.
    private val downloadRepository: DownloadRepository by inject()
    private val refreshBudgetDao: RefreshBudgetDao by inject()
    private val downloadDao: DownloadDao by inject()
    private val bandwidthStore: RefreshBandwidthStore by inject()

    // CONFLATED: a burst of foreground SSE triggers collapses to one wake, and a
    // trigger landing mid-drain re-latches so the collector re-snapshots pending()
    // once more (replaces the old rescanRequested flag). trySend never suspends.
    private val refreshTrigger = Channel<Unit>(Channel.CONFLATED)

    init {
        // ONE long-lived collector on the process-lifetime application scope. Because
        // there is exactly one, the drain is never concurrent with itself, so no row
        // is ever processed twice (the guarantee the old Mutex/draining flag hand-rolled).
        applicationScope.launch(dispatchers.io) {
            for (trigger in refreshTrigger) {
                // drainAllPending already swallows per-row / snapshot failures, but guard
                // the collector itself: an unexpected escape must not kill the sole
                // long-lived drain loop for the rest of the process lifetime.
                try {
                    drainAllPending()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    logger.warn(tag = TAG, message = "refresh drain pass threw — collector continues", throwable = e)
                }
            }
        }
    }

    override suspend fun enqueueRefresh(fileId: String) = withContext(dispatchers.io) {
        // `.first()` on the cold callbackFlow reads UIApplication.applicationState
        // fresh — a true point-in-time foreground read.
        if (appLifecycleObserver.isInForeground.first()) {
            // App is OPEN → refresh immediately over URLSession, the same as a
            // foreground Download. No BGTask (a BGTask that also drains would
            // double-count bandwidth against the daily cap).
            refreshTrigger.trySend(Unit)
            Unit
        } else {
            val submitted = submitter.submit(null)
            if (!submitted) {
                // BGTaskScheduler rejected the submission (typical on the iOS
                // simulator where BGProcessingTask is unsupported, or on a device
                // with Background App Refresh disabled). Without this fallback the
                // PENDING refresh_budget row never drains. Mirrors the download
                // scheduler's foreground fallback.
                refreshTrigger.trySend(Unit)
            }
            Unit
        }
    }

    override suspend fun schedulePeriodic() = withContext(dispatchers.io) {
        // Recurring catch-up (Phase J+). iOS has no true PeriodicWorkRequest — we
        // submit a BGProcessingTask with `earliestBeginDate = now + 15 min` as a
        // FLOOR and re-submit it from the handler's completion path
        // (IosDownloadRefreshBGTaskHandler) so the cadence self-sustains, mirroring
        // IosEditEnvelopeBGTask. iOS still runs it opportunistically (often far
        // less often than 15 min), so on iOS the cold-start reconcile + live SSE
        // remain the primary freshness mechanisms; this is best-effort gravy.
        // Idempotent: iOS dedups by identifier, so a re-submit just updates
        // earliestBeginDate. No foreground fallback here — schedulePeriodic only
        // registers the cadence; the foreground fallback belongs to enqueueRefresh.
        submitter.submit(PERIODIC_INTERVAL_SECONDS)
        Unit
    }

    override suspend fun cancelAll() = withContext(dispatchers.io) {
        submitter.cancel()
    }

    /** One PENDING-table snapshot + per-row drain pass. Snapshot/row failures are
     * swallowed (row stays PENDING for the next pass); [CancellationException] is
     * rethrown so structured cancellation still propagates. */
    private suspend fun drainAllPending() {
        val pending = try {
            refreshBudgetDao.pending()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warn(tag = TAG, message = "foreground drain snapshot failed", throwable = e)
            return
        }
        for (row in pending) {
            try {
                drainRefreshRow(
                    fileId = row.fileId,
                    targetVersionId = row.targetVersionId,
                    downloadRepository = downloadRepository,
                    refreshBudgetDao = refreshBudgetDao,
                    downloadDao = downloadDao,
                    bandwidthStore = bandwidthStore,
                    logger = logger,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                logger.warn(
                    tag = TAG,
                    message = "foreground drain threw — row stays PENDING for next launch",
                    throwable = e,
                )
            }
        }
    }

    companion object {
        /**
         * Must match the entry in `iosApp/iosApp/Info.plist` under
         * `BGTaskSchedulerPermittedIdentifiers` and the `forTaskWithIdentifier`
         * passed to `BGTaskScheduler.shared.register` in `iOSApp.swift`. Distinct
         * from [IosBackgroundDownloadScheduler.TASK_IDENTIFIER] so a refresh can
         * never collide with a live W5b download.
         */
        const val TASK_IDENTIFIER: String = "com.plcoding.foldio.downloadRefresh"

        /** 15-min FLOOR for the recurring catch-up (parity with the Android worker). */
        const val PERIODIC_INTERVAL_SECONDS: Double = 15.0 * 60.0

        const val TAG = "IosBGRefresh"
    }
}

/**
 * Outcome of a single proactive-refresh drain — mirrors the Android Worker's
 * success / transient / terminal tri-state. The granted-BG handler uses
 * [TRANSIENT] to know a row stays PENDING (so it may need a reschedule).
 */
internal enum class RefreshDrainOutcome { SUCCESS, TRANSIENT, TERMINAL }

/**
 * Shared single-row proactive-refresh drain used by BOTH the
 * [IosBackgroundRefreshScheduler] foreground fallback and the granted-BG
 * [IosDownloadRefreshBGTaskHandler], so the success / transient / terminal row
 * disposition is defined exactly once and matches the Android
 * [DownloadRefreshWorker]:
 *
 *  - success → [RefreshBudgetDao.markDone] + tally the POST-swap cached size
 *    (`downloads.sizeBytes`, the same source the Android Worker reads) against
 *    the daily budget;
 *  - transient transport error → leave the row PENDING for the next pass
 *    ([RefreshDrainOutcome.TRANSIENT]);
 *  - terminal error → mark the row DONE so a permanently-failing target can't
 *    wedge the queue (a later SSE/reconcile re-upserts PENDING if still stale).
 *
 * Delegates entirely to the EXISTING [DownloadRepository.refreshDownload] — the
 * only writer of the live `downloads` `(versionId, wrappedDek, localCiphertextPath)`
 * triple, which it swaps atomically (no-break-offline invariant). No master key.
 */
internal suspend fun drainRefreshRow(
    fileId: String,
    targetVersionId: String,
    downloadRepository: DownloadRepository,
    refreshBudgetDao: RefreshBudgetDao,
    downloadDao: DownloadDao,
    bandwidthStore: RefreshBandwidthStore,
    logger: FoldioLogger,
): RefreshDrainOutcome {
    val tag = IosBackgroundRefreshScheduler.TAG
    return when (val r = downloadRepository.refreshDownload(fileId, targetVersionId)) {
        is DomainResult.Success -> {
            val now = Clock.System.now().toEpochMilliseconds()
            refreshBudgetDao.markDone(fileId, lastRefreshAt = now)
            val refreshedBytes = downloadDao.byFileId(fileId)?.sizeBytes ?: 0L
            bandwidthStore.add(refreshedBytes)
            logger.debug(
                tag,
                "refresh done fileId=${fileId.take(8)} -> v${targetVersionId.take(8)} (${refreshedBytes}B)",
            )
            RefreshDrainOutcome.SUCCESS
        }

        is DomainResult.Failure ->
            if (r.error.isRefreshTransient()) {
                logger.debug(tag, "refresh transient fileId=${fileId.take(8)} (${r.error}) -> stays PENDING")
                RefreshDrainOutcome.TRANSIENT
            } else {
                val now = Clock.System.now().toEpochMilliseconds()
                refreshBudgetDao.markDone(fileId, lastRefreshAt = now)
                logger.warn(tag, "refresh terminal fileId=${fileId.take(8)} (${r.error})")
                RefreshDrainOutcome.TERMINAL
            }
    }
}

/**
 * Same transient-classification the Android [DownloadRefreshWorker] uses:
 * retry-worthy transport errors stay PENDING; everything else (auth, not-found,
 * disk-full, malformed) is terminal.
 */
internal fun DataError.isRefreshTransient(): Boolean = when (this) {
    DataError.Remote.NO_INTERNET,
    DataError.Remote.REQUEST_TIMEOUT,
    DataError.Remote.SERVER_ERROR,
    DataError.Remote.SERVICE_UNAVAILABLE,
    DataError.Remote.TOO_MANY_REQUESTS,
    DataError.Connection.NOT_CONNECTED,
    -> true

    else -> false
}
