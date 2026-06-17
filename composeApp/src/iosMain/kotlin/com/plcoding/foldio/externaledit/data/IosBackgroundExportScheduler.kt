package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.externaledit.domain.BackgroundExportScheduler

/**
 * iOS [BackgroundExportScheduler] no-op (#298). iOS has no public Downloads
 * folder — its export is the in-process, user-initiated share sheet
 * (`IosExternalEditor.download` → `UIActivityViewController`), so there is no
 * background work to schedule. This binding exists only so commonMain consumers
 * resolve on both targets; it is never invoked on iOS (`IosExternalEditor` does
 * not call it).
 */
internal class IosBackgroundExportScheduler(
    private val logger: FoldioLogger,
) : BackgroundExportScheduler {

    override suspend fun enqueueExport(
        fileId: String,
        versionId: String,
        displayName: String,
        mimeType: String,
    ) {
        logger.warn(
            tag = "export",
            message = "enqueueExport is a no-op on iOS — exports go through the " +
                "in-process share sheet (fileId=$fileId)",
        )
    }
}
