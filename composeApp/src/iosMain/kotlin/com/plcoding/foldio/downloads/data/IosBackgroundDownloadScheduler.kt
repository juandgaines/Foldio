package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.data.lifecycle.AppLifecycleObserver
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.downloads.domain.BackgroundDownloadScheduler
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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.BackgroundTasks.BGProcessingTaskRequest
import platform.BackgroundTasks.BGTaskScheduler
import platform.Foundation.NSError

/**
 * iOS [BackgroundDownloadScheduler] backed by `BGTaskScheduler` using a silent
 * [BGProcessingTaskRequest] — the parity sibling of Android's WorkManager
 * download Worker (W5b PR3) and the iOS counterpart shape of
 * [com.plcoding.foldio.externaledit.data.IosEditEnvelopeBGTaskScheduler].
 *
 * ## Why `BGProcessingTask` (silent) — NOT `BGContinuedProcessingTask`
 *
 * The upload scheduler ([com.plcoding.foldio.upload.data.IosBackgroundUploadScheduler])
 * uses `BGContinuedProcessingTaskRequest` so the user sees a Control Center pill
 * while a file they just picked uploads. "Available offline" downloads are a
 * fire-and-forget pre-fetch the user does not actively watch, so a silent
 * [BGProcessingTaskRequest] is correct:
 *
 *  - `requiresNetworkConnectivity = true` — the ranged fetch needs the network;
 *    the OS defers us until connectivity is available.
 *  - `requiresExternalPower = false` — a small encrypted-envelope fetch does not
 *    warrant gating on the charger; we want offline files to land on cellular /
 *    battery too.
 *  - No Control Center / Live Activity surface — silent housekeeping.
 *
 * ## Foreground-immediate drain (real-device fix)
 *
 * On a real device `submitTaskRequest` SUCCEEDS, so relying on the BGTask alone
 * leaves the QUEUED row un-drained until iOS grants a background window —
 * arbitrarily deferred, sometimes hours. That made a tapped "Available offline"
 * file sit QUEUED forever. Fix: when the app is in the FOREGROUND at enqueue
 * time (read once, non-leaking, from [AppLifecycleObserver]), start the
 * in-process drain immediately so the transfer begins the instant the user taps,
 * AND still submit the BGTask as the background-continuation net (in case the
 * user backgrounds mid-drain). When BACKGROUNDED at enqueue time an in-process
 * drain would be pointless (the process is suspending), so we rely on the
 * submitted BGTask; only a submission *rejection* (simulator / Background App
 * Refresh disabled) falls back to a foreground drain. The drain and a later
 * granted BGTask both resume via [DownloadRepository.resumeDownload], which reads
 * the fresh row and skips a COMPLETED one — idempotent, no double-download.
 *
 * ## Single shared identifier
 *
 * `BGTaskScheduler` permits only the small set of identifiers declared in
 * `Info.plist`'s `BGTaskSchedulerPermittedIdentifiers`; a per-(fileId,versionId)
 * identifier is not viable. The scheduler is modelled as a "wake me when there's
 * work" signal — the canonical queue lives in the durable `downloads` Room table
 * (see [BackgroundDownloadScheduler] KDoc + ADR-027). [enqueueDownload] and
 * [cancelDownload] therefore manipulate the same shared request; the (fileId,
 * versionId) parameters are meaningful only when the handler reads the table
 * inside [IosDownloadBGTaskHandler].
 *
 * ## Cancellation semantics
 *
 * Single shared identifier ⇒ [cancelDownload] and [cancelAllDownloads] are
 * identical in effect on iOS (both cancel the one pending request) — matching
 * [IosBackgroundUploadScheduler]'s iOS-only collapse. Android keeps per-key
 * granularity.
 *
 * ## Testability
 *
 * [downloadRepositoryProvider] is a lazy provider (not a direct constructor dep)
 * so the DI graph can break the Scheduler ⇄ Repository construction cycle
 * (`DownloadRepositoryImpl` depends on `BackgroundDownloadScheduler`) WITHOUT
 * KoinComponent field injection — and so tests can inject a fake repository
 * directly. [isSyncAllowed] and [submitBgTask] are likewise seams: production
 * wires them to `WifiOnlySyncGate` and the real `BGTaskScheduler` submission;
 * tests force deterministic values (e.g. a successful submission that mimics a
 * real device).
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal class IosBackgroundDownloadScheduler(
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
    private val appLifecycleObserver: AppLifecycleObserver,
    // Lazy provider breaks the Scheduler ⇄ Repository Koin cycle (the repo depends
    // on this scheduler); resolved only when the drain actually runs.
    private val downloadRepositoryProvider: () -> DownloadRepository,
    // #145 — runtime Wi-Fi-only gate seam (production: WifiOnlySyncGate.isSyncAllowed).
    private val isSyncAllowed: suspend () -> Boolean,
    // BGTask submission seam (production: real BGTaskScheduler; tests force the
    // real-device "submission succeeds" case). Returns true when scheduled.
    private val submitBgTask: () -> Boolean = { submitBgProcessingTask(logger) },
) : BackgroundDownloadScheduler {

    // Process-wide scope for the foreground drain. Survives ViewModel clears.
    // SupervisorJob so one failed download doesn't tear down siblings.
    private val fallbackScope = CoroutineScope(SupervisorJob() + dispatchers.io)

    override suspend fun enqueueDownload(fileId: String, versionId: String) =
        withContext(dispatchers.io) {
            // One-shot read of the CURRENT foreground state (the iOS AppLifecycle
            // callbackFlow emits UIApplication.applicationState immediately, then
            // `first()` cancels — no leaked collector / observer).
            val foreground = appLifecycleObserver.isInForeground.first()
            val submitted = submitBgTask()
            when {
                foreground -> {
                    // Real-device fix: submitTaskRequest succeeds but the OS defers
                    // the background window, so start the transfer NOW; the BGTask
                    // (if submitted) is the background-continuation net.
                    logger.info(
                        tag = TAG,
                        message = "enqueue: foreground -> immediate drain + bg-submit(submitted=$submitted)",
                    )
                    launchForegroundDrain(fileId)
                }
                !submitted -> {
                    // Backgrounded AND iOS rejected the submission (typical on the
                    // simulator, or a real device with Background App Refresh
                    // disabled). Without this fallback the QUEUED row never drains.
                    logger.info(
                        tag = TAG,
                        message = "enqueue: background + submit rejected -> foreground fallback drain",
                    )
                    launchForegroundDrain(fileId)
                }
                else -> {
                    // Backgrounded with a submitted BGTask: rely on the OS wake. A
                    // foreground drain would be pointless (process is suspending).
                    logger.info(tag = TAG, message = "enqueue: background -> rely on submitted BGTask")
                }
            }
        }

    override suspend fun cancelDownload(fileId: String, versionId: String) =
        withContext(dispatchers.io) {
            cancelRequest()
        }

    override suspend fun cancelAllDownloads() = withContext(dispatchers.io) {
        cancelRequest()
    }

    /**
     * No-op on iOS (#145). `BGProcessingTaskRequest` carries no metered flag, so
     * the Wi-Fi-only preference is enforced at RUNTIME inside the drain
     * ([IosDownloadBGTaskHandler] / [launchForegroundDrain]) via [isSyncAllowed],
     * which re-reads the preference on every wake — nothing to re-enqueue.
     */
    override suspend fun rescheduleActiveWork() = Unit

    /**
     * Foreground drain: runs the ranged-fetch resume in-process via
     * [DownloadRepository.resumeDownload] (no master key — ciphertext at rest,
     * ADR-023). If the user backgrounds the app mid-drain the coroutine continues
     * until iOS suspends the process; the durable `.part` + QUEUED/DOWNLOADING row
     * let the next launch / granted BGTask resume from the cursor. Launch-and-
     * return — never blocks the suspend [enqueueDownload] on the whole download.
     * Best-effort — terminal failures are persisted FAILED by the repo itself.
     */
    private fun launchForegroundDrain(fileId: String) {
        fallbackScope.launch {
            try {
                // #145 — defer on a metered link when Wi-Fi-only is ON. The
                // durable QUEUED row stays; the next wake / launch re-attempts.
                if (!isSyncAllowed()) {
                    logger.info(
                        tag = TAG,
                        message = "Wi-Fi-only ON + metered link — deferring foreground download drain",
                    )
                    return@launch
                }
                downloadRepositoryProvider().resumeDownload(fileId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                logger.warn(
                    tag = TAG,
                    message = "Foreground drain threw — download will retry on next launch",
                    throwable = e,
                )
            }
        }
    }

    private fun cancelRequest() {
        // Synchronous ObjC call — cannot throw CancellationException (no
        // suspension point); only guard against a defensive ObjC throw.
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
         * passed to `BGTaskScheduler.shared.register` in `iOSApp.swift`.
         */
        const val TASK_IDENTIFIER: String = "com.plcoding.foldio.downloadFetch"

        private const val TAG = "IosBGDownload"

        /**
         * Submits the shared silent [BGProcessingTaskRequest]. Returns `true` when
         * scheduled, `false` when iOS rejected it (caller falls back to a
         * foreground drain). Companion function so it can be the default for the
         * [submitBgTask] seam without capturing an instance.
         */
        private fun submitBgProcessingTask(logger: FoldioLogger): Boolean {
            val request = BGProcessingTaskRequest(identifier = TASK_IDENTIFIER)
            request.requiresNetworkConnectivity = true
            request.requiresExternalPower = false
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
    }
}
