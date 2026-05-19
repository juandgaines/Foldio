package com.plcoding.foldio.filemanagement.presentation.recents

/**
 * State for the standalone Recents tab. After the W7 Paging 3 migration the
 * items list itself lives in `RecentsViewModel.pagedItems`
 * (`Flow<PagingData<Item>>`), not in this state — the screen collects pages
 * via `collectAsLazyPagingItems()` and reads `loadState` for the
 * loading / error / empty branches.
 *
 * This state only carries cross-cutting flags that the paging stream cannot
 * express on its own — currently just [isOffline], which drives the
 * Figma Screen 6 inline-card banner.
 */
data class RecentsState(
    val isOffline: Boolean = false,
)
