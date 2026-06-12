package com.plcoding.foldio.core.presentation.util

import com.plcoding.foldio.core.designsystem.components.ItemDownloadFacet
import com.plcoding.foldio.core.designsystem.components.ItemSyncFacet
import com.plcoding.foldio.core.designsystem.components.ItemSyncStatus
import com.plcoding.foldio.core.designsystem.components.resolveItemSyncStatus

/**
 * #274 review — the single source of truth for the per-item sync-status map.
 *
 * Files (`FileBrowserViewModel`), Home (`HomeViewModel`) and Recents
 * (`RecentsViewModel`) each observe the same four durable feeds
 * (`observeOfflineAvailableItems` + `observeDownloads` + `observeConflicts` +
 * `observeRefreshingFileIds`) and previously rebuilt this map with near-identical
 * `combine { … }` blocks. The repository wiring (which references three
 * feature-domain interfaces) stays in each ViewModel; the *projection* — turning
 * the already-collected facets into `Map<String, ItemSyncStatus>` — lives here so
 * the badge-priority logic has exactly ONE place to change.
 *
 * **Layering:** this builder takes already-collected data only — a facet map and
 * three id sets — and depends solely on `core/designsystem`
 * ([ItemDownloadFacet] / [ItemSyncFacet] / [resolveItemSyncStatus]). It does NOT
 * import any repository/feature interface, so `core/presentation` does not gain a
 * `core → feature` interface dependency. Each ViewModel does the trivial
 * projection at its call site:
 *
 * ```
 * combine(
 *     fileRepository.observeOfflineAvailableItems(),
 *     downloadRepository.observeDownloads(),
 *     conflictRepository.observeConflicts(),
 *     downloadRepository.observeRefreshingFileIds(),
 * ) { offlineItems, downloads, conflicts, refreshingIds ->
 *     buildItemSyncStatusMap(
 *         offlineAvailableIds = offlineItems.map { it.id }.toSet(),
 *         downloadFacetById = downloads.associate { it.fileId to it.state.toDownloadFacet() },
 *         conflictFileIds = conflicts.map { it.fileId }.toSet(),
 *         refreshingFileIds = refreshingIds,
 *     )
 * }.distinctUntilChanged().onEach { … }.launchIn(viewModelScope)
 * ```
 *
 * The resolved key set is the union of every id that has a tracked download, an
 * offline pin, a live conflict, or an in-flight pinned refresh. Items in none of
 * those feeds get their badge resolved at the row instead — via
 * [resolveRowSyncStatus], which folds the offline-unreachable fallback.
 *
 * Badge priority (delegated to [resolveItemSyncStatus]): **Activity → Freshness →
 * Offline readiness**, i.e. conflict > syncing(refresh) > download-activity >
 * offline-readiness (AVAILABLE/UNAVAILABLE) > SYNCED.
 *
 * @param offlineAvailableIds ids of items pinned + COMPLETED for offline (the
 *   `observeOfflineAvailableItems` feed). Files supplies an empty set — it does
 *   not observe that feed; its offline readiness already flows through
 *   [downloadFacetById] COMPLETED rows.
 * @param downloadFacetById per-fileId download lifecycle facet, already mapped
 *   from `DownloadState` via [toDownloadFacet] at the call site.
 * @param conflictFileIds ids with a live OCC conflict row → CONFLICT.
 * @param refreshingFileIds ids of pinned files refreshing to a new version
 *   (#281) → SYNCING. Their download row stays COMPLETED, so this is the only
 *   feed that sees the refresh.
 */
fun buildItemSyncStatusMap(
    offlineAvailableIds: Set<String>,
    downloadFacetById: Map<String, ItemDownloadFacet>,
    conflictFileIds: Set<String>,
    refreshingFileIds: Set<String>,
): Map<String, ItemSyncStatus> =
    (downloadFacetById.keys + offlineAvailableIds + conflictFileIds + refreshingFileIds)
        .associateWith { id ->
            val downloadFacet = downloadFacetById[id]
                ?: if (id in offlineAvailableIds) {
                    ItemDownloadFacet.COMPLETED
                } else {
                    ItemDownloadFacet.NONE
                }
            // Activity-tier sync facet (wins over the download facet per the
            // priority walk). CONFLICT outranks an in-flight refresh; #281: a
            // pinned file refreshing to a NEW version → SYNCING, which wins over
            // its COMPLETED→AVAILABLE offline readiness so the row shows Syncing
            // through the refresh (the `downloads` row stays COMPLETED).
            //
            // TODO(#277-B items 2 & 3 — upload side): a new-version UPLOAD of an
            // already-cached file should surface SYNCING and a failed upload
            // ERROR. Both need an OBSERVABLE per-fileId upload-activity feed,
            // which does not exist yet (#280) — left at NONE until then. The
            // download-side half (failed DOWNLOAD → DOWNLOAD_FAILED) is already
            // wired via [toDownloadFacet].
            val syncFacet = when {
                id in conflictFileIds -> ItemSyncFacet.CONFLICT
                id in refreshingFileIds -> ItemSyncFacet.SYNCING
                else -> ItemSyncFacet.NONE
            }
            resolveItemSyncStatus(
                downloadFacet = downloadFacet,
                syncFacet = syncFacet,
                // TODO(#197): emit STALE once the sync engine exposes a freshness signal.
                isStale = false,
            )
        }
