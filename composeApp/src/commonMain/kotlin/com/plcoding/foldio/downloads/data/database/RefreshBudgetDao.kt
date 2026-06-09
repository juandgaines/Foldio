package com.plcoding.foldio.downloads.data.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface RefreshBudgetDao {

    /**
     * Idempotent enqueue keyed by `fileId` (PK). An SSE burst of `ITEM_UPDATED`
     * events for the same pinned file coalesces to ONE row — each upsert
     * overwrites `targetVersionId` / `status` / `createdAt`, so the runner
     * always refreshes to the latest server version rather than chasing each
     * intermediate one. No `@Transaction`-guarded `queueIfAbsent` is needed
     * (unlike `DownloadDao`) because the PK collision IS the coalesce.
     */
    @Upsert
    suspend fun upsert(entity: RefreshBudgetEntity)

    /**
     * One-shot drain of every queued refresh, consumed by the platform runners
     * (Android `DownloadRefreshWorker` / iOS `IosDownloadRefreshBGTaskHandler`)
     * after a process restart. `'PENDING'` is the literal [RefreshBudgetStatus]
     * name persisted in the `status` column.
     */
    @Query("SELECT * FROM refresh_budget WHERE status = 'PENDING'")
    suspend fun pending(): List<RefreshBudgetEntity>

    /**
     * Reactive view of the queued refreshes. Lets the Slice 2 aligner / a future
     * devtools panel observe the pending queue without polling.
     */
    @Query("SELECT * FROM refresh_budget WHERE status = 'PENDING'")
    fun observePending(): Flow<List<RefreshBudgetEntity>>

    /**
     * One-shot lookup by file. Used by the Slice 2 gate to read `lastRefreshAt`
     * for the 5-minute per-file rate limit. PK lookup — index seek.
     */
    @Query("SELECT * FROM refresh_budget WHERE fileId = :fileId LIMIT 1")
    suspend fun byFileId(fileId: String): RefreshBudgetEntity?

    /**
     * Marks a drained refresh done and stamps the completion time. The
     * `lastRefreshAt` stamp backs the gate's rate limit on the NEXT refresh of
     * the same file. No-op if no row exists for [fileId].
     */
    @Query("UPDATE refresh_budget SET status = 'DONE', lastRefreshAt = :lastRefreshAt WHERE fileId = :fileId")
    suspend fun markDone(fileId: String, lastRefreshAt: Long)

    @Query("DELETE FROM refresh_budget WHERE fileId = :fileId")
    suspend fun delete(fileId: String)
}
