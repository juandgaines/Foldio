package com.plcoding.foldio.upload.data

import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * iOS [BackgroundUploadScheduler]. PR4a moved the chunk byte-transfer OFF the in-process
 * `BGContinuedProcessingTask` drain and onto the out-of-process background `URLSession` owned by
 * [IosUploadEngine] (`uploadTask(fromFile:)`, id `com.plcoding.foldio.upload.transfer`). This
 * scheduler is now a thin adapter — the queue lives in Room (`pending_uploads`), the URLSession
 * carries the bytes.
 *
 * The BGTask id `com.plcoding.foldio.upload` is no longer submitted (its in-process
 * [UploadBGTaskHandler] drain would COLLIDE with the engine → double chunk PUTs / 409). The Control
 * Center pill is dropped in this transition (plan §9.4); progress comes from the URLSession
 * `didSendBodyData` delegate → [IosUploadRunningProgressBus].
 *
 * [enqueueUpload] resumes the next chunk IMMEDIATELY on the foreground path (rate-limiter delay 0) so
 * the transfer starts now — never relying on a BGTask to *start* it.
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosBackgroundUploadScheduler(
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
) : BackgroundUploadScheduler, KoinComponent {

    // Lazy to avoid the Scheduler ⇄ Repository ⇄ Engine construction cycle.
    private val engine: IosUploadEngine by inject()

    override suspend fun enqueueUpload(uploadId: String) = withContext(dispatchers.io) {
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

    companion object {
        /** The demoted BGTask id (still registered in `iOSApp.swift` + `Info.plist`, no longer submitted). */
        const val TASK_IDENTIFIER: String = "com.plcoding.foldio.upload"

        private const val TAG = "IosBGUpload"
    }
}
