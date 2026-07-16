package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result as DomainResult
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.core.database.DownloadDao
import com.plcoding.foldio.core.database.RefreshBudgetDao
import com.plcoding.foldio.downloads.domain.BackgroundRefreshScheduler
import com.plcoding.foldio.downloads.domain.DownloadRepository
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import platform.BackgroundTasks.BGProcessingTaskRequest
import platform.BackgroundTasks.BGTaskScheduler
import platform.Foundation.NSDate
import platform.Foundation.NSError
import platform.Foundation.dateWithTimeIntervalSinceNow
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
 * `submitTaskRequest` fails silently.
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
 * we do NOT defer to a background window. [enqueueRefresh] routes by [isForeground]:
 *
 *  - foreground → [launchForegroundDrain] only (immediate URLSession refresh);
 *  - background → submit the silent [BGProcessingTaskRequest], with the existing
 *    reject-fallback drain if the OS refuses the submission.
 *
 * The two paths are MUTUALLY EXCLUSIVE by construction: a foreground call never
 * submits a BGTask, so a single enqueue can never both drain AND run a BGTask for
 * the same row — which would double-count [RefreshBandwidthStore.add] against the
 * 500 MB/day cap. This matches Android, where the WorkManager `OneTimeWorkRequest`
 * runs promptly whether foreground or background.
 *
 * [isForeground] is an injected `suspend () -> Boolean` (reads
 * `UIApplication.applicationState` on the main dispatcher — same seam the
 * `IosTransferNotifier` binding uses) rather than a direct `UIApplication` call,
 * so the routing stays unit-testable.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal class IosBackgroundRefreshScheduler(
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
    private val isForeground: suspend () -> Boolean,
    submitTaskRequest: ((Double?) -> Boolean)? = null,
    // Test-only interposition seam: invoked once per drain pass, AFTER
    // [drainPendingOnce] and BEFORE the atomic exit-decision, so a test can land a
    // trigger in that exact window (the lost-wakeup / double-start boundary).
    // Production leaves it a no-op with zero overhead.
    private val onPassBoundary: suspend () -> Unit = {},
) : BackgroundRefreshScheduler, KoinComponent {

    // Lazy-injected to avoid any Scheduler ⇄ Repository/aligner constructor cycle.
    private val downloadRepository: DownloadRepository by inject()
    private val refreshBudgetDao: RefreshBudgetDao by inject()
    private val downloadDao: DownloadDao by inject()
    private val bandwidthStore: RefreshBandwidthStore by inject()

    // BGTask-submission seam. Production leaves it null → the real [submitRequest]
    // (hits BGTaskScheduler). Tests pass a recording fake so the test host — where
    // BGTaskScheduler is unavailable — is never touched.
    private val submitTaskRequest: (Double?) -> Boolean =
        submitTaskRequest ?: { earliest -> submitRequest(earliest) }

    // Process-wide scope for the foreground drain. Survives ViewModel clears.
    // SupervisorJob so one failed refresh doesn't tear down siblings.
    private val fallbackScope = CoroutineScope(SupervisorJob() + dispatchers.io)

    // Single-flight coalescing for the foreground drain (see [launchForegroundDrain]).
    // Guards [draining] / [rescanRequested]; both are only ever touched inside withLock.
    private val drainStateGuard = Mutex()
    private var draining = false
    private var rescanRequested = false

    override suspend fun enqueueRefresh(fileId: String) = withContext(dispatchers.io) {
        if (isForeground()) {
            // App is OPEN → refresh immediately over URLSession, the same as a
            // foreground Download. No BGTask (a BGTask that also drains would
            // double-count bandwidth against the daily cap).
            launchForegroundDrain()
        } else {
            val submitted = submitTaskRequest(null)
            if (!submitted) {
                // BGTaskScheduler rejected the submission (typical on the iOS
                // simulator where BGProcessingTask is unsupported, or on a device
                // with Background App Refresh disabled). Without this fallback the
                // PENDING refresh_budget row never drains. Mirrors the download
                // scheduler's foreground fallback.
                launchForegroundDrain()
            }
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
        submitTaskRequest(PERIODIC_INTERVAL_SECONDS)
        Unit
    }

    override suspend fun cancelAll() = withContext(dispatchers.io) {
        cancelRequest()
    }

    /**
     * Returns `true` when the BGTask request was scheduled, `false` when iOS
     * rejected the submission (caller falls back to a foreground drain).
     *
     * [earliestBeginInSeconds] (when non-null) sets `earliestBeginDate` — the
     * FLOOR before iOS may run the task. `null` (the [enqueueRefresh] reactive
     * path) means "as soon as the OS is willing".
     */
    private fun submitRequest(earliestBeginInSeconds: Double? = null): Boolean {
        val request = BGProcessingTaskRequest(identifier = TASK_IDENTIFIER)
        request.requiresNetworkConnectivity = true
        request.requiresExternalPower = false
        if (earliestBeginInSeconds != null) {
            request.earliestBeginDate = NSDate.dateWithTimeIntervalSinceNow(earliestBeginInSeconds)
        }
        return memScoped {
            val errPtr = alloc<ObjCObjectVar<NSError?>>()
            val ok = BGTaskScheduler.sharedScheduler.submitTaskRequest(request, errPtr.ptr)
            if (!ok) {
                val err = errPtr.value
                logger.warn(
                    tag = TAG,
                    message = "submitTaskRequest rejected (code=${err?.code ?: -1}): " +
                        (err?.localizedDescription ?: "unknown") +
                        " — falling back to foreground drain",
                )
            }
            ok
        }
    }

    /**
     * Immediate foreground refresh (and the BGTask-unavailable fallback). Drains
     * EVERY PENDING `refresh_budget` row in-process via the shared [drainRefreshRow]
     * (which delegates to the EXISTING [DownloadRepository.refreshDownload] — no
     * master key, ciphertext at rest, ADR-019/ADR-026 §5). Best-effort, silent — a
     * transient row stays PENDING for the next pass, a terminal row is marked DONE
     * so it can't wedge the queue.
     *
     * ## Single-flight coalescing
     *
     * Now that a foreground SSE event drives this drain directly, two rapid
     * `ITEM_UPDATED` events would spawn two concurrent drains, each iterating the
     * SAME PENDING rows → the same row processed twice (double download + double
     * [RefreshBandwidthStore.add]). [draining] admits only ONE drain loop at a time.
     *
     * A second trigger while a loop runs does NOT queue a parallel loop — it sets
     * [rescanRequested], and the running loop re-snapshots `pending()` after its
     * current pass. This is required, not just an optimisation: `DownloadsAligner`
     * upserts the PENDING row BEFORE calling `enqueueRefresh`, but the running loop
     * may have ALREADY snapshotted `pending()` before that upsert landed — so
     * without the re-scan the second file would sit PENDING until the next
     * BGTask / reconcile. The re-scan drains it promptly while still never running
     * two loops over the same row (a row marked DONE in pass N drops out of pass
     * N+1's `pending()` snapshot, so it is never re-processed).
     *
     * ## Exit is a single atomic locked decision — no post-loop reset
     *
     * The loop's exit check and the `draining = false` release happen in ONE locked
     * block together with the [rescanRequested] read: either a pending re-scan is
     * consumed (loop again, ownership retained) OR ownership is released and we exit.
     * There is deliberately NO `finally`/post-loop reset of [draining]:
     *
     *  - a post-loop reset would be a SECOND lock acquisition with [draining] still
     *    `true` in between — a trigger landing in that window sets [rescanRequested]
     *    only for the reset to wipe it (lost wakeup); and
     *  - it would also clobber the [draining] a freshly-started loop (a trigger that
     *    raced our release) now legitimately owns (double-start → two loops over the
     *    same row → double `bandwidthStore.add`).
     *
     * [drainPendingOnce] swallows every non-cancellation throwable, so the loop body
     * throws ONLY [CancellationException]; the happy path therefore never needs a
     * reset. The catch below runs only when this coroutine still owns [draining]
     * (it never reached the atomic-release branch). Cancellation here means
     * process-scope teardown (logout / process death) — a re-scan lost on that path
     * is covered by the BGTask / cold-start reconcile backstop, which is acceptable.
     */
    private fun launchForegroundDrain() {
        fallbackScope.launch {
            val started = drainStateGuard.withLock {
                if (draining) {
                    // A loop is already running; fold this trigger into it.
                    rescanRequested = true
                    false
                } else {
                    draining = true
                    true
                }
            }
            if (!started) return@launch

            try {
                while (true) {
                    drainPendingOnce() // throws only CancellationException (see above)
                    onPassBoundary() // no-op in production; test seam for the pass→release window
                    val exit = drainStateGuard.withLock {
                        if (rescanRequested) {
                            // A concurrent trigger arrived mid-pass — drain again,
                            // keeping ownership of [draining].
                            rescanRequested = false
                            false
                        } else {
                            // Release ownership ATOMICALLY with the exit decision, so
                            // no trigger can set a flag we then discard, and no
                            // post-loop code can clobber a new owner.
                            draining = false
                            true
                        }
                    }
                    if (exit) break
                }
            } catch (ce: CancellationException) {
                // Still own [draining] here (never took the atomic-release branch).
                withContext(NonCancellable) {
                    drainStateGuard.withLock {
                        draining = false
                        rescanRequested = false
                    }
                }
                throw ce
            }
        }
    }

    /** One PENDING-table snapshot + per-row drain pass. Snapshot/row failures are
     * swallowed (row stays PENDING for the next pass); [CancellationException] is
     * rethrown so structured cancellation still propagates. */
    private suspend fun drainPendingOnce() {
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

    private fun cancelRequest() {
        // Synchronous ObjC call — no suspension point, so it cannot throw
        // CancellationException; only guard against a defensive ObjC throw.
        try {
            BGTaskScheduler.sharedScheduler.cancelTaskRequestWithIdentifier(TASK_IDENTIFIER)
        } catch (e: Throwable) {
            logger.warn(tag = TAG, message = "cancelTaskRequest threw", throwable = e)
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
