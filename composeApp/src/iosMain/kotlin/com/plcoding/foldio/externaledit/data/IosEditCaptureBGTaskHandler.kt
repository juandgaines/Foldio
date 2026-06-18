package com.plcoding.foldio.externaledit.data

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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.koin.mp.KoinPlatformTools
import platform.BackgroundTasks.BGProcessingTask
import platform.BackgroundTasks.BGProcessingTaskRequest
import platform.BackgroundTasks.BGTaskScheduler
import platform.Foundation.NSError
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/** Registered in `iosApp/iosApp/Info.plist` + `iOSApp.swift`. */
const val EDIT_CAPTURE_TASK_IDENTIFIER = "com.plcoding.foldio.fileProviderCapture"

/**
 * Swift → Kotlin entry point for the File Provider edit-capture `BGProcessingTask`
 * (ADR-030 Track B). Drains DIRTY App-Group exchange items into new Foldio
 * versions via [IosEditCaptureReconciler.drainAll] — the background backstop for
 * the foreground `didBecomeActive` drain (covers "user edited in another app and
 * didn't return to Foldio for a while").
 *
 * Mirrors [com.plcoding.foldio.downloads.data.IosDownloadRefreshBGTaskHandler]:
 * Koin via [KoinPlatformTools], a dedicated [SupervisorJob] scope, an
 * up-front [BGProcessingTask.setExpirationHandler], completion bridged to the main
 * queue, and — critically — a **fresh-scope** resubmit on expiration (a `launch`
 * on the cancelled drain scope would silently never run; W5b #210).
 */
@OptIn(ExperimentalForeignApi::class, ExperimentalCoroutinesApi::class)
object IosEditCaptureBGTaskHandler {

    private const val TAG = "EditCaptureBGTask"

    fun handle(task: BGProcessingTask) {
        val koin = KoinPlatformTools.defaultContext().getOrNull()
        if (koin == null) {
            task.setTaskCompletedWithSuccess(false)
            return
        }
        val dispatchers = koin.get<DispatcherProvider>()
        val logger = koin.get<FoldioLogger>()
        val reconciler = koin.get<IosEditCaptureReconciler>()
        val exchangeStore = koin.get<IosEditExchangeStore>()

        val scope = CoroutineScope(SupervisorJob() + dispatchers.io)
        val completed = CompletableDeferred<Boolean>()

        task.setExpirationHandler {
            scope.cancel("editCapture BGTask expirationHandler fired")
            logger.warn(tag = TAG, message = "edit-capture BGTask expired before drain completed")
            completed.complete(false)
        }

        scope.launch {
            try {
                reconciler.drainAll()
                completed.complete(true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                logger.warn(tag = TAG, message = "edit-capture drain threw", throwable = e)
                completed.complete(false)
            }
        }

        completed.invokeOnCompletion { cause ->
            val success = completed.getCompleted() && (cause == null)
            scope.cancel()
            // Fresh scope: the drain scope may already be cancelled (expiration).
            val rescheduleScope = CoroutineScope(SupervisorJob() + dispatchers.io)
            dispatch_async(dispatch_get_main_queue()) {
                task.setTaskCompletedWithSuccess(success)
                rescheduleScope.launch {
                    try {
                        // If items remain staged (transient failure), ask iOS to run us again.
                        if (exchangeStore.listDirty().isNotEmpty()) {
                            submitEditCaptureBGTask(logger)
                        }
                    } finally {
                        rescheduleScope.cancel()
                    }
                }
            }
        }
    }
}

/** Flat Swift call surface: `IosEditCaptureBGTaskHandlerKt.handleFileProviderCaptureBackgroundTask(task:)`. */
@OptIn(ExperimentalForeignApi::class)
fun handleFileProviderCaptureBackgroundTask(task: BGProcessingTask) {
    IosEditCaptureBGTaskHandler.handle(task)
}

/**
 * Best-effort submit of the edit-capture BGProcessingTask. Called when an edit is
 * staged (backstop if the user doesn't return to Foldio) and to re-arm when DIRTY
 * items remain. Rejection (simulator / Background App Refresh off) is logged and
 * ignored — the foreground `didBecomeActive` drain still covers the common case.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
fun submitEditCaptureBGTask(logger: FoldioLogger) {
    val request = BGProcessingTaskRequest(EDIT_CAPTURE_TASK_IDENTIFIER).apply {
        requiresNetworkConnectivity = true
        requiresExternalPower = false
    }
    memScoped {
        val errPtr = alloc<ObjCObjectVar<NSError?>>()
        val ok = BGTaskScheduler.sharedScheduler.submitTaskRequest(request, errPtr.ptr)
        if (!ok) {
            val err = errPtr.value
            logger.info(
                tag = "EditCaptureBGTask",
                message = "submit rejected (code=${err?.code ?: -1}) — foreground drain still covers it",
            )
        }
    }
}
