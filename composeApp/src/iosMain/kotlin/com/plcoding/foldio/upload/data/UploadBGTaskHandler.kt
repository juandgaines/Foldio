package com.plcoding.foldio.upload.data

import com.plcoding.foldio.core.data.transfer.IosTransferPillRunner
import com.plcoding.foldio.core.data.transfer.TransferPillProgressSource
import com.plcoding.foldio.core.data.transfer.TransferPillSnapshot
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler
import kotlinx.cinterop.ExperimentalForeignApi
import org.koin.mp.KoinPlatformTools
import platform.BackgroundTasks.BGContinuedProcessingTask

/**
 * Swift -> Kotlin entry point for the upload `BGContinuedProcessingTask` progress pill (id
 * [IosBackgroundUploadScheduler.TASK_IDENTIFIER]). Registered in `iosApp/iosApp/iOSApp.swift`.
 *
 * ## Observer, not a byte-transferrer (this is the crux)
 *
 * The chunk bytes are carried out-of-process by the upload background `URLSession` ([IosUploadUrlSession]
 * / [IosUploadEngine]) — PR4a moved them there off the old in-process Ktor drain. This handler does NOT
 * re-drive chunks, call the repository, or touch a byte: the earlier drain handler DID, which raced the
 * engine into 409 double-PUTs and got the pill demoted. It now merely REFLECTS the engine's live progress
 * (published to [IosUploadRunningProgressBus.active] by the `didSendBodyData` delegate) into the task's
 * `progress` + `updateTitle` so the system pill animates.
 *
 * Cancel from the pill -> cancel the underlying URLSession upload(s) ([BackgroundUploadScheduler.cancelAllUploads]
 * -> engine `cancelAllTransfers`). Expiration -> end the pill; the transfer keeps running out-of-process and
 * the terminal notifier (commit a8243c67) fires on relaunch. All lifecycle lives in [IosTransferPillRunner].
 *
 * Bonus: because the pill keeps the process resident while its window is open, the URLSession
 * `didSendBodyData` callbacks are delivered live — so the in-app progress bar also un-freezes for the
 * duration (the same [IosUploadRunningProgressBus] feeds both surfaces).
 */
@OptIn(ExperimentalForeignApi::class)
object UploadBGTaskHandler {

    fun handle(task: BGContinuedProcessingTask) {
        val koin = KoinPlatformTools.defaultContext().getOrNull()
        if (koin == null) {
            task.setTaskCompletedWithSuccess(false)
            return
        }
        val scheduler = koin.get<BackgroundUploadScheduler>()
        val runner = IosTransferPillRunner(dispatchers = koin.get(), logger = koin.get<FoldioLogger>())
        runner.run(
            task = task,
            identifier = IosBackgroundUploadScheduler.TASK_IDENTIFIER,
            source = TransferPillProgressSource {
                IosUploadRunningProgressBus.active.value?.let {
                    TransferPillSnapshot(title = it.displayName, fraction = it.fraction)
                }
            },
            onCancel = { scheduler.cancelAllUploads() },
        )
    }
}

/**
 * Flat Swift call surface — Kotlin/Native exports `object` members as
 * `UploadBGTaskHandler.shared.handle(...)`, which is awkward from Swift. Mirrors the download-pill /
 * download-fetch handlers.
 */
@OptIn(ExperimentalForeignApi::class)
fun handleUploadBackgroundTask(task: BGContinuedProcessingTask) {
    UploadBGTaskHandler.handle(task)
}
