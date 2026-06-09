package com.plcoding.foldio.downloads.data.database

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * One row per pinned (offline) file scheduled for a proactive background refresh
 * (Phase J / issue #199). Doubles as the durable, cross-platform pending-refresh
 * queue the platform runners (Android `DownloadRefreshWorker` / iOS
 * `IosDownloadRefreshBGTaskHandler`) drain after a process restart — parity with
 * the `downloads` table's own restart-durability.
 *
 * Keyed by [fileId] (NOT a per-attempt id like `downloads.downloadId`) so an SSE
 * storm of `ITEM_UPDATED` events for the same file coalesces to a single row via
 * `@Upsert`: the latest event wins and overwrites [targetVersionId], so the
 * runner always refreshes to the most-recent server version rather than chasing
 * each intermediate one.
 *
 * Stored columns:
 *
 *  - `fileId` — canonical UUID string of the pinned file, PK. One pending refresh
 *    per file at a time.
 *  - `targetVersionId` — the server `currentVersionId` the file should be
 *    refreshed to. Overwritten on every upsert so a burst collapses to the
 *    newest target.
 *  - `status` — [RefreshBudgetStatus] name (`PENDING` / `DONE`). Stored as the
 *    enum name string (human-debuggable, additive-safe) rather than an ordinal
 *    so reordering the enum can't silently re-map persisted rows — same
 *    convention as [DownloadEntity.state].
 *  - `lastRefreshAt` — epoch millis of the last completed refresh for this file,
 *    null until the first one lands. Backs the 5-minute per-file rate limit in
 *    the Slice 2 gate so an event storm can't hammer the network.
 *  - `createdAt` — enqueue time (epoch millis) of the current pending refresh.
 *
 * The whole `FoldioDatabase` is SQLCipher-encrypted at rest (see
 * `DatabaseFactory.android.kt` / `.ios.kt`), so these file ids / version ids are
 * encrypted on disk per CLAUDE.md §Security. The row carries no plaintext file
 * content — only the refresh bookkeeping.
 */
@Entity(tableName = "refresh_budget")
data class RefreshBudgetEntity(
    @PrimaryKey val fileId: String,
    val targetVersionId: String,
    val status: String,
    val lastRefreshAt: Long?,
    val createdAt: Long,
)

/**
 * Lifecycle of a queued proactive refresh. Closed enum so renderers / drains
 * `when` exhaustively. Persisted as the enum name in [RefreshBudgetEntity.status]
 * — mirrors [DownloadState]'s name-string persistence so reordering can't remap
 * stored rows.
 */
enum class RefreshBudgetStatus {
    /** Queued — a runner should drain this row and refresh the pinned cache. */
    PENDING,

    /** Refresh completed — the persistent cache now tracks [RefreshBudgetEntity.targetVersionId]. */
    DONE,
}
