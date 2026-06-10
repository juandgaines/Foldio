package com.plcoding.foldio.home.presentation

import com.plcoding.foldio.core.presentation.util.UiText

sealed interface HomeEvent {
    data object NavigateToRecents : HomeEvent
    data object NavigateToOperationsQueue : HomeEvent
    data object NavigateToStorageSettings : HomeEvent
    data class NavigateToFile(val itemId: String, val parentId: String?) : HomeEvent

    // PR #63 fix-loop-2 additions
    /** Routes to the account / settings surface from the top-bar avatar. */
    data object NavigateToAccount : HomeEvent
    /** Routes to the offline files surface (currently aliased to the file
     *  browser; the dedicated Offline tab is a follow-up). */
    data object NavigateToOfflineFiles : HomeEvent
    /**
     * PR2 Item 6 — routes to the Files (FileBrowser) tab from the Recents
     * empty-state "Create a file" CTA. Switches bottom-nav tabs (not a
     * push), so the host uses the same tab-switch nav options the bottom bar
     * uses (singleTop + saveState/restoreState).
     */
    data object NavigateToFiles : HomeEvent

    // -----------------------------------------------------------------
    // Issue #182 — per-row action sheet outcomes. The host NavGraph renders
    // these as snackbars over Home (matching the FileBrowser convention).
    // -----------------------------------------------------------------

    // Issue #194 (scope correction): Copy on Home now stages to the app-
    // global clipboard and fires no snackbar — the visible Paste here button
    // on Files is the confirmation. ShowCopySuccessSnackbar and
    // ShowCopyInflightSnackbar are no longer emitted from Home and have been
    // removed.
    /**
     * Issue #194 polish-1 — fired the moment Copy is tapped on a Home row
     * after [com.plcoding.foldio.filemanagement.domain.clipboard.CopyClipboard.stage].
     * The NavGraph renders an Info snackbar carrying the staged file name so
     * the user knows the clipboard is armed without needing to navigate to
     * Files yet.
     */
    data class ShowClipboardStagedSnackbar(val displayName: String) : HomeEvent
    /** Delete succeeded — same shape as FileBrowser's single-delete success. */
    data object ShowDeleteSuccessSnackbar : HomeEvent
    /**
     * "Available offline" pin queued — Sync feed surfaces the progress row
     * (ADR-018). W5' preview pivot: this was previously named
     * `ShowDownloadStartedSnackbar`; the snackbar text remained the same
     * ("Downloading for offline access") but the trigger moved off the kebab
     * Download row onto the new Available-offline row.
     */
    data class ShowAvailableOfflineStartedSnackbar(val displayName: String) : HomeEvent
    /**
     * W5' preview pivot — SAF kebab Download failed to launch the picker
     * (`ExternalEditor.download` returned FAILED). Mirrors the
     * `external_download_failed` snackbar from FileVersionsViewModel. The
     * happy path (LAUNCHED / CANCELLED) is intentionally silent — picker
     * cancellation is a non-failure.
     */
    data class ShowDownloadFailedSnackbar(val displayName: String) : HomeEvent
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
