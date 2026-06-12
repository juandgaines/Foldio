package com.plcoding.foldio.filemanagement.presentation.util

import com.plcoding.foldio.core.designsystem.components.ItemDownloadFacet
import com.plcoding.foldio.core.designsystem.components.ItemSyncFacet
import com.plcoding.foldio.core.designsystem.components.ItemSyncStatus
import com.plcoding.foldio.core.designsystem.components.resolveItemSyncStatus

/**
 * #277-B item 1: per-row badge resolution that folds the network-aware
 * "offline + not cached → UNAVAILABLE" rule into the precomputed status map.
 *
 * The ViewModels publish a `syncStatusByItemId` that only carries entries for
 * items with a tracked download / conflict (those are the only ids the durable
 * feeds know about). An item with NO feed entry that is **unreachable offline**
 * (device offline AND the item has no COMPLETED download) must still render the
 * UNAVAILABLE badge so the user sees it can't be opened. That fallback can only
 * be computed at the row, where the item id is known; this pure helper keeps it
 * testable and out of the composable body.
 *
 * Precedence:
 *  - If [precomputed] is non-null, trust it — it already reflects activity /
 *    freshness / pin-based offline readiness (and CONFLICT) for this item, all
 *    of which outrank a plain offline-unreachable UNAVAILABLE.
 *  - Otherwise resolve from facets with [isOfflineUnreachable] set from
 *    `offline && !downloaded`, which yields UNAVAILABLE offline / `null`
 *    (no badge) online.
 *
 * @param precomputed the ViewModel-resolved status for this item, or `null` if
 *   the item is in neither the download nor the conflict feed.
 * @param isOffline whether the device is currently offline.
 * @param isDownloaded whether this item has a COMPLETED download (locally
 *   readable bytes).
 * @return the [ItemSyncStatus] to render, or `null` for no badge.
 */
fun resolveRowSyncStatus(
    precomputed: ItemSyncStatus?,
    isOffline: Boolean,
    isDownloaded: Boolean,
): ItemSyncStatus? {
    if (precomputed != null) return precomputed
    if (!isOffline || isDownloaded) return null
    return resolveItemSyncStatus(
        downloadFacet = ItemDownloadFacet.NONE,
        syncFacet = ItemSyncFacet.NONE,
        isStale = false,
        isOfflineUnreachable = true,
    )
}
