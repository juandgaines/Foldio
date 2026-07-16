package com.plcoding.foldio.upload.data

import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler

import com.plcoding.foldio.core.data.lifecycle.AppLifecycleObserver
import com.plcoding.foldio.core.data.transfer.TransferPillGuard
import com.plcoding.foldio.core.data.transfer.TransferPillPolicy
import com.plcoding.foldio.core.data.transfer.osSupportsContinuedProcessingPill
import com.plcoding.foldio.core.data.transfer.submitTransferPill
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.core.domain.util.Result as DomainResult
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.upload.domain.SourceFile
import com.plcoding.foldio.upload.domain.UploadError
import com.plcoding.foldio.upload.domain.UploadRepository
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import platform.Foundation.NSFileHandle
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSURL
import platform.Foundation.fileHandleForReadingFromURL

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

    // External-edit save-back deps (ADR-030). Resolved lazily for the same
    // cycle reason: UploadRepositoryImpl depends on BackgroundUploadScheduler.
    private val uploadRepository: UploadRepository by inject()
    private val fileRepository: FileRepository by inject()
    private val workerMasterKeyProvider: WorkerMasterKeyProvider by inject()

    // Process-wide scope for the fire-and-forget save-back. SupervisorJob so one
    // failed capture doesn't tear down siblings.
    private val saveBackScope = CoroutineScope(SupervisorJob() + dispatchers.io)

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

    /**
     * iOS external-edit save-back (ADR-030 Track A — the QuickLook in-place
     * editing path for images/PDF). Track B (File Provider) does NOT come
     * through here: its reconciler calls [UploadRepository.uploadExternalEdit]
     * directly off the App-Group exchange.
     *
     * Mirrors Android's `ExternalEditUploadWorker`: resolve the item, unwrap the
     * Worker master key (never the foreground vault — this may run during a
     * background capture), wrap the edited plaintext temp as a [SourceFile], and
     * run the encrypt + `/uploads/initiate` pass via
     * [UploadRepository.uploadExternalEdit] with the open-time [baseVersionId]
     * as the OCC base. On success that call enqueues the regular transfer
     * pipeline — post-ADR-035 the bytes ride the background URLSession owned by
     * [IosUploadEngine] — so the existing progress / retry / terminal-event
     * wiring is reused.
     *
     * Runs on [saveBackScope] (fire-and-forget) so the QuickLook dismiss
     * delegate that triggers it stays responsive; the heavy encrypt happens off
     * that delegate's thread.
     *
     * ## Temp lifecycle (differs from Android's ADR-026 §6 offline-preserve)
     *
     * iOS blocks all writes while offline (cross-cutting offline requirement —
     * no offline write queue in v1), so there is no offline-edit retry window
     * to preserve a plaintext temp for. We therefore WIPE the plaintext temp on
     * every terminal outcome (success, terminal failure, network failure, or an
     * unexpected throw) to honour the encrypted-at-rest discipline (spec-015) —
     * plaintext never lingers on disk past the save-back attempt.
     */
    override suspend fun enqueueExternalEditUpload(
        existingFileId: String,
        tempFilePath: String,
        baseVersionId: String,
    ) {
        saveBackScope.launch {
            var source: SourceFile? = null
            try {
                val item = fileRepository.getCachedItem(existingFileId)
                if (item?.currentVersionId == null) {
                    logger.warn(
                        tag = TAG,
                        message = "edit save-back: item $existingFileId vanished — discarding edit",
                    )
                    return@launch
                }

                val masterKey = workerMasterKeyProvider.unwrapWorkerKey()
                if (masterKey == null) {
                    logger.warn(
                        tag = TAG,
                        message = "edit save-back: master key slot empty for $existingFileId — terminal",
                    )
                    return@launch
                }

                val size = queryFileSize(tempFilePath)
                if (size == null) {
                    logger.warn(
                        tag = TAG,
                        message = "edit save-back: temp gone/unreadable for $existingFileId",
                    )
                    return@launch
                }

                // Unlike a picked file, this temp is ours (plaintext staging), so it
                // needs no NSFileCoordinator snapshot or security-scoped lease — just
                // an open handle for IosSourceFile's random reads. Closed in `finally`.
                val handle = NSFileHandle.fileHandleForReadingFromURL(
                    NSURL.fileURLWithPath(tempFilePath),
                    null,
                )
                if (handle == null) {
                    logger.warn(
                        tag = TAG,
                        message = "edit save-back: could not open temp for $existingFileId",
                    )
                    return@launch
                }

                source = IosSourceFile(
                    handle = handle,
                    displayName = item.name,
                    mimeType = item.mimeType ?: DEFAULT_MIME,
                    length = size,
                )
                when (
                    val r = uploadRepository.uploadExternalEdit(
                        source = source,
                        parentId = item.parentId,
                        baseVersionId = baseVersionId,
                        existingFileId = item.id,
                        masterKey = masterKey,
                    )
                ) {
                    is DomainResult.Success -> logger.info(
                        tag = TAG,
                        message = "edit save-back: enqueued new version for $existingFileId " +
                            "(uploadId=${r.data})",
                    )
                    is DomainResult.Failure -> logger.warn(
                        tag = TAG,
                        message = "edit save-back: failed for $existingFileId (${r.error}) — " +
                            "edit not captured" +
                            if (r.error is UploadError.Network) " (offline?)" else "",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                logger.warn(
                    tag = TAG,
                    message = "edit save-back: unexpected failure for $existingFileId",
                    throwable = e,
                )
            } finally {
                source?.close()
                // Plaintext never lingers past the save-back attempt (spec-015).
                withContext(NonCancellable) { wipeTemp(tempFilePath) }
            }
        }
    }

    /** Plaintext temp size, or null if the file is gone/unreadable. */
    private fun queryFileSize(path: String): Long? {
        val attrs = NSFileManager.defaultManager.attributesOfItemAtPath(path, null) ?: return null
        return (attrs[NSFileSize] as? Number)?.toLong()
    }

    private fun wipeTemp(path: String) {
        try {
            NSFileManager.defaultManager.removeItemAtPath(path, null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warn(tag = TAG, message = "edit save-back: temp wipe failed", throwable = e)
        }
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

        /** Fallback when a cached item carries no mimeType on the edit save-back path. */
        private const val DEFAULT_MIME = "application/octet-stream"

        private const val TAG = "IosBGUpload"
    }
}
