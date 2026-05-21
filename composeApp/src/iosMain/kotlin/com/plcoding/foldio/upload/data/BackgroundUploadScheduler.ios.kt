package com.plcoding.foldio.upload.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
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
) : BackgroundUploadScheduler {

    override suspend fun enqueueUpload(uploadId: String) = withContext(dispatchers.io) {
        submitRequest()
    }

    override suspend fun cancelUpload(uploadId: String) = withContext(dispatchers.io) {
        cancelRequest()
    }

    override suspend fun cancelAllUploads() = withContext(dispatchers.io) {
        cancelRequest()
    }

    private fun submitRequest() {
        val request = BGContinuedProcessingTaskRequest(
            identifier = TASK_IDENTIFIER,
            title = REQUEST_TITLE,
            subtitle = REQUEST_SUBTITLE,
        )
        memScoped {
            val errPtr = alloc<ObjCObjectVar<NSError?>>()
            val ok = BGTaskScheduler.sharedScheduler.submitTaskRequest(request, errPtr.ptr)
            if (!ok) {
                logger.warn(
                    tag = TAG,
                    message = "submitTaskRequest rejected: " +
                        (errPtr.value?.localizedDescription ?: "unknown"),
                )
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
