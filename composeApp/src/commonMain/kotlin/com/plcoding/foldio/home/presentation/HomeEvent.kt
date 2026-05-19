package com.plcoding.foldio.home.presentation

sealed interface HomeEvent {
    data object NavigateToRecents : HomeEvent
    data object NavigateToOperationsQueue : HomeEvent
    data object NavigateToStorageSettings : HomeEvent
    data class NavigateToFile(val itemId: String, val parentId: String?) : HomeEvent

    /**
     * AC-W6-002: top-bar Search affordance — open the search screen with no
     * "current folder" context (Home isn't a folder), so the Search screen
     * runs Everywhere-only.
     */
    data object NavigateToSearch : HomeEvent

    // PR #63 fix-loop-2 additions
    /** Routes to the account / settings surface from the top-bar avatar. */
    data object NavigateToAccount : HomeEvent
    /** Routes to the offline files surface (currently aliased to the file
     *  browser; the dedicated Offline tab is a follow-up). */
    data object NavigateToOfflineFiles : HomeEvent
}
