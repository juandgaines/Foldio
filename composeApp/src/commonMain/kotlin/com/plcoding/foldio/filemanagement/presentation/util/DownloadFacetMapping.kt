package com.plcoding.foldio.filemanagement.presentation.util

import com.plcoding.foldio.core.designsystem.components.ItemDownloadFacet
import com.plcoding.foldio.downloads.domain.DownloadState

/**
 * Translates the downloads feature's [DownloadState] into the module-free
 * [ItemDownloadFacet] consumed by `resolveItemSyncStatus`. Lives in the
 * presentation layer (not the DS layer) so the badge mapper stays free of any
 * dependency on the downloads feature module — the ViewModels (Home / Recents /
 * Files) do this translation at the call site.
 *
 * - [DownloadState.QUEUED]      → [ItemDownloadFacet.QUEUED]      (activity)
 * - [DownloadState.DOWNLOADING] → [ItemDownloadFacet.DOWNLOADING] (activity)
 * - [DownloadState.FAILED]      → [ItemDownloadFacet.FAILED]      (activity)
 * - [DownloadState.COMPLETED]   → [ItemDownloadFacet.COMPLETED]   (offline-ready: AVAILABLE)
 * - [DownloadState.PAUSED]      → [ItemDownloadFacet.PINNED_NOT_DOWNLOADED]
 *   (a paused download is pinned but bytes are not yet present → UNAVAILABLE).
 */
fun DownloadState.toDownloadFacet(): ItemDownloadFacet = when (this) {
    DownloadState.QUEUED -> ItemDownloadFacet.QUEUED
    DownloadState.DOWNLOADING -> ItemDownloadFacet.DOWNLOADING
    DownloadState.FAILED -> ItemDownloadFacet.FAILED
    DownloadState.COMPLETED -> ItemDownloadFacet.COMPLETED
    DownloadState.PAUSED -> ItemDownloadFacet.PINNED_NOT_DOWNLOADED
}
