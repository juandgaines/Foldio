package com.plcoding.foldio.sync.presentation

/**
 * User interactions on the Sync tab (W5a-1). Flows into [SyncViewModel.onAction].
 */
sealed interface SyncAction {

    /** User tapped the "Retry" button in the error banner — re-opens the SSE
     *  connection via `SyncRepository.retry()` (AC-006-105). */
    data object OnRetryClick : SyncAction

    /** User selected a scope chip (AC-W5a-1-009). */
    data class OnChipSelected(val chip: SyncScopeChip) : SyncAction
}
