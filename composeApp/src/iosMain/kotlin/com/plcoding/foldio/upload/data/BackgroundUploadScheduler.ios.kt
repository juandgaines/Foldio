package com.plcoding.foldio.upload.data

import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler

import com.plcoding.foldio.core.data.lifecycle.AppLifecycleObserver
import com.plcoding.foldio.core.data.transfer.TransferPillGuard
import com.plcoding.foldio.core.data.transfer.TransferPillPolicy
import com.plcoding.foldio.core.data.transfer.osSupportsContinuedProcessingPill
import com.plcoding.foldio.core.data.transfer.submitTransferPill
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * iOS [BackgroundUploadScheduler]. PR4a moved the chunk byte-transfer OFF the in-process
 * `BGContinuedProcessingTask` drain and onto the out-of-process background `URLSession` owned by
 * [IosUploadEngine] (`uploadTask(fromFile:)`, id `com.plcoding.foldio.upload.transfer`). This
 * scheduler is a thin adapter — the queue lives in Room (`pending_uploads`), the URLSession
 * carries the bytes.
 *
 * The BGTask id [TASK_IDENTIFIER] is now a PROGRESS PILL, not a drain: on the foreground enqueue path
 * we submit a `BGContinuedProcessingTaskRequest` so [UploadBGTaskHandler] shows the Control Center /
 * Dynamic Island pill while the URLSession transfer runs. It OBSERVES progress only — it never moves a
 * byte (moving bytes there caused the 409 double-PUT that demoted the original pill). If not foreground
 * or not iOS 26 the pill is skipped silently; the transfer + completion notifier still work.
 *
 * [enqueueUpload] resumes the next chunk IMMEDIATELY on the foreground path (rate-limiter delay 0) so
 * the transfer starts now — never relying on a BGTask to *start* it.
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosBackgroundUploadScheduler(
    private val appLifecycleObserver: AppLifecycleObserver,
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
) : BackgroundUploadScheduler, KoinComponent {

    // Lazy to avoid the Scheduler <-> Repository <-> Engine construction cycle.
    private val engine: IosUploadEngine by inject()

    override suspend fun enqueueUpload(uploadId: String) = withContext(dispatchers.io) {
        maybeSubmitPill()
        engine.enqueueUpload(uploadId)
    }

    override suspend fun cancelUpload(uploadId: String) = withContext(dispatchers.io) {
        engine.cancelTransfer(uploadId)
    }

    override suspend fun cancelAllUploads() = withContext(dispatchers.io) {
        engine.cancelAllTransfers()
    }

    /** #145 — a URLSession task freezes its Wi-Fi-only choice at enqueue; re-driving the IN_FLIGHT
     *  rows re-evaluates the gate so a preference flip applies on the next pass. */
    override suspend fun rescheduleActiveWork() = withContext(dispatchers.io) {
        engine.resumeInterrupted()
    }

    /** No-op — External Edit is Android-only (ADR-020); iOS never reaches the save-back path. */
    override suspend fun enqueueExternalEditUpload(
        existingFileId: String,
        tempFilePath: String,
        baseVersionId: String,
    ) {
        logger.warn(tag = TAG, message = "enqueueExternalEditUpload reached on iOS — Android-only (ADR-020)")
    }

    /**
     * Submit the upload progress pill IFF foreground + iOS 26 (BGContinuedProcessingTask is user-
     * initiated + iOS-26-only). One pill for all in-flight uploads ([TransferPillGuard] dedups the
     * per-file batch calls). The generic placeholder title is replaced by the real "<file> — N%" once
     * the observer sees the first progress sample.
     */
    private suspend fun maybeSubmitPill() {
        val foreground = appLifecycleObserver.isInForeground.first()
        if (!TransferPillPolicy.shouldSubmitPill(foreground, osSupportsContinuedProcessingPill())) return
        // Guard + submit on main so the plain guard set stays serialized (release also runs on main).
        withContext(dispatchers.main) {
            if (!TransferPillGuard.tryAcquire(TASK_IDENTIFIER)) return@withContext
            val ok = submitTransferPill(
                identifier = TASK_IDENTIFIER,
                title = "Uploading",
                subtitle = "Preparing…",
                logger = logger,
            )
            if (!ok) TransferPillGuard.release(TASK_IDENTIFIER) // let a later enqueue retry
        }
    }

    companion object {
        /** The upload progress-pill BGContinuedProcessingTask id. Must match `iOSApp.swift` +
         *  `Info.plist`'s `BGTaskSchedulerPermittedIdentifiers`. Distinct from the URLSession transfer
         *  id (`com.plcoding.foldio.upload.transfer`) — this is the pill, that carries the bytes. */
        const val TASK_IDENTIFIER: String = "com.plcoding.foldio.upload"

        private const val TAG = "IosBGUpload"
    }
}
