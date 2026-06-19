package com.plcoding.foldio.versioning.presentation

import com.plcoding.foldio.versioning.domain.Version

/**
 * User-driven actions on the Version History screen. The ViewModel
 * pre-flights writes (delete blocked when isCurrent/isPinned per AC-005-023
 * /024) and dispatches to [com.plcoding.foldio.versioning.domain.VersionRepository].
 */
internal sealed interface FileVersionsAction {
    /** Top-bar back arrow tap → emit NavigateBack event. */
    data object OnBackClick : FileVersionsAction

    /** Pull-to-refresh / Retry on error banner → re-fetch the version list. */
    data object Refresh : FileVersionsAction

    /**
     * Dismiss tap on the error banner — clears [FileVersionsState.errorBanner]
     * WITHOUT firing a refresh. Distinct from [Refresh] (which the banner's
     * Retry button wires to): on a persistent network failure the previous
     * dismiss-as-refresh behaviour would re-set the banner the moment the
     * retry failed, leaving the user no way to hide the error.
     */
    data object DismissErrorBanner : FileVersionsAction

    /** Tap on a row body → open the per-version actions sheet (Issue 3), the
     *  same as the trailing kebab. Applies to current and past versions alike. */
    data class OnRowClick(val version: Version) : FileVersionsAction

    /** Tap on the leading pin button on a row → optimistic toggle. */
    data class OnTogglePin(val version: Version) : FileVersionsAction

    /** Tap on the trailing kebab on a row → open per-version actions sheet. */
    data class OnOpenActions(val version: Version) : FileVersionsAction

    /** Sheet drag-to-dismiss / scrim tap. */
    data object DismissSheet : FileVersionsAction

    // Per-version sheet actions ------------------------------------------------
    data class OnViewVersion(val version: Version) : FileVersionsAction
    data class OnDownloadVersion(val version: Version) : FileVersionsAction

    /** Confirm "Download to view" on the large-version guard → starts the
     *  download only (no auto-open); the user re-taps View once it's cached. */
    data object OnConfirmLargeViewDownload : FileVersionsAction
    /** Dismiss the large-version "download first" dialog without downloading. */
    data object OnDismissLargeViewDialog : FileVersionsAction

    /** Sheet "Restore" tap → dismiss sheet + open the restore confirm dialog
     *  (Issue 2). No network call until [ConfirmRestore]. */
    data class OnRestoreVersion(val version: Version) : FileVersionsAction
    /** Confirm tap inside the restore dialog → POST /restore. */
    data object ConfirmRestore : FileVersionsAction
    /** Cancel / dismiss the restore confirm dialog. */
    data object DismissRestoreConfirm : FileVersionsAction

    /** Sheet "Delete" tap → pre-flight (isCurrent/isPinned) then dismiss sheet +
     *  open the delete confirm dialog (Issue 7). No network call until
     *  [ConfirmDelete]. */
    data class OnDeleteVersion(val version: Version) : FileVersionsAction
    /** Confirm tap inside the delete dialog → DELETE /versions/{id}. */
    data object ConfirmDelete : FileVersionsAction
    /** Cancel / dismiss the delete confirm dialog. */
    data object DismissDeleteConfirm : FileVersionsAction

    // Bulk cleanup -------------------------------------------------------------
    /** Top-bar overflow "Delete old versions" tap → show confirmation dialog. */
    data object OnBulkCleanupClick : FileVersionsAction
    /** Confirm tap inside the cleanup dialog → POST /cleanup. */
    data object ConfirmBulkCleanup : FileVersionsAction
    /** Cancel / dismiss the cleanup dialog. */
    data object DismissCleanupConfirm : FileVersionsAction
}
