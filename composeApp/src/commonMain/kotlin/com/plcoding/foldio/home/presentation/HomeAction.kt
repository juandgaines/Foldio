package com.plcoding.foldio.home.presentation

import com.plcoding.foldio.filemanagement.domain.Item

sealed interface HomeAction {
    data object Refresh : HomeAction
    /**
     * Issue #180 — pull-to-refresh gesture from [FoldioPullToRefresh] wrapping
     * the Home body. Re-fetches storage usage + recents in parallel and flips
     * `state.isRefreshing` while in flight. Routes through the same data path
     * as [Refresh] but owns the visible indicator state; the existing
     * `isLoading` flag is reserved for the initial-load skeleton gate
     * (`isInitialLoading`) and must not double as the pull-indicator signal.
     */
    data object OnPullToRefresh : HomeAction
    data object RetrySyncConnection : HomeAction
    data object DismissError : HomeAction
    data object DismissStorageWarning : HomeAction
    data object OnSeeAllRecentsClick : HomeAction
    data object OnOperationsPillClick : HomeAction
    data object OnStorageWarningClick : HomeAction
    data class OnFileClick(val item: Item) : HomeAction

    // PR #63 fix-loop-2 additions
    /** Tap on the top-bar avatar — opens the account / settings surface. */
    data object OnAccountClick : HomeAction

    /** AC-W6-002: top-bar Search icon tap. */
    data object OnSearchClick : HomeAction
    /** Primary CTA on the full-error state — re-triggers both loads. */
    data object OnRetryAll : HomeAction
    /** Secondary CTA on the full-error state — routes to offline files. */
    data object OnGoToOfflineFiles : HomeAction
}
