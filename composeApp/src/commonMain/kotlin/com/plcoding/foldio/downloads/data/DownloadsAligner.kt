package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.downloads.data.database.DownloadDao
import com.plcoding.foldio.downloads.domain.DownloadRepository
import com.plcoding.foldio.filemanagement.domain.Item

/**
 * Bridges item-lifecycle changes (SSE-driven or local-action-driven) onto
 * the [DownloadRepository] / `downloads` Room table so the offline cache
 * stays aligned with the canonical item state.
 *
 * Why this exists: the `downloads` table mirrors a subset of `items`
 * (`displayName`, version pointer) for offline rendering, but historically had
 * no listener for item updates. So a renamed item would show its old name in
 * Offline Files forever, and a server-deleted item would leave an orphan
 * download row pointing at a file that no longer exists. (Phase 6c device
 * triage — issue #150.)
 *
 * Called from `SyncEventDispatcher` after the file repository has refreshed /
 * invalidated its own state. Each method is a no-op when the file isn't in
 * the user's downloads — keeping it idempotent across the (most common)
 * not-downloaded case.
 */
internal class DownloadsAligner(
    private val downloadDao: DownloadDao,
    private val downloadRepository: DownloadRepository,
) {

    /**
     * Sync the downloads row's mirrored fields (currently just `displayName`)
     * to the freshly-refreshed [item]. Wired from SSE `ITEM_CREATED` /
     * `ITEM_UPDATED` (rename is folded into `ITEM_UPDATED` server-side per
     * `docs/backend-api/05-sse-events.md`).
     */
    suspend fun onItemUpserted(item: Item) {
        downloadDao.updateDisplayNameIfPresent(
            fileId = item.id,
            displayName = item.name,
        )
    }

    /**
     * Server confirmed deletion of the item — drop any persistent download
     * for it. Idempotent: `evictDownload` no-ops if the file isn't tracked.
     */
    suspend fun onItemDeleted(itemId: String) {
        downloadRepository.evictDownload(itemId)
    }
}
