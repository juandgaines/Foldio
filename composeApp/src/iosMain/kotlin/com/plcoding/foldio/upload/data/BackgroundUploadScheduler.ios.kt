package com.plcoding.foldio.upload.data

import com.plcoding.foldio.upload.domain.UploadTerminalEvent

import com.plcoding.foldio.upload.domain.UploadProgressObserver

import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.util.Result as DomainResult
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.core.database.PendingUploadDao
import com.plcoding.foldio.sync.domain.WifiOnlySyncGate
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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import platform.BackgroundTasks.BGContinuedProcessingTaskRequest
import platform.BackgroundTasks.BGTaskScheduler
import platform.Foundation.NSError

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

    // #145 — runtime Wi-Fi-only gate. Lazy so it doesn't widen the constructor
    // (this scheduler is bound before SyncModule in some init orders).
    private val wifiOnlySyncGate: WifiOnlySyncGate by inject()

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
     * No-op on iOS (#145). There is no frozen-constraint problem to fix:
     * `BGContinuedProcessingTaskRequest` carries no metered flag, so the
     * Wi-Fi-only preference is enforced at RUNTIME inside the drain
     * ([UploadBGTaskHandler] / [launchForegroundDrain]) via [WifiOnlySyncGate],
     * which re-reads the preference on every wake. A toggle flip therefore takes
     * effect on the next drain without any re-enqueue.
     */
    override suspend fun rescheduleActiveWork() = Unit

    /**
     * No-op on iOS — External Edit is Android-only per ADR-020. iOS would
     * need a File Provider extension; until that ships, [IosExternalEditor]
     * never reaches the save-back path that would invoke this method. Logged
     * for defensive diagnostics in case a future code path forgets the
     * platform gate.
     */
    override suspend fun enqueueExternalEditUpload(
        existingFileId: String,
        tempFilePath: String,
        baseVersionId: String,
    ) {
        logger.warn(
            tag = TAG,
            message = "enqueueExternalEditUpload reached on iOS — External Edit is Android-only (ADR-020)",
        )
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
            // #145 — runtime Wi-Fi-only gate. BGContinuedProcessingTask has no
            // metered flag, so enforce the preference here: on a metered link
            // with Wi-Fi-only ON, skip the drain (the next BGTask wake / app
            // launch re-attempts once on Wi-Fi). The durable pending_uploads row
            // stays put, so nothing is lost.
            if (!wifiOnlySyncGate.isSyncAllowed()) {
                logger.info(
                    tag = TAG,
                    message = "Wi-Fi-only ON + metered link — deferring foreground upload drain",
                )
                return@launch
            }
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

        private const val TAG = "IosBGUpload"
    }
}
