package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.downloads.data.database.DownloadEntity
import com.plcoding.foldio.downloads.domain.DownloadState
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * W5b PR4 — pins the iOS download BGTask handler's drain-selection contract.
 *
 * The handler ([IosDownloadBGTaskHandler]) is a thin orchestrator: it snapshots
 * the durable `downloads` table and calls
 * [com.plcoding.foldio.downloads.domain.DownloadRepository.resumeDownload] for
 * each drainable row. The OS-managed `BGProcessingTask` itself is NOT a unit-test
 * surface (it needs `xcrun simctl` launch hooks — same caveat as
 * `UploadBGTaskHandlerDekContractTest`), so the testable pure-logic seam is
 * **which rows get drained**: QUEUED (never started) + DOWNLOADING (resumable
 * `.part` after app-kill), and NOT PAUSED / COMPLETED / FAILED.
 *
 * A regression here would either silently strand a QUEUED download (never
 * resumed) or wrongly re-drive a COMPLETED / user-PAUSED row.
 */
class IosDownloadBGTaskHandlerTest {

    @Test
    fun drains_queued_and_downloading_only() {
        val rows = listOf(
            row("a", DownloadState.QUEUED),
            row("b", DownloadState.DOWNLOADING),
            row("c", DownloadState.PAUSED),
            row("d", DownloadState.COMPLETED),
            row("e", DownloadState.FAILED),
        )

        val drainable = IosDownloadBGTaskHandler.drainableRows(rows)

        assertEquals(2, drainable.size)
        assertEquals(listOf("a", "b"), drainable.map { it.fileId })
    }

    @Test
    fun empty_table_yields_no_drain() {
        assertEquals(emptyList(), IosDownloadBGTaskHandler.drainableRows(emptyList()))
    }

    @Test
    fun all_terminal_yields_no_drain() {
        val rows = listOf(
            row("x", DownloadState.COMPLETED),
            row("y", DownloadState.FAILED),
            row("z", DownloadState.PAUSED),
        )

        assertEquals(emptyList(), IosDownloadBGTaskHandler.drainableRows(rows))
    }

    private fun row(fileId: String, state: DownloadState) = DownloadEntity(
        downloadId = "dl-$fileId",
        fileId = fileId,
        versionId = "v-$fileId",
        displayName = "$fileId.bin",
        state = state.name,
        bytesDownloaded = 0L,
        totalBytes = null,
        localCiphertextPath = null,
        sizeBytes = null,
        createdAt = 0L,
        lastAccessedAt = null,
        errorReason = null,
        wrappedDek = "",
        partialPath = null,
    )
}
