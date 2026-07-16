package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.data.lifecycle.AppLifecycleObserver
import com.plcoding.foldio.core.data.transfer.TransferPillGuard
import com.plcoding.foldio.core.data.transfer.TransferPillPolicy
import com.plcoding.foldio.core.data.transfer.osSupportsContinuedProcessingPill
import com.plcoding.foldio.core.data.transfer.submitTransferPill
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.downloads.domain.BackgroundDownloadScheduler
import com.plcoding.foldio.sync.data.WifiOnlySyncGate
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.BackgroundTasks.BGProcessingTaskRequest
import platform.BackgroundTasks.BGTaskScheduler
import platform.Foundation.NSError

/**
 * iOS [BackgroundDownloadScheduler] — starts the offline-download transfer on the background
 * `URLSession` via [IosDownloadEngine] (PR2). A background-configured session gives BOTH immediate
 * start (create + resume a task the instant the user taps) AND out-of-process continuation
 * (`nsurlsessiond` carries it through suspension / termination), so the R5.2c in-process Ktor drain
 * is gone for downloads.
 *
 * The silent `BGProcessingTask` ([TASK_IDENTIFIER]) is retained only as the BACKGROUND wake (a
 * backgrounded enqueue, or a Wi-Fi-only deferral); its handler starts QUEUED rows via
 * [IosDownloadEngine.startQueued]. Force-quit DOWNLOADING recovery is the follow-up PR.
 *
 * Gating: FOREGROUND / submit-rejected → start now; BACKGROUND + submitted → rely on the wake;
 * Wi-Fi-only ON + metered ([wifiOnlySyncGate]) → skip, row stays QUEUED (#145). [cancelDownload] /
 * [cancelAllDownloads] cancel the URLSession task(s) + the shared BGTask request.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal class IosBackgroundDownloadScheduler(
    private val engine: IosDownloadEngine,
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
    private val appLifecycleObserver: AppLifecycleObserver,
    // #145 — runtime Wi-Fi-only gate; reads the DataStore-backed preference reactively at enqueue time.
    private val wifiOnlySyncGate: WifiOnlySyncGate,
    // Application-lifetime scope for the foreground start (survives ViewModel clears; SupervisorJob isolates).
    private val applicationScope: CoroutineScope,
    // BGTask submission seam (production: real BGTaskScheduler). Returns true when scheduled.
    private val submitBgTask: () -> Boolean = { submitBgProcessingTask(logger) },
) : BackgroundDownloadScheduler {

    override suspend fun enqueueDownload(fileId: String, versionId: String) =
        withContext(dispatchers.io) {
            val foreground = appLifecycleObserver.isInForeground.first()
            val submitted = submitBgTask()
            when {
                foreground -> {
                    logger.info(tag = TAG, message = "enqueue: foreground -> URLSession start + bg-net(submitted=$submitted)")
                    maybeSubmitPill()
                    launchStart(fileId, versionId)
                }
                !submitted -> {
                    logger.info(tag = TAG, message = "enqueue: background + submit rejected -> URLSession start")
                    launchStart(fileId, versionId)
                }
                else -> logger.info(tag = TAG, message = "enqueue: background -> rely on submitted BGTask resume scan")
            }
        }

    override suspend fun cancelDownload(fileId: String, versionId: String) =
        withContext(dispatchers.io) {
            cancelRequest()
            engine.cancelTransfer(fileId)
        }

    override suspend fun cancelAllDownloads() = withContext(dispatchers.io) {
        cancelRequest()
        engine.cancelAllTransfers()
    }

    /**
     * Submit the download progress pill IFF foreground + iOS 26 (BGContinuedProcessingTask is user-
     * initiated + iOS-26-only). One aggregate pill for the in-flight downloads ([TransferPillGuard]
     * dedups repeated taps). OBSERVER only — [IosDownloadPillBGTaskHandler] reflects the URLSession
     * transfer's progress; it never carries bytes. Distinct from the silent [TASK_IDENTIFIER] wake.
     */
    private suspend fun maybeSubmitPill() {
        if (!TransferPillPolicy.shouldSubmitPill(isForeground = true, osSupportsPill = osSupportsContinuedProcessingPill())) return
        // Guard + submit on main so the plain guard set stays serialized (release also runs on main).
        withContext(dispatchers.main) {
            if (!TransferPillGuard.tryAcquire(PILL_TASK_IDENTIFIER)) return@withContext
            val ok = submitTransferPill(
                identifier = PILL_TASK_IDENTIFIER,
                title = "Downloading",
                subtitle = "Preparing…",
                logger = logger,
            )
            if (!ok) TransferPillGuard.release(PILL_TASK_IDENTIFIER) // let a later tap retry
        }
    }

    /** No-op on iOS (#145) — the metered gate is enforced at [launchStart] / the BGTask handler. */
    override suspend fun rescheduleActiveWork() = Unit

    private fun launchStart(fileId: String, versionId: String) {
        applicationScope.launch(dispatchers.io) {
            try {
                if (!wifiOnlySyncGate.isSyncAllowed()) {
                    logger.info(tag = TAG, message = "Wi-Fi-only ON + metered — deferring download start for $fileId")
                    return@launch
                }
                engine.enqueueDownload(fileId, versionId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                logger.warn(tag = TAG, message = "download start threw — will retry on next wake", throwable = e)
            }
        }
    }

    private fun cancelRequest() {
        try {
            BGTaskScheduler.sharedScheduler.cancelTaskRequestWithIdentifier(TASK_IDENTIFIER)
        } catch (e: Throwable) {
            logger.warn(tag = TAG, message = "cancelTaskRequest threw", throwable = e)
        }
    }

    companion object {
        /**
         * Must match `iosApp/iosApp/Info.plist`'s `BGTaskSchedulerPermittedIdentifiers` and the
         * `forTaskWithIdentifier` in `iOSApp.swift`. Distinct from the URLSession identifier
         * (`com.plcoding.foldio.download`) — this is the BGTask wake, that is the transfer.
         */
        const val TASK_IDENTIFIER: String = "com.plcoding.foldio.downloadFetch"

        /**
         * The download PROGRESS-PILL BGContinuedProcessingTask id (iOS 26+). Must match `iOSApp.swift`
         * + `Info.plist`'s `BGTaskSchedulerPermittedIdentifiers`, and the Kotlin-side
         * [IosDownloadPillBGTaskHandler]. Distinct from [TASK_IDENTIFIER] (the silent background wake)
         * and from the URLSession transfer id (`com.plcoding.foldio.download`).
         */
        const val PILL_TASK_IDENTIFIER: String = "com.plcoding.foldio.downloadPill"

        private const val TAG = "IosBGDownload"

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
                            (err?.localizedDescription ?: "unknown"),
                    )
                }
                ok
            }
        }
    }
}
