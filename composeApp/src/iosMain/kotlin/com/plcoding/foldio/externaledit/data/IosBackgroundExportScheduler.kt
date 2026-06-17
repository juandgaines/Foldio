package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.domain.BackgroundExportScheduler

/**
 * iOS [BackgroundExportScheduler] (#298) — the real implementation, replacing
 * the prior no-op. Hands the export to [IosExportEngine], which:
 *
 *  1. Cache-hit → decrypts the already-cached ciphertext directly.
 *  2. Else resolves the presigned URL + wrappedDek (foreground, live bearer),
 *     persists a durable `export_jobs` row, and starts a background
 *     `NSURLSession` download that survives suspension / termination.
 *
 * The engine's URLSession delegate routes the finished bytes back, decrypts
 * them with the ADR-011 worker key, and writes the plaintext to
 * `Documents/Downloads/` (Files → On My iPhone → Foldio → Downloads), then posts
 * a `UNUserNotificationCenter` completion notification.
 *
 * Co-located with the rest of the iOS export pipeline in `externaledit.data`
 * (the interface it binds is in `core.domain`) so there is no cross-feature
 * concrete edge. Thin: all state + crypto + file I/O live in the engine.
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
