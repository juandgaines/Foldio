package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.downloads.data.database.RefreshBudgetEntity
import com.plcoding.foldio.downloads.data.database.RefreshBudgetStatus
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Phase J Slice 4 — pins the iOS proactive-refresh BGTask handler's
 * drain-selection contract (mirrors `IosDownloadBGTaskHandlerTest`).
 *
 * The handler ([IosDownloadRefreshBGTaskHandler]) is a thin orchestrator: it
 * snapshots the durable `refresh_budget` table and calls the shared
 * [drainRefreshRow] (→ [com.plcoding.foldio.downloads.domain.DownloadRepository.refreshDownload])
 * for each drainable row. The OS-managed `BGProcessingTask` itself is NOT a
 * unit-test surface (it needs `xcrun simctl` launch hooks — same caveat as the
 * download / upload handler tests), so the testable pure-logic seam is **which
 * rows get drained**: PENDING (queued by the Slice 2 gate) and NOT DONE
 * (already drained).
 *
 * A regression here would either silently strand a PENDING refresh (never run)
 * or wrongly re-drive a DONE row (a redundant network fetch + version swap).
 */
class IosDownloadRefreshBGTaskHandlerTest {

    @Test
    fun drains_pending_only() {
        val rows = listOf(
            row("a", RefreshBudgetStatus.PENDING),
            row("b", RefreshBudgetStatus.DONE),
            row("c", RefreshBudgetStatus.PENDING),
        )

        val drainable = IosDownloadRefreshBGTaskHandler.drainableRows(rows)

        assertEquals(2, drainable.size)
        assertEquals(listOf("a", "c"), drainable.map { it.fileId })
    }

    @Test
    fun empty_table_yields_no_drain() {
        assertEquals(emptyList(), IosDownloadRefreshBGTaskHandler.drainableRows(emptyList()))
    }

    @Test
    fun all_done_yields_no_drain() {
        val rows = listOf(
            row("x", RefreshBudgetStatus.DONE),
            row("y", RefreshBudgetStatus.DONE),
        )

        assertEquals(emptyList(), IosDownloadRefreshBGTaskHandler.drainableRows(rows))
    }

    private fun row(fileId: String, status: RefreshBudgetStatus) = RefreshBudgetEntity(
        fileId = fileId,
        targetVersionId = "v-$fileId",
        status = status.name,
        lastRefreshAt = null,
        createdAt = 0L,
    )
}
