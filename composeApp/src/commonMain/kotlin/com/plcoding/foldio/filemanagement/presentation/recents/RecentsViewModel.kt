package com.plcoding.foldio.filemanagement.presentation.recents

import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.core.logging.NoOpFoldioLogger

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.domain.util.onFailure
import com.plcoding.foldio.core.domain.util.onSuccess
import com.plcoding.foldio.core.presentation.util.buildItemSyncStatusMap
import com.plcoding.foldio.core.presentation.util.toDownloadFacet
import com.plcoding.foldio.downloads.domain.DownloadRepository
import com.plcoding.foldio.filemanagement.domain.EditPolicy
import com.plcoding.foldio.versioning.domain.VersionRepository
import com.plcoding.foldio.downloads.domain.DownloadState
import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.externaledit.domain.EditLaunchResult
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.clipboard.CopyClipboard
import com.plcoding.foldio.filemanagement.presentation.browser.ClipboardItem
import com.plcoding.foldio.filemanagement.presentation.util.toDispatchedUiText
import com.plcoding.foldio.upload.domain.UploadActivityStatus
import com.plcoding.foldio.upload.domain.UploadRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.external_edit_failed
import foldio.composeapp.generated.resources.external_edit_no_app
import foldio.composeapp.generated.resources.external_edit_offline_unavailable

/**
 * W7 standalone Recents tab ViewModel.
 *
 * The screen consumes [pagedItems] directly via `collectAsLazyPagingItems()`;
 * loading / error / empty state are derived from Paging 3's `LoadState`
 * rather than mirrored into [RecentsState]. The state class only carries
 * the offline flag, which is connectivity-driven and orthogonal to paging.
 *
 * Refresh routing — the VM is the single owner of refresh ONLY for
 * non-error transitions (pull-to-refresh, manual refresh actions). Those
 * dispatch [RecentsAction.Refresh], emit on [refreshSignal], and the
 * screen's `LaunchedEffect` calls `items.refresh()` on receipt. This
 * mirrors the `FileBrowserViewModel` shape and keeps pull-to-refresh
 * testable from the VM-only test surface.
 *
 * Initial-error recovery (the "Retry" CTA on the full-screen error state)
 * intentionally bypasses this VM signal and calls
 * [androidx.paging.compose.LazyPagingItems.retry] directly from the
 * screen — matching the precedent set by `FileBrowserScreen.kt`. Paging 3
 * exposes `retry()` specifically for the error-recovery path; routing it
 * through the VM would (a) duplicate state that Paging already owns,
 * (b) require the VM to subscribe to LoadState to know when to fire, and
 * (c) drift from the existing browser convention. The cost of this split
 * is a small inconsistency between "user pulled to refresh" (VM-routed)
 * and "user tapped Retry on the error screen" (direct); the benefit is
 * that each path uses the canonical Paging 3 API for its purpose.
 */
class RecentsViewModel(
    private val fileRepository: FileRepository,
    private val networkObserver: NetworkObserver,
    // Issue #182 — per-row context-menu actions dispatched from
    // FoldioItemActionsSheet. Mirrors HomeViewModel: Copy + Delete go via
    // FileRepository; Download via DownloadRepository (Sync feed handles
    // progress + failures per ADR-018, so a queue failure is best-effort
    // and does NOT raise a snackbar here).
    private val downloadRepository: DownloadRepository,
    // Unit 4 — VM-coordinated version-number lookup for the Offline `v{N}` label
    // (keeps the downloads data layer decoupled from the versioning feature).
    private val versionRepository: VersionRepository,
    /**
     * Issue #194 (scope correction) — Copy on the Recents action-sheet stages
     * the item into the app-global clipboard. Like Home, Recents does NOT
     * render a Paste here button (no `currentFolder` context for the
     * destination); the user navigates to Files to consume the clipboard.
     */
    private val copyClipboard: CopyClipboard,
    /** Kebab SAF Download hands the file to the OS picker via [ExternalEditor.download]. */
    private val externalEditor: com.plcoding.foldio.externaledit.domain.ExternalEditor,
    /**
 * #277-B item 4: live conflict feed. Mapped to [ItemSyncFacet.CONFLICT] for
     * the affected fileId so the recents row surfaces the amber conflict badge.
     */
    private val conflictRepository: com.plcoding.foldio.conflicts.domain.ConflictRepository,
    /**
     * Issue #275 — external View (single-tap open) and SAF Download both hand
     * off to another app / the SAF picker, backgrounding Foldio. Raising
     * [com.plcoding.foldio.auth.domain.ChooserActivityCoordinator] before the
     * launch makes [com.plcoding.foldio.auth.data.AutoLockController] suppress
     * the auto-lock re-lock for that round-trip (one-shot clear on return).
     */
    private val chooserActivityCoordinator: com.plcoding.foldio.auth.domain.ChooserActivityCoordinator,
    // #280: new-version uploads of existing files → Uploading / Failed badge on the row.
    // Bug C — tap-path visibility: log swallowed download-queue failures so a
    // stuck 'Available offline' pin is traceable. Defaults to no-op for tests;
    // production DI supplies the real logger (viewModelOf resolves the bound one).
    private val logger: FoldioLogger = NoOpFoldioLogger,
    private val uploadRepository: UploadRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(RecentsState())
    val state = _state.asStateFlow()

    private val eventChannel = Channel<RecentsEvent>()
    val events = eventChannel.receiveAsFlow()

    /** Guards [onItemEditClick] against a double-tap launching two gating coroutines. */
    private var editGatingItemId: String? = null

    private val _refreshSignal = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val refreshSignal = _refreshSignal.asSharedFlow()

    /**
     * AC-W7-017a / AC-W7-017b: paged recents stream backed by
     * [FileRepository.pagedRecents]. `.cachedIn(viewModelScope)` keeps
     * Paging state across configuration changes (AND-002).
     */
    val pagedItems: Flow<PagingData<Item>> =
        fileRepository.pagedRecents().cachedIn(viewModelScope)

    private var started = false

    /**
     * AC-W7-002: invoked once per screen entry from a `LaunchedEffect(Unit)`
     * in the navigation graph. Idempotent — repeated calls are a no-op so
     * Paging is the single source of page-1 fetches. The first page fetch
     * fires automatically when the screen subscribes to [pagedItems] via
     * `collectAsLazyPagingItems()`; this guard exists to match the
     * existing screen contract.
     *
     * Owns connectivity-observer subscription (AC-W7-024 / AC-W7-027) so
     * the offline `inline-card` banner above the section headers reflects
     * live network state. Matches the SearchViewModel pattern from W6 fix-
     * loop `26c71ef`: state observation is lazy on screen-start, not eager
     * on VM construction, so a VM created but never observed never starts
     * background work.
     */
    fun onStart() {
        if (started) return
        started = true
        networkObserver.isConnected
            .onEach { connected ->
                _state.update { it.copy(isOffline = !connected) }
            }
            .launchIn(viewModelScope)
        observeItemSyncStatuses()
    }

    /**
     * #197 — keeps [RecentsState.syncStatusByItemId] fresh from the download
     * lifecycle so each recents row renders its per-item badge. Combines the
     * pinned/COMPLETED items ([FileRepository.observeOfflineAvailableItems]) with
     * the in-flight/queued/failed downloads ([DownloadRepository.observeDownloads])
     * and resolves one [com.plcoding.foldio.core.designsystem.components.ItemSyncStatus]
     * per item via `resolveItemSyncStatus` (Activity → Freshness → Offline
     * readiness). Freshness (STALE) is forward-compat — no cloud-version-newer
     * signal exists yet (TODO(#197)).
     */
    private fun observeItemSyncStatuses() {
        combine(
            fileRepository.observeOfflineAvailableItems(),
            downloadRepository.observeDownloads(),
            conflictRepository.observeConflicts(),
            // #281: pinned files refreshing to a new version — their `downloads`
            // row stays COMPLETED, so this is the only source that sees the refresh.
            downloadRepository.observeRefreshingFileIds(),
            // #280: new-version uploads of existing files → Uploading / Failed badge.
            uploadRepository.observeUploadsByFileId(),
        ) { offlineItems, downloads, conflicts, refreshingIds, uploadActivity ->
            // #274 review — the badge-priority projection lives in ONE place
            // ([buildItemSyncStatusMap]); this VM keeps only the thin repo wiring.
            buildItemSyncStatusMap(
                offlineAvailableIds = offlineItems.map { it.id }.toSet(),
                downloadFacetById = downloads.associate { it.fileId to it.state.toDownloadFacet() },
                conflictFileIds = conflicts.map { it.fileId }.toSet(),
                refreshingFileIds = refreshingIds,
                uploadingFileIds = uploadActivity.filterValues { it == UploadActivityStatus.Uploading }.keys,
                failedUploadFileIds = uploadActivity.filterValues { it == UploadActivityStatus.Failed }.keys,
            )
        }
            .onEach { map -> _state.update { it.copy(syncStatusByItemId = map) } }
            .launchIn(viewModelScope)
    }

    fun onAction(action: RecentsAction) {
        when (action) {
            is RecentsAction.OnItemClick -> navigateToParentFolder(action.item)
            RecentsAction.Refresh -> {
                // Emit a refresh tick; the screen's LaunchedEffect calls
                // `items.refresh()` on receipt. Calling `items.refresh()`
                // anywhere else would double-fire the load.
                viewModelScope.launch { _refreshSignal.emit(Unit) }
            }
            // Issue #182 — per-row action-sheet wiring.
            is RecentsAction.OnItemLongPress ->
                _state.update { it.copy(selectedItemForActions = action.item) }
            is RecentsAction.OnItemOverflowClick ->
                _state.update { it.copy(selectedItemForActions = action.item) }
            RecentsAction.DismissItemActionsSheet ->
                _state.update { it.copy(selectedItemForActions = null) }
            is RecentsAction.OnItemCopyClick -> onItemCopyClick(action.item)
            is RecentsAction.OnItemDownloadClick -> onItemDownloadClick(action.item)
            is RecentsAction.OnItemAvailableOfflineClick -> onItemAvailableOfflineClick(action.item)
            is RecentsAction.OnItemRemoveOfflineClick -> onItemRemoveOfflineClick(action.item)
            is RecentsAction.OnItemDeleteClick -> showDeleteDialog(action.item)
            is RecentsAction.ConfirmDelete -> deleteItem(action.item)
            is RecentsAction.OnItemShowVersionsClick -> onItemShowVersionsClick(action.item)
            is RecentsAction.OnItemRenameClick -> showRenameDialog(action.item)
            is RecentsAction.ConfirmRename -> renameItem(action.newName)
            is RecentsAction.OnItemMoveClick -> showMovePicker(action.item)
            is RecentsAction.OnMovePickerResult -> onMovePickerResult(action.moved, action.folderName)
            RecentsAction.DismissActionDialog -> dismissActionDialogs()
            is RecentsAction.OnItemEditClick -> onItemEditClick(action.item)
            RecentsAction.OnConfirmLargeEditDownload -> onConfirmLargeEditDownload()
            RecentsAction.OnDismissLargeEditDialog -> onDismissLargeEditDialog()
        }
    }

    // ---- Issue #182 — per-row action handlers -----------------------------

    /**
     * Issue #194 (scope correction) — Copy on Recents stages the item into
     * the app-global [CopyClipboard]; no API call. The user navigates to
     * Files and taps **Paste here** (Files-only, owns the destination
     * folder). Pre-#194 this immediately fired `fileRepository.copyFile` with
     * `parentId = null` (same-folder server-default), which surfaced the
     * broken backend copy on Recents where the user couldn't choose a
     * destination.
     *
     * Issue #194 polish-1: also emits a stage-time Info snackbar so the user
     * gets immediate confirmation that the clipboard armed — same event
     * across Files / Home / Recents.
     */
    private fun navigateToParentFolder(item: Item) {
        viewModelScope.launch {
            eventChannel.send(
                RecentsEvent.NavigateToItem(itemId = item.id, parentId = item.parentId),
            )
        }
    }

    private fun onItemCopyClick(item: Item) {
        _state.update { it.copy(selectedItemForActions = null) }
        copyClipboard.stage(
            ClipboardItem(
                fileId = item.id,
                displayName = item.name,
                kind = item.type,
            ),
        )
        viewModelScope.launch {
            eventChannel.send(
                RecentsEvent.ShowClipboardStagedSnackbar(displayName = item.name),
            )
        }
    }

    /**
     * W5' preview pivot — kebab Download is now an SAF export via
     * [com.plcoding.foldio.externaledit.domain.ExternalEditor.download], NOT a
     * pin to the internal cache. Mirrors `launchExternalDownload` in
     * `FileVersionsViewModel:359` — LAUNCHED / CANCELLED silent, FAILED
     * surfaces the `external_download_failed` snackbar. The internal-cache pin
     * is now [onItemAvailableOfflineClick].
     */
    private fun onItemDownloadClick(item: Item) {
        _state.update { it.copy(selectedItemForActions = null) }
        if (item.type == FileType.FOLDER) return
        val versionId = item.currentVersionId ?: return
        val mimeType = item.mimeType ?: RECENTS_DEFAULT_VIEW_MIME_TYPE
        val plaintextSize = item.sizeBytes ?: 0L
        viewModelScope.launch {
            try {
                // Issue #275: SAF save-as export backgrounds the app. Suppress
                // the auto-lock re-lock for this app-initiated round-trip.
                chooserActivityCoordinator.onChooserLaunched()
                val result = externalEditor.download(
                    fileId = item.id,
                    versionId = versionId,
                    displayName = item.name,
                    mimeType = mimeType,
                    plaintextSize = plaintextSize,
                )
                if (result != com.plcoding.foldio.externaledit.domain.DownloadLaunchResult.LAUNCHED) {
                    // No hand-off happened (CANCELLED/FAILED) — the app never
                    // backgrounded, so the one-shot onForeground clear will never
                    // fire. Lower the flag now so a later real background still
                    // re-locks the vault (#279 review).
                    chooserActivityCoordinator.onChooserResultConsumed()
                }
                when (result) {
                    com.plcoding.foldio.externaledit.domain.DownloadLaunchResult.LAUNCHED -> Unit
                    com.plcoding.foldio.externaledit.domain.DownloadLaunchResult.CANCELLED -> Unit
                    com.plcoding.foldio.externaledit.domain.DownloadLaunchResult.FAILED ->
                        eventChannel.send(RecentsEvent.ShowDownloadFailedSnackbar(item.name))
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Throwable) {
                eventChannel.send(RecentsEvent.ShowDownloadFailedSnackbar(item.name))
            }
        }
    }

    /**
     * W5' preview pivot — "Available offline" pins the file to
     * `files/download_cipher_cache/` via [DownloadRepository.queueDownload].
     * The Sync feed (ADR-018) is the progress + failure surface; only the
     * up-front "Downloading for offline access" snackbar fires here.
     */
    private fun onItemAvailableOfflineClick(item: Item) {
        _state.update { it.copy(selectedItemForActions = null) }
        if (item.type == FileType.FOLDER) return
        val versionId = item.currentVersionId ?: return
        viewModelScope.launch {
            try {
                val versionNumber = resolveVersionNumber(item.id, versionId)
                downloadRepository.queueDownload(item.id, versionId, item.name, versionNumber)
                eventChannel.send(RecentsEvent.ShowAvailableOfflineStartedSnackbar(item.name))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                // Bug C — was swallowed silently; the Sync feed still surfaces the
                // failed row, but log so a stuck tap-path download is traceable.
                logger.warn(tag = "Downloads", message = "queueDownload threw for offline pin (fileId=${item.id})", throwable = e)
            }
        }
    }

    /**
     * Resolves the pinned version's display number (`v{N}`) for the Offline list,
     * coordinating with the versioning feature HERE (presentation) so the
     * downloads data layer stays decoupled. Cache-first; refreshes the list once
     * on a miss (history never opened, e.g. a directly-pinned image) and retries.
     */
    private suspend fun resolveVersionNumber(fileId: String, versionId: String): Int? {
        versionRepository.getCachedVersions(fileId)
            .firstOrNull { it.id == versionId }?.versionNumber?.let { return it }
        versionRepository.refreshVersions(fileId)
        return versionRepository.getCachedVersions(fileId)
            .firstOrNull { it.id == versionId }?.versionNumber
    }

    /**
     * #288 — "Remove from offline": evict the cached ciphertext. Best-effort +
     * idempotent; the offline badge drops on the next download-feed emission,
     * flipping the kebab row back to "Available offline".
     */
    private fun onItemRemoveOfflineClick(item: Item) {
        _state.update { it.copy(selectedItemForActions = null) }
        viewModelScope.launch {
            try {
                downloadRepository.evictDownload(item.id)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Best-effort — the feed reconciles on the next emission.
            }
        }
    }

    // ---- Inline rename / move / delete (parity with the Files section) -----
    // Mirrors HomeViewModel; Recents refreshes its Paging stream via
    // `_refreshSignal.emit(Unit)` instead of a `loadAll()`.

    private fun showRenameDialog(item: Item) {
        _state.update {
            it.copy(
                selectedItemForActions = item,
                showRenameDialog = true,
                dialogError = null,
                isDialogLoading = false,
            )
        }
    }

    private fun renameItem(newName: String) {
        val item = _state.value.selectedItemForActions ?: return
        if (newName.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(isDialogLoading = true, dialogError = null) }
            fileRepository.renameItem(
                id = item.id,
                name = newName.trim(),
                baseVersionId = item.currentVersionId,
            ).onSuccess {
                _state.update {
                    it.copy(
                        showRenameDialog = false,
                        selectedItemForActions = null,
                        isDialogLoading = false,
                        dialogError = null,
                    )
                }
                _refreshSignal.emit(Unit)
            }.onFailure { error ->
                _state.update {
                    it.copy(isDialogLoading = false, dialogError = error.toDispatchedUiText())
                }
            }
        }
    }

    private fun showMovePicker(item: Item) {
        _state.update { it.copy(selectedItemForActions = item, showMovePicker = true) }
    }

    private fun onMovePickerResult(moved: Boolean, folderName: String?) {
        _state.update { it.copy(showMovePicker = false, selectedItemForActions = null) }
        if (moved) {
            viewModelScope.launch {
                // Unified "Moved to X" snackbar (destination not on screen).
                folderName?.let { eventChannel.send(RecentsEvent.ShowMoveSuccessSnackbar(it)) }
                _refreshSignal.emit(Unit)
            }
        }
    }

    private fun showDeleteDialog(item: Item) {
        _state.update {
            it.copy(
                selectedItemForActions = item,
                showDeleteDialog = true,
                deleteTargetChildCount = null,
            )
        }
        if (item.type == FileType.FOLDER) {
            viewModelScope.launch {
                val count = fileRepository.countChildren(item.id)
                _state.update { current ->
                    if (current.selectedItemForActions?.id == item.id) {
                        current.copy(deleteTargetChildCount = count)
                    } else current
                }
            }
        }
    }

    private fun deleteItem(item: Item) {
        _state.update {
            it.copy(showDeleteDialog = false, selectedItemForActions = null, deleteTargetChildCount = null)
        }
        viewModelScope.launch {
            fileRepository.deleteItem(item.id)
                .onSuccess {
                    // No success snackbar (policy): the row disappears on its
                    // own when the list refreshes.
                    _refreshSignal.emit(Unit)
                }
                .onFailure { error ->
                    if (error == DataError.Remote.NOT_FOUND) {
                        // Already gone server-side — treat as success: refresh
                        // only (no snackbar).
                        _refreshSignal.emit(Unit)
                    } else {
                        eventChannel.send(RecentsEvent.ShowError(error.toDispatchedUiText()))
                    }
                }
        }
    }

    private fun dismissActionDialogs() {
        _state.update {
            it.copy(
                showRenameDialog = false,
                showDeleteDialog = false,
                selectedItemForActions = null,
                deleteTargetChildCount = null,
                dialogError = null,
                isDialogLoading = false,
            )
        }
    }

    private fun onItemShowVersionsClick(item: Item) {
        if (item.type == FileType.FOLDER) {
            _state.update { it.copy(selectedItemForActions = null) }
            return
        }
        _state.update { it.copy(selectedItemForActions = null) }
        viewModelScope.launch {
            eventChannel.send(
                RecentsEvent.NavigateToVersions(itemId = item.id, itemName = item.name),
            )
        }
    }

    /**
     * Inline "Edit" — full parity with FileBrowserViewModel.onEditClick (offline
     * gate → download-gate → external editor hand-off with the auto-lock chooser
     * guard). Strict-scope (download + external-edit + crypto). Mirrors
     * HomeViewModel.onItemEditClick.
     */
    private fun onItemEditClick(item: Item) {
        _state.update { it.copy(selectedItemForActions = null) }
        if (item.type == FileType.FOLDER) return
        val versionId = item.currentVersionId ?: return
        if (editGatingItemId == item.id) return
        viewModelScope.launch {
            val downloadedNow = isDownloaded(item.id)
            if (_state.value.isOffline && !downloadedNow) {
                eventChannel.send(
                    RecentsEvent.ShowError(
                        UiText.Resource(Res.string.external_edit_offline_unavailable),
                    ),
                )
                return@launch
            }
            // Not-yet-downloaded files above the threshold pull bytes into the warm cache — confirm first.
            if (item.sizeBytes != null &&
                item.sizeBytes > EditPolicy.LARGE_EDIT_THRESHOLD_BYTES &&
                !downloadedNow
            ) {
                _state.update { it.copy(pendingLargeEditItem = item) }
                return@launch
            }
            launchEdit(item, versionId)
        }
    }

    /**
     * Confirm "Download to edit" — START the download (persistent pin), do NOT
     * open the editor. The large file is fetched explicitly via the same path as
     * "Available offline" (progress + failure surface in the Sync feed); once
     * local the user can edit it directly.
     */
    private fun onConfirmLargeEditDownload() {
        val item = _state.value.pendingLargeEditItem ?: return
        val versionId = item.currentVersionId ?: run {
            _state.update { it.copy(pendingLargeEditItem = null) }
            return
        }
        _state.update { it.copy(pendingLargeEditItem = null) }
        viewModelScope.launch {
            try {
                val versionNumber = resolveVersionNumber(item.id, versionId)
                downloadRepository.queueDownload(item.id, versionId, item.name, versionNumber)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                // Bug C — was swallowed silently; the Sync feed still surfaces the
                // failed row, but log so a stuck tap-path download is traceable.
                logger.warn(tag = "Downloads", message = "queueDownload threw for offline pin (fileId=${item.id})", throwable = e)
            }
        }
    }

    /** Cancel the large-file edit dialog without launching. */
    private fun onDismissLargeEditDialog() {
        _state.update { it.copy(pendingLargeEditItem = null) }
    }

    /** Shared launch path for the direct and large-file-confirm edit flows. */
    private suspend fun launchEdit(item: Item, versionId: String) {
        if (editGatingItemId == item.id) return
        editGatingItemId = item.id
        try {
            // Unit 5 / Defect 2: removed the persistent download-gate — edit-open
            // no longer pins a non-cached file (no spurious Offline entry); bytes
            // resolve via the warm cache (ADR-026 §2). Explicit "Available offline"
            // stays the only persistent-pin path.
            chooserActivityCoordinator.onChooserLaunched()
            val result = externalEditor.edit(
                fileId = item.id,
                versionId = versionId,
                displayName = item.name,
                mimeType = item.mimeType ?: RECENTS_DEFAULT_VIEW_MIME_TYPE,
                plaintextSize = item.sizeBytes ?: 0L,
            )
            if (result != EditLaunchResult.LAUNCHED) {
                chooserActivityCoordinator.onChooserResultConsumed()
            }
            when (result) {
                EditLaunchResult.LAUNCHED -> Unit
                EditLaunchResult.NO_APP -> eventChannel.send(
                    RecentsEvent.ShowError(UiText.Resource(Res.string.external_edit_no_app)),
                )
                EditLaunchResult.FAILED -> eventChannel.send(
                    RecentsEvent.ShowError(
                        UiText.Resource(Res.string.external_edit_failed, arrayOf(item.name)),
                    ),
                )
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Throwable) {
            eventChannel.send(
                RecentsEvent.ShowError(
                    UiText.Resource(Res.string.external_edit_failed, arrayOf(item.name)),
                ),
            )
        } finally {
            if (editGatingItemId == item.id) editGatingItemId = null
        }
    }

    private suspend fun isDownloaded(fileId: String): Boolean =
        downloadRepository.observeDownloads().first()
            .any { it.fileId == fileId && it.state == DownloadState.COMPLETED }

    private companion object {
        /**
         * Fallback MIME type when an [Item.mimeType] is null — mirrors the
         * FileBrowser external-edit fallback. `application/octet-stream` lets
         * the Android picker fall back to a chooser of any installed app
         * rather than NO_APP-ing immediately.
         */
        const val RECENTS_DEFAULT_VIEW_MIME_TYPE = "application/octet-stream"
    }
}
