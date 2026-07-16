package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.data.lifecycle.AppLifecycleObserver
import com.plcoding.foldio.core.data.transfer.TransferPillGuard
import com.plcoding.foldio.core.data.transfer.TransferPillPolicy
import com.plcoding.foldio.core.data.transfer.osSupportsContinuedProcessingPill
import com.plcoding.foldio.core.data.transfer.submitTransferPill
import com.plcoding.foldio.core.domain.BackgroundExportScheduler
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * iOS [BackgroundExportScheduler] (#298) — hands the export to [IosExportEngine]
 * (cache-hit decrypt, else resolve the presigned URL + wrappedDek, persist an
 * `export_jobs` row, start a background NSURLSession download). Co-located with the
 * engine in externaledit.data (the interface is in core.domain) so there's no
 * cross-feature concrete edge; thin — all state/crypto/I/O live in the engine.
 *
 * The only added responsibility beyond delegation is submitting the iOS-26
 * [PILL_TASK_IDENTIFIER] `BGContinuedProcessingTask` progress pill on the FOREGROUND
 * enqueue path, mirroring `IosBackgroundDownloadScheduler.maybeSubmitPill`. The pill is
 * a progress OBSERVER ([IosExportPillBGTaskHandler]) of the URLSession transfer; when it
 * can't be submitted (backgrounded / < iOS 26) the transfer + completion notifier still run.
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosBackgroundExportScheduler(
    private val engine: IosExportEngine,
    private val appLifecycleObserver: AppLifecycleObserver,
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
) : BackgroundExportScheduler {

    override suspend fun enqueueExport(
        fileId: String,
        versionId: String,
        displayName: String,
        mimeType: String,
    ) {
        if (appLifecycleObserver.isInForeground.first()) maybeSubmitPill(displayName)
        engine.enqueueExport(fileId, versionId, displayName, mimeType)
    }

    /**
     * Submit the export progress pill IFF foreground + iOS 26 (BGContinuedProcessingTask is user-
     * initiated + iOS-26-only). One aggregate pill for the in-flight exports ([TransferPillGuard]
     * dedups repeated taps). OBSERVER only — [IosExportPillBGTaskHandler] reflects the URLSession
     * transfer's progress; it never carries bytes. Graceful skip when unsupported.
     */
    private suspend fun maybeSubmitPill(displayName: String) {
        if (!TransferPillPolicy.shouldSubmitPill(isForeground = true, osSupportsPill = osSupportsContinuedProcessingPill())) return
        // Guard + submit on main so the plain guard set stays serialized (release also runs on main).
        withContext(dispatchers.main) {
            if (!TransferPillGuard.tryAcquire(PILL_TASK_IDENTIFIER)) return@withContext
            val ok = submitTransferPill(
                identifier = PILL_TASK_IDENTIFIER,
                title = "Downloading $displayName…",
                subtitle = "Saving to Downloads",
                logger = logger,
            )
            if (!ok) TransferPillGuard.release(PILL_TASK_IDENTIFIER) // let a later tap retry
        }
    }

    companion object {
        /**
         * The export PROGRESS-PILL `BGContinuedProcessingTask` id (iOS 26+). Must match `iOSApp.swift`
         * + `Info.plist`'s `BGTaskSchedulerPermittedIdentifiers`, and the Kotlin-side
         * [IosExportPillBGTaskHandler]. Distinct from the export URLSession transfer id
         * (`com.plcoding.foldio.export`) and the download pill id (`com.plcoding.foldio.downloadPill`).
         */
        const val PILL_TASK_IDENTIFIER: String = "com.plcoding.foldio.exportPill"
    }
}
