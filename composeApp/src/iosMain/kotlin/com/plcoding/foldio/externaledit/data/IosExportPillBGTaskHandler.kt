package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.data.transfer.IosTransferPillRunner
import com.plcoding.foldio.core.data.transfer.TransferPillProgressSource
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.cinterop.ExperimentalForeignApi
import org.koin.mp.KoinPlatformTools
import platform.BackgroundTasks.BGContinuedProcessingTask

/**
 * Swift -> Kotlin entry point for the #298 export `BGContinuedProcessingTask` progress pill (id
 * [IosBackgroundExportScheduler.PILL_TASK_IDENTIFIER]). Registered in `iosApp/iosApp/iOSApp.swift`.
 *
 * This is a PROGRESS OBSERVER, NOT the export itself. The ciphertext bytes are carried out-of-process
 * by the export background `URLSession` ([IosExportUrlSession]); this handler only reflects that
 * transfer's live progress (published to [IosExportRunningProgressBus] by [IosExportEngine.onProgress])
 * into the task's `progress` + `updateTitle` so the system pill animates. The subsequent decrypt-and-
 * write step runs in-process; the pill ends once the network transfer settles (bytes landed / failed).
 *
 * Cancel from the pill -> cancel the underlying URLSession export transfer(s). Expiration -> end the
 * pill; the transfer keeps running out-of-process and the completion notifier fires on relaunch.
 */
@OptIn(ExperimentalForeignApi::class)
object IosExportPillBGTaskHandler {

    fun handle(task: BGContinuedProcessingTask) {
        val koin = KoinPlatformTools.defaultContext().getOrNull()
        if (koin == null) {
            task.setTaskCompletedWithSuccess(false)
            return
        }
        val engine = koin.get<IosExportEngine>()
        val runner = IosTransferPillRunner(dispatchers = koin.get(), logger = koin.get<FoldioLogger>())
        runner.run(
            task = task,
            identifier = IosBackgroundExportScheduler.PILL_TASK_IDENTIFIER,
            source = TransferPillProgressSource { IosExportRunningProgressBus.active.value },
            onCancel = { engine.cancelAllTransfers() },
        )
    }
}

/**
 * Flat Swift call surface — mirrors [com.plcoding.foldio.downloads.data.handleDownloadPillBackgroundTask].
 * Kotlin/Native exports `object` members awkwardly; this gives Swift
 * `IosExportPillBGTaskHandlerKt.handleExportPillBackgroundTask(task:)`.
 */
@OptIn(ExperimentalForeignApi::class)
fun handleExportPillBackgroundTask(task: BGContinuedProcessingTask) {
    IosExportPillBGTaskHandler.handle(task)
}
