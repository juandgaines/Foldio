package com.plcoding.foldio.home.presentation

import com.plcoding.foldio.core.presentation.util.UiText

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

    // -----------------------------------------------------------------
    // Issue #182 — per-row action sheet outcomes. The host NavGraph renders
    // these as snackbars over Home (matching the FileBrowser convention).
    // -----------------------------------------------------------------

    /** Issue #149 — file source → 200 sync; new row already in Room. */
    data object ShowCopySuccessSnackbar : HomeEvent
    /** Issue #149 — folder source → 202 async; SSE COPY events follow. */
    data object ShowCopyInflightSnackbar : HomeEvent
    /** Delete succeeded — same shape as FileBrowser's single-delete success. */
    data object ShowDeleteSuccessSnackbar : HomeEvent
    /** Download queued — Sync feed surfaces the progress row (ADR-018). */
    data class ShowDownloadStartedSnackbar(val displayName: String) : HomeEvent
    /** Per-action failure (copy / delete / download) — short, error-tinted. */
    data class ShowError(val message: UiText) : HomeEvent
    /** Share row tap — surfaces the "future wave" info snackbar everywhere. */
    data object ShowShareNotYetSnackbar : HomeEvent

    /**
     * Rename / Move / Edit on Home are deferred — they require dialogs (or
     * the External-Edit gating pipeline) that live in FileBrowser. Tapping
     * those rows on the Home action sheet navigates to FileBrowser at the
     * item's parent and surfaces a short "Open in Files to <action>" toast.
     * Mirrors the existing NavigateToFile path so the routing rules stay
     * consistent — the only difference is the snackbar copy.
     */
    data class OpenInFilesForRename(val itemId: String, val parentId: String?) : HomeEvent
    data class OpenInFilesForMove(val itemId: String, val parentId: String?) : HomeEvent
    data class OpenInFilesForEdit(val itemId: String, val parentId: String?) : HomeEvent

    /**
     * AC-005-003 — open the per-file Version History screen. The host
     * NavGraph navigates to `FileVersionsRoute(itemId, itemName)` (same
     * route the FileBrowser uses).
     */
    data class NavigateToVersions(val itemId: String, val itemName: String) : HomeEvent
}
