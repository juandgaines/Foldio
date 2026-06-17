package com.plcoding.foldio.downloads.data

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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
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
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal class IosBackgroundDownloadScheduler(
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
) : BackgroundDownloadScheduler, KoinComponent {

    // Lazy-injected to avoid the Scheduler ⇄ Repository constructor cycle
    // (DownloadRepositoryImpl depends on BackgroundDownloadScheduler).
    private val downloadRepository: DownloadRepository by inject()

    // #145 — runtime Wi-Fi-only gate (lazy; see upload scheduler).
    private val wifiOnlySyncGate: com.plcoding.foldio.sync.domain.WifiOnlySyncGate by inject()

    // Process-wide scope for the foreground-fallback drain. Survives ViewModel
    // clears. SupervisorJob so one failed download doesn't tear down siblings.
    private val fallbackScope = CoroutineScope(SupervisorJob() + dispatchers.io)

    override suspend fun enqueueDownload(fileId: String, versionId: String) =
        withContext(dispatchers.io) {
            val submitted = submitRequest()
            if (!submitted) {
                // BGTaskScheduler rejected the submission (typical on the iOS
                // simulator where BGProcessingTask is unsupported, or on a real
                // device with Background App Refresh disabled). Without this
                // fallback the QUEUED row never drains — the file stays
                // un-downloaded forever. Mirrors the upload scheduler's
                // foreground fallback.
                launchForegroundDrain(fileId)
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
     * ([IosDownloadBGTaskHandler] / [launchForegroundDrain]) via [WifiOnlySyncGate],
     * which re-reads the preference on every wake — nothing to re-enqueue.
     */
    override suspend fun rescheduleActiveWork() = Unit

    /**
     * Returns `true` when the BGTask request was scheduled, `false` when iOS
     * rejected the submission (caller falls back to a foreground drain).
     */
    private fun submitRequest(): Boolean {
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

    /**
     * Foreground fallback when BGTask is unavailable. Runs the ranged-fetch
     * resume in-process via [DownloadRepository.resumeDownload] (no master key —
     * ciphertext at rest, ADR-023). If the user backgrounds the app mid-drain
     * the coroutine continues until iOS suspends the process; the durable
     * `.part` + QUEUED/DOWNLOADING row let the next launch resume from the
     * cursor. Best-effort — terminal failures are persisted FAILED by the repo
     * itself, so there's no terminal-event bus to feed here (silent task).
     */
    private fun launchForegroundDrain(fileId: String) {
        fallbackScope.launch {
            try {
                // #145 — defer on a metered link when Wi-Fi-only is ON. The
                // durable QUEUED row stays; the next wake / launch re-attempts.
                if (!wifiOnlySyncGate.isSyncAllowed()) {
                    logger.info(
                        tag = TAG,
                        message = "Wi-Fi-only ON + metered link — deferring foreground download drain",
                    )
                    return@launch
                }
                downloadRepository.resumeDownload(fileId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                logger.warn(
                    tag = TAG,
                    message = "Foreground fallback drain threw — download will retry on next launch",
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
    }
}
