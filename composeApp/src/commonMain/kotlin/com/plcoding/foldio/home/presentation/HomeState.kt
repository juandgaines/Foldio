package com.plcoding.foldio.home.presentation

import androidx.compose.runtime.Immutable
import com.plcoding.foldio.core.designsystem.components.ItemSyncStatus
import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.core.domain.storage.StorageUsage
import com.plcoding.foldio.sync.domain.SyncStatus

@Immutable
data class HomeState(
    val isLoading: Boolean = true,
    val syncStatus: SyncStatus = SyncStatus.CONNECTING,
    val activeOperationsCount: Int = 0,
    val storageSummary: StorageUsage? = null,
    val recentFiles: List<Item> = emptyList(),
    /**
     * The user's offline-available files (the pinned/COMPLETED downloads the
     * Offline Files screen lists), resolved to full [Item]s so the Home rows
     * reuse the exact same tap / overflow / actions-sheet machinery as
     * [recentFiles]. When [isOffline] is true the Home "Recent" section swaps
     * its header to "Available offline" and renders THIS list instead; online
     * it is unused. Kept fresh by [HomeViewModel.observeOfflineFiles] so it is
     * ready the instant connectivity drops.
     */
    val offlineFiles: List<Item> = emptyList(),
    val isOffline: Boolean = false,
    val inlineError: UiText? = null,
    val inlineWarning: UiText? = null,
    /**
     * Set when the user dismisses the "Can't reach server" banner while it is
     * showing due to a degraded SSE connection (`syncStatus == ERROR`). Without
     * it the banner would re-assert on the next recomposition because the gate
     * also reads `syncStatus`, making the X a visible no-op for the whole
     * degraded session. Cleared when the user retries the connection or the
     * status recovers (see [HomeViewModel.observeSyncStatus]).
     */
    val syncErrorDismissed: Boolean = false,
    /**
     * PR #63 fix-loop-2 — single uppercase letter rendered inside the
     * top-bar avatar. Sourced from the authenticated user's email (or
     * displayName once we surface one) via `SessionManager`. `null` until
     * the session source resolves; UI falls back to "?" during the gap.
     */
    val userInitial: String? = null,
    /** `true` while pull-to-refresh is in flight. Kept separate from `isLoading` so the initial-load skeleton is not re-triggered. */
    val isRefreshing: Boolean = false,
    /**
     * PR #63 fix-loop-2 — when both the storage and recents loads fail AND
     * there is no prior cached data to fall back on, the entire body is
     * replaced with a `FoldioErrorState` ("Couldn't load Home" + Try again
     * + Go to Offline files). When `false` and `inlineError != null`, the
     * banner renders inline instead and the rest of the body continues to
     * paint with whichever data did succeed.
     */
    val isFullErrorNoCache: Boolean = false,
    /**
     * Issue #182 — the Recents row the user long-pressed / opened the
     * overflow on. When non-null the `FoldioItemActionsSheet` renders for
     * that item; each action handler in [HomeViewModel] clears this back to
     * `null` before launching the operation so the sheet auto-dismisses.
     */
    val selectedItemForActions: Item? = null,
    /**
     * Inline item-action dialogs (parity with the Files section). When any of
     * these is active the actions sheet is hidden and the corresponding dialog /
     * folder picker renders for [selectedItemForActions]. [dialogError] surfaces
     * a rename/move failure inline; [isDialogLoading] disables the confirm button
     * while the request is in flight; [deleteTargetChildCount] picks the
     * empty-folder vs with-contents delete copy (null = file / still loading).
     */
    val showRenameDialog: Boolean = false,
    val showDeleteDialog: Boolean = false,
    val showMovePicker: Boolean = false,
    val deleteTargetChildCount: Int? = null,
    val dialogError: UiText? = null,
    val isDialogLoading: Boolean = false,
    /**
     * Set when the user taps Edit on a file larger than
     * [com.plcoding.foldio.filemanagement.domain.EditPolicy.LARGE_EDIT_THRESHOLD_BYTES]
     * that is not yet downloaded — drives the ">15 MB, download to edit?" dialog. Confirm
     * proceeds to the same warm-cache `edit()` launch; Cancel clears this. Null
     * = no dialog.
     */
    val pendingLargeEditItem: Item? = null,
    /**
     * #197 — per-item sync badge state, keyed by item id. Computed in
     * [HomeViewModel] from the download/offline-readiness flows via
     * [com.plcoding.foldio.core.designsystem.components.resolveItemSyncStatus].
     * Items absent from the map get no badge (no offline pin, no activity).
     * Offline-available rows resolve to AVAILABLE; in-flight downloads to
     * DOWNLOADING / DOWNLOAD_QUEUED / DOWNLOAD_FAILED.
     */
    val syncStatusByItemId: Map<String, ItemSyncStatus> = emptyMap(),
    /**
     * `true` while ≥1 pinned (offline-available) file is actively being
     * re-downloaded because its server version advanced — the real meaning of
     * "Syncing" on the storage card. Driven by
     * [com.plcoding.foldio.downloads.domain.DownloadRepository.observeRefreshingFileIds],
     * NOT by SSE connection health: the card now reflects actual content-sync
     * activity, not whether the event stream is connected.
     */
    val isPinnedSyncing: Boolean = false,
    /**
     * `true` while ≥1 file UPLOAD is in flight (new file or new version, from
     * anywhere in the app). Also drives the storage-card "Syncing" badge —
     * uploading is content-sync activity just like a pinned re-download. Driven
     * by [com.plcoding.foldio.upload.domain.UploadRepository.observeUploadsByFileId].
     */
    val isUploading: Boolean = false,
)

/**
 * True when used > 95% of total — drives both the warning banner and the
 * storage-card warning tint per AC-W45-home-021.
 */
val HomeState.isStorageCritical: Boolean
    get() {
        val summary = storageSummary ?: return false
        if (summary.totalBytes <= 0L) return false
        return summary.usedBytes.toDouble() / summary.totalBytes.toDouble() > 0.95
    }

/**
 * PR #63 fix-loop-4 — first-ever load is in flight and we have no cached data
 * to paint, AND no full-error state has fired yet. Drives the
 * `HomeInitialLoadingState` skeleton so the UI never renders an empty Home
 * body that the late-arriving full-error state would then replace (which
 * caused a visible flicker — user-reported).
 *
 * Subsequent loads (pull-to-refresh, navigation back to Home with existing
 * cache) do NOT hit this state because at least one of `storageSummary` /
 * `recentFiles` will already be populated from the prior successful fetch.
 */
val HomeState.isInitialLoading: Boolean
    get() = isLoading &&
        storageSummary == null &&
        recentFiles.isEmpty() &&
        !isFullErrorNoCache
