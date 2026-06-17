package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.domain.BackgroundExportScheduler

/**
 * iOS [BackgroundExportScheduler] (#298) — hands the export to [IosExportEngine]
 * (cache-hit decrypt, else resolve the presigned URL + wrappedDek, persist an
 * `export_jobs` row, start a background NSURLSession download). Co-located with the
 * engine in externaledit.data (the interface is in core.domain) so there's no
 * cross-feature concrete edge; thin — all state/crypto/I/O live in the engine.
 */
internal class IosBackgroundExportScheduler(
    private val engine: IosExportEngine,
) : BackgroundExportScheduler {

    override suspend fun enqueueExport(
        fileId: String,
        versionId: String,
        displayName: String,
        mimeType: String,
    ) {
        engine.enqueueExport(fileId, versionId, displayName, mimeType)
    }
}
