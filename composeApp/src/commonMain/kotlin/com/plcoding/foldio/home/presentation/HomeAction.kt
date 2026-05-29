package com.plcoding.foldio.home.presentation

import com.plcoding.foldio.filemanagement.domain.Item

sealed interface HomeAction {
    data object Refresh : HomeAction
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
