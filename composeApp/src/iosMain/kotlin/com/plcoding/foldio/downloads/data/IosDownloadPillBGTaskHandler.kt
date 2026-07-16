package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.data.transfer.IosTransferPillRunner
import com.plcoding.foldio.core.data.transfer.TransferPillProgressSource
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.cinterop.ExperimentalForeignApi
import org.koin.mp.KoinPlatformTools
import platform.BackgroundTasks.BGContinuedProcessingTask

/**
 * Swift -> Kotlin entry point for the download `BGContinuedProcessingTask` progress pill (id
 * [IosBackgroundDownloadScheduler.PILL_TASK_IDENTIFIER]). Registered in `iosApp/iosApp/iOSApp.swift`.
 *
 * This is a PROGRESS OBSERVER, NOT the download itself. The bytes are carried out-of-process by the
 * download background `URLSession` ([IosDownloadUrlSession]); this handler only reflects that transfer's
 * live progress (published to [IosDownloadRunningProgressBus] by [IosDownloadEngine.onProgress]) into the
 * task's `progress` + `updateTitle` so the system pill animates. Distinct from the silent
 * `com.plcoding.foldio.downloadFetch` [BGProcessingTask] wake, which drives QUEUED rows.
 *
 * Cancel from the pill -> cancel the underlying URLSession download(s). Expiration -> end the pill; the
 * transfer keeps running out-of-process and the completion notifier (commit a8243c67) fires on relaunch.
 */
@OptIn(ExperimentalForeignApi::class)
object IosDownloadPillBGTaskHandler {

    fun handle(task: BGContinuedProcessingTask) {
        val koin = KoinPlatformTools.defaultContext().getOrNull()
        if (koin == null) {
            task.setTaskCompletedWithSuccess(false)
            return
        }
        val engine = koin.get<IosDownloadEngine>()
        val runner = IosTransferPillRunner(dispatchers = koin.get(), logger = koin.get<FoldioLogger>())
        runner.run(
            task = task,
            identifier = IosBackgroundDownloadScheduler.PILL_TASK_IDENTIFIER,
            source = TransferPillProgressSource { IosDownloadRunningProgressBus.active.value },
            onCancel = { engine.cancelAllTransfers() },
        )
    }
}

/**
 * Flat Swift call surface — mirrors [handleDownloadBackgroundTask]. Kotlin/Native exports `object`
 * members awkwardly (`IosDownloadPillBGTaskHandler.shared.handle`); this gives Swift
 * `IosDownloadPillBGTaskHandlerKt.handleDownloadPillBackgroundTask(task:)`.
 */
@OptIn(ExperimentalForeignApi::class)
fun handleDownloadPillBackgroundTask(task: BGContinuedProcessingTask) {
    IosDownloadPillBGTaskHandler.handle(task)
}
