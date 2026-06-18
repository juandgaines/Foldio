package com.plcoding.foldio.upload.data

import com.plcoding.foldio.upload.domain.UploadTerminalEvent

import com.plcoding.foldio.upload.domain.UploadProgressObserver

import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.util.Result as DomainResult
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.core.database.PendingUploadDao
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.upload.domain.SourceFile
import com.plcoding.foldio.upload.domain.UploadError
import com.plcoding.foldio.upload.domain.UploadRepository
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
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import platform.BackgroundTasks.BGContinuedProcessingTaskRequest
import platform.BackgroundTasks.BGTaskScheduler
import platform.Foundation.NSError
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize

/**
 * iOS [BackgroundUploadScheduler] backed by `BGTaskScheduler` using
 * iOS 26+'s `BGContinuedProcessingTaskRequest`.
 *
 * ## Why `BGContinuedProcessingTask` over `BGProcessingTask`
 *
 * Pre-iOS-26 used `BGProcessingTaskRequest` — invisible background work
 * with an opaque ~30s budget. iOS 26 introduced
 * `BGContinuedProcessingTaskRequest` which:
 *
 * - Surfaces upload progress in Control Center / the Live Activity rail
 *   via the `title` + `subtitle` we set on the request (no custom Live
 *   Activity bundle needed).
 * - Allows the user to see and (eventually) cancel from system UI.
 * - Removes the hard ~30s execution cap for tasks the user can see
 *   running — they're explicit, not silent.
 *
 * The trade-off vs `BGProcessingTask` is system-UI presence: the user
 * sees the upload happening, which is exactly the UX the R5.2c plan's
 * "notification" requirement maps to on iOS (Android has the foreground
 * notification; iOS has the Control Center pill).
 *
 * minSdk bump from 18.2 → 26.0 in `composeApp/build.gradle.kts`,
 * `iosApp/Podfile`, and `iosApp/iosApp.xcodeproj/project.pbxproj` is the
 * prerequisite.
 *
 * ## Why a single shared identifier rather than one per `uploadId`
 *
 * `BGTaskScheduler` permits only a small number of registered identifiers per
 * app (declared in `Info.plist`'s `BGTaskSchedulerPermittedIdentifiers`).
 * Registering a per-upload identifier is not viable. We model the scheduler
 * as a "wake me when there's work" signal; the actual queue lives in the
 * `pending_uploads` Room table (canonical source of truth — see
 * [BackgroundUploadScheduler] KDoc and ADR-011). [enqueueUpload] and
 * [cancelUpload] therefore both manipulate the same shared request — the
 * `uploadId` parameter is meaningful only when the handler reads the table
 * inside `UploadBGTaskHandler`.
 *
 * ## Cancellation semantics
 *
 * - [cancelUpload] cancels the pending BGTask request. If other rows remain
 *   in `pending_uploads`, the caller is expected to re-enqueue afterwards
 *   (handled by the repository's `cancel(uploadId)` flow today — it removes
 *   the row, and any future re-trigger will pick up the rest). The iOS
 *   scheduler intentionally has no per-id granularity — see above.
 * - [cancelAllUploads] is identical to [cancelUpload] in effect on iOS
 *   (single shared identifier). It is provided so the common-side logout
 *   flow can call a uniform method across platforms; on Android the
 *   per-id and "all" variants diverge.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal class IosBackgroundUploadScheduler(
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
) : BackgroundUploadScheduler, KoinComponent {

    // Lazy-injected to avoid the Scheduler ⇄ Repository constructor cycle
    // (UploadRepositoryImpl depends on BackgroundUploadScheduler).
    private val uploadRepository: UploadRepository by inject()
    private val pendingUploadDao: PendingUploadDao by inject()

    // External-edit save-back deps (Track A, ADR-030). Resolved lazily so the
    // scheduler keeps its zero-arg-ish constructor and avoids any DI cycle.
    private val fileRepository: FileRepository by inject()
    private val workerMasterKeyProvider: WorkerMasterKeyProvider by inject()

    // Process-wide scope for the foreground-fallback drain. Survives
    // ViewModel clears (the global sheet host's LaunchedEffect would lose
    // its drain on screen leave). Uses a SupervisorJob so one failed
    // upload doesn't tear down sibling drains.
    private val fallbackScope = CoroutineScope(SupervisorJob() + dispatchers.io)

    override suspend fun enqueueUpload(uploadId: String) = withContext(dispatchers.io) {
        val submitted = submitRequest()
        if (!submitted) {
            // BGTaskScheduler rejected the submission (typical on iOS
            // simulator where BGContinuedProcessingTask is unsupported,
            // or on real devices with Background App Refresh disabled).
            // Without this fallback the upload session lives on the
            // server but no chunks ever PUT — sheet rows stay stuck
            // forever and the file is invisible to the user.
            launchForegroundDrain(uploadId)
        }
    }

    override suspend fun cancelUpload(uploadId: String) = withContext(dispatchers.io) {
        cancelRequest()
    }

    override suspend fun cancelAllUploads() = withContext(dispatchers.io) {
        cancelRequest()
    }

    /**
     * iOS external-edit save-back (ADR-030 Track A). Mirrors Android's
     * [ExternalEditUploadWorker]: resolve the item, unwrap the Worker master
     * key (never the foreground vault — this may run during a background
     * capture), wrap the edited plaintext temp as a [SourceFile], and run the
     * encrypt + `/uploads/initiate` pass via [UploadRepository.uploadExternalEdit]
     * with the open-time [baseVersionId] as the OCC base. On success that call
     * enqueues the regular chunk-PUT pipeline (so all the existing progress /
     * retry / terminal-event wiring is reused).
     *
     * Runs on [fallbackScope] (fire-and-forget) so the QuickLook editing
     * delegate that triggers it stays responsive; the heavy encrypt happens in
     * the background scope, exactly like [launchForegroundDrain].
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
        fallbackScope.launch {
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

                source = IosSourceFile(
                    absolutePath = tempFilePath,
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
     * Returns `true` when the BGTask request was successfully scheduled,
     * `false` when iOS rejected the submission (caller falls back to a
     * foreground drain).
     */
    private fun submitRequest(): Boolean {
        val request = BGContinuedProcessingTaskRequest(
            identifier = TASK_IDENTIFIER,
            title = REQUEST_TITLE,
            subtitle = REQUEST_SUBTITLE,
        )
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
     * Foreground fallback when BGTask is unavailable. Runs the chunk PUT
     * loop in-process via [UploadRepository.resume] (which reads the master
     * key from the foreground `MasterKeyVault`). If the user backgrounds
     * the app mid-drain the coroutine continues until iOS suspends the
     * process — typical foreground-grace gives ~30s, after which the
     * upload pauses and the next app launch resumes from
     * `pending_uploads.lastSuccessfulChunk`.
     *
     * Critical: this MUST emit the matching terminal event to
     * [IosUploadTerminalEventBus] after resume() settles, exactly as
     * [UploadBGTaskHandler] does on the BGTask-driven path. Without this
     * emit, the foreground [UploadProgressObserver] (running in the
     * global sheet host) never sees a terminal — sheet rows stay stuck on
     * `Queued` forever even though the upload completed server-side
     * (user-reported device-test bug: "Waiting…" row alongside two
     * "Uploaded" siblings).
     *
     * displayName is captured from the DAO BEFORE resume() runs because
     * the success path deletes the pending_uploads row.
     */
    private fun launchForegroundDrain(uploadId: String) {
        fallbackScope.launch {
            // Capture displayName before resume runs — on success the repo
            // deletes the pending_uploads row, so a post-resume lookup
            // would return null. Empty fallback is acceptable: aggregator
            // updates by uploadId, snackbar copy degrades gracefully.
            val displayName = runCatching {
                pendingUploadDao.findById(uploadId)?.displayName
            }.getOrNull().orEmpty()

            val outcome = runCatching { uploadRepository.resume(uploadId) }
            when {
                outcome.isFailure -> {
                    logger.warn(
                        tag = TAG,
                        message = "Foreground fallback drain threw — upload will retry on next launch",
                        throwable = outcome.exceptionOrNull(),
                    )
                    IosUploadTerminalEventBus.emit(
                        UploadTerminalEvent.Failed(
                            uploadId = uploadId,
                            displayName = displayName,
                            error = null,
                        ),
                    )
                }
                else -> when (val r = outcome.getOrNull()) {
                    is DomainResult.Success -> IosUploadTerminalEventBus.emit(
                        UploadTerminalEvent.Completed(
                            uploadId = uploadId,
                            displayName = displayName,
                        ),
                    )
                    is DomainResult.Failure -> IosUploadTerminalEventBus.emit(
                        UploadTerminalEvent.Failed(
                            uploadId = uploadId,
                            displayName = displayName,
                            error = r.error,
                        ),
                    )
                    null -> Unit
                }
            }
        }
    }

    private fun cancelRequest() {
        try {
            BGTaskScheduler.sharedScheduler.cancelTaskRequestWithIdentifier(TASK_IDENTIFIER)
        } catch (e: CancellationException) {
            throw e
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
        const val TASK_IDENTIFIER: String = "com.plcoding.foldio.upload"

        /**
         * Shown in Control Center / Live Activity rail. Generic so it
         * applies whether one or many uploads are running — per-upload
         * file names go in the handler-side `task.updateTitle(...)`
         * call once the handler picks a specific row to drain.
         */
        private const val REQUEST_TITLE: String = "Uploading"
        private const val REQUEST_SUBTITLE: String = "Foldio is uploading your files"

        private const val DEFAULT_MIME = "application/octet-stream"

        private const val TAG = "IosBGUpload"
    }
}
