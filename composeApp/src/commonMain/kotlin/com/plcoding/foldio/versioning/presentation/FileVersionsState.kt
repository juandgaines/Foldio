package com.plcoding.foldio.versioning.presentation

import com.plcoding.foldio.core.designsystem.components.FoldioVersionState
import com.plcoding.foldio.core.designsystem.components.VersionDeviceKind
import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.versioning.domain.Version

/**
 * UI state for the Version History screen.
 *
 * The list is computed from the Room-backed [Version] list in the ViewModel
 * — the screen renders directly off [rows] (pre-formatted [VersionRowState]
 * instances), [isLoading] (first-fetch skeleton vs subsequent revalidation),
 * [errorBanner] (revalidation failed with cache present — REL-003), and
 * [errorFullScreen] (revalidation failed with no cache — REL-003 fallback).
 *
 * @property fileId Carried from the route. Used to dispatch repo calls.
 * @property fileName Carried from the route. Renders in the top bar title.
 * @property rows Pre-formatted row models, newest-first. Empty until first
 *   fetch resolves; a stable empty list is fine (the screen renders the
 *   skeleton until [isLoading] flips false).
 * @property isLoading True during the FIRST fetch only (no cache yet).
 *   Revalidation while cache is present does NOT flip this — that's
 *   reflected via [errorBanner] only if it fails.
 * @property errorBanner Top-of-list inline error banner shown when
 *   `GET /versions` failed AND cached rows exist (REL-003). Tap "Retry" to
 *   re-fetch.
 * @property errorFullScreen Full-body error scenario shown when there is
 *   no cache AND the network failed. Mutually exclusive with [rows.isNotEmpty].
 * @property isOffline Drives the offline read-only banner + disables write
 *   actions in the sheet (OFF-002).
 * @property selectedVersion The version currently driving the per-version
 *   actions sheet, or null when the sheet is closed.
 * @property showCleanupConfirm True when the destructive bulk-cleanup
 *   dialog is open (after the overflow "Delete old versions" tap).
 * @property isCleanupInflight True while the POST /cleanup is in flight.
 *   The dialog confirm button shows a spinner.
 * @property pendingPinSwitchIds Set of version IDs whose pin-toggle PATCH
 *   is in-flight. Used to guard against rapid taps (ERR-007).
 * @property pendingRestoreIds Set of version IDs whose `restoreVersion` POST
 *   is in-flight. Drives the per-row "operating" overlay + disables the
 *   sheet's Restore action so a double-tap can't fire two concurrent
 *   restores against the same row (device-test item #2).
 * @property pendingDeleteIds Set of version IDs whose `deleteVersion` is
 *   in-flight. Same operating-overlay + sheet-disable contract as
 *   [pendingRestoreIds].
 * @property restoreConfirmVersion The version awaiting a restore confirmation
 *   dialog (Issue 2), or null when the dialog is closed. Set by
 *   `OnRestoreVersion`; the actual restore fires on `ConfirmRestore`.
 * @property deleteConfirmVersion The version awaiting a delete confirmation
 *   dialog (Issue 7), or null when the dialog is closed. Set by
 *   `OnDeleteVersion` (after the isCurrent/isPinned pre-flight guards); the
 *   actual delete fires on `ConfirmDelete`.
 */
internal data class FileVersionsState(
    val fileId: String,
    val fileName: String,
    val rows: List<VersionRowState> = emptyList(),
    val isLoading: Boolean = true,
    val errorBanner: UiText? = null,
    val errorFullScreen: UiText? = null,
    val isOffline: Boolean = false,
    val selectedVersion: Version? = null,
    val showCleanupConfirm: Boolean = false,
    val isCleanupInflight: Boolean = false,
    val pendingPinSwitchIds: Set<String> = emptySet(),
    val pendingRestoreIds: Set<String> = emptySet(),
    val pendingDeleteIds: Set<String> = emptySet(),
    val restoreConfirmVersion: Version? = null,
    val deleteConfirmVersion: Version? = null,
    /**
     * Version ids that are downloaded (a COMPLETED `downloads` row) for this
     * file. A cached version opens (and previews offline) instantly and skips
     * the large-file "download first" guard. Sourced from
     * `DownloadRepository.observeDownloads()`.
     */
    val downloadedVersionIds: Set<String> = emptySet(),
    /**
     * Non-null when the user tapped "View" on a large, not-yet-downloaded
     * version: the screen shows a "download first" confirm dialog (parity with
     * the Files large-edit guard) so we never silently pull a 200 MB version
     * into the warm cache during the SAF open.
     */
    val pendingLargeViewVersion: Version? = null,
) {
    /**
     * True for any [versionId] whose pin-toggle, restore, or delete network
     * call is currently in flight. Drives the row's "operating" overlay and
     * disables the corresponding sheet action so a double-tap can't fire a
     * second concurrent request against the same row (device-test #2).
     */
    fun isVersionOperating(versionId: String): Boolean =
        versionId in pendingPinSwitchIds ||
            versionId in pendingRestoreIds ||
            versionId in pendingDeleteIds

    /** True when both rows and full-screen error are empty AND not loading — should not happen
     *  in practice since the history can never be 0, but guards the empty-render path. */
    val isEmpty: Boolean get() = rows.isEmpty() && errorFullScreen == null && !isLoading

    /** Convenience: true when the overflow "Delete old versions" entry should be enabled. */
    val canBulkCleanup: Boolean get() = rows.size > 1 && !isOffline

    /**
     * Issue 6: number of versions the bulk-cleanup would permanently delete —
     * every non-current, non-pinned row. Drives the cleanup dialog's
     * plural-aware body copy ("{N} older versions will be permanently deleted…").
     */
    val cleanupDeletableCount: Int
        get() = rows.count { !it.version.isCurrent && !it.isPinned }
}

/**
 * Pre-formatted projection of a single [Version] row used by
 * `FoldioVersionRow`. The ViewModel computes the locale-aware timestamp,
 * device-name fallback, and human size string once on each list update so
 * the row is a pure pass-through.
 *
 * Wraps the underlying [Version] so action dispatch (pin, restore, delete)
 * keeps the raw flags + ids without re-deriving them.
 */
internal data class VersionRowState(
    val version: Version,
    /**
     * Pre-formatted `vN` label as [UiText]. The composable layer resolves it
     * via `.asString()` so the ViewModel stays locale-agnostic and unit tests
     * don't need a Compose context. EXT-2 (Phase 6d fix-loop) — replaces the
     * prior raw `String` which inlined the English `"v"` prefix.
     */
    val versionLabel: UiText,
    val timestamp: String,
    /**
     * Pre-resolved device name from the server, or `null` when blank/missing.
     * The composable layer renders `stringResource(versions_unknown_device)`
     * as the locale-aware fallback when this is `null` — see F-2 fix; the
     * ViewModel stays locale-agnostic so unit tests do not need a Compose
     * context.
     */
    val deviceName: String?,
    val sizeLabel: String,
    val deviceKind: VersionDeviceKind,
    val state: FoldioVersionState,
    val isPinned: Boolean,
)
