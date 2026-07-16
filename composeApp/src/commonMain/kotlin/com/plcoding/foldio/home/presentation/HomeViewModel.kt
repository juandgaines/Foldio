package com.plcoding.foldio.home.presentation

import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.core.logging.NoOpFoldioLogger

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.auth.domain.SessionManager
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.domain.util.onFailure
import com.plcoding.foldio.core.domain.util.onSuccess
import com.plcoding.foldio.core.presentation.util.buildItemSyncStatusMap
import com.plcoding.foldio.core.presentation.util.toDownloadFacet
import com.plcoding.foldio.core.presentation.util.toUiText
import com.plcoding.foldio.downloads.domain.DownloadRepository
import com.plcoding.foldio.filemanagement.domain.EditPolicy
import com.plcoding.foldio.versioning.domain.VersionRepository
import com.plcoding.foldio.upload.domain.UploadActivityStatus
import com.plcoding.foldio.upload.domain.UploadRepository
import com.plcoding.foldio.downloads.domain.DownloadState
import com.plcoding.foldio.externaledit.domain.DownloadLaunchResult
import com.plcoding.foldio.externaledit.domain.EditLaunchResult
import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.clipboard.CopyClipboard
import com.plcoding.foldio.filemanagement.presentation.browser.ClipboardItem
import com.plcoding.foldio.filemanagement.presentation.util.toDispatchedUiText
import com.plcoding.foldio.core.domain.storage.StorageUsage
import com.plcoding.foldio.home.domain.HomeRepository
import com.plcoding.foldio.sync.domain.SyncEvent
import com.plcoding.foldio.sync.domain.SyncRepository
import com.plcoding.foldio.sync.domain.SyncStatus
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.external_edit_failed
import foldio.composeapp.generated.resources.external_edit_no_app
import foldio.composeapp.generated.resources.external_edit_offline_unavailable

class HomeViewModel(
    private val homeRepository: HomeRepository,
    private val networkObserver: NetworkObserver,
    private val syncRepository: SyncRepository,
    private val sessionManager: SessionManager,
    // Issue #182: per-row context-menu actions on Recents rows. The VM owns
    // Copy / Download / Delete / Versions directly (mirrors FileBrowserViewModel);
    // Rename / Move / Edit are deferred to FileBrowser by emitting OpenInFiles*
    // events, so we don't need the dialog stack or the download-gating
    // pipeline here.
    private val fileRepository: FileRepository,
    private val downloadRepository: DownloadRepository,
    // Unit 4 — VM-coordinated version-number lookup for the Offline `v{N}` label
    // (keeps the downloads data layer decoupled from the versioning feature).
    private val versionRepository: VersionRepository,
    /**
     * Issue #194 (scope correction) — Copy on the Home action-sheet stages
     * the item into the app-global clipboard. The Paste here button is
     * Files-only (Files is the only surface with a meaningful `currentFolder`
     * for the destination), so Home doesn't render any paste UI; the user
     * navigates to Files to consume the clipboard.
     */
    private val copyClipboard: CopyClipboard,
    /** Kebab SAF Download hands the file to the OS picker via [ExternalEditor.download]. */
    private val externalEditor: com.plcoding.foldio.externaledit.domain.ExternalEditor,
    /**
 * #277-B item 4: live conflict feed. Mapped to [ItemSyncFacet.CONFLICT] for
     * the affected fileId so the Home row surfaces the amber conflict badge.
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

    private val _state = MutableStateFlow(HomeState())

    /**
     * Debounce trigger for SSE-driven auto-refresh (Home PR4). Each relevant
     * [SyncEvent] feeds a `Unit` into this flow; a separate `.debounce(...)`
     * collector coalesces a burst into a SINGLE silent refresh once the stream
     * goes quiet. `extraBufferCapacity = 1` so the non-suspending `tryEmit`
     * never drops a tick when the debounce collector is mid-window (we only
     * ever need to know "at least one event arrived since the last tick").
     */
    private val syncRefreshTrigger = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /**
     * Idempotency guard for the `.onStart {}` block below. Without it, every
     * `.stateIn(WhileSubscribed)` re-subscription (e.g. user navigates away
     * from Home and back inside the 5s grace window, or just past it on a
     * normal re-entry) re-runs `onStart {}` and re-launches every observer
     * with `.launchIn(viewModelScope)` — they're tied to VM lifetime, not the
     * StateFlow subscription, so they pile up. After N navigations there are
     * N collectors on each observed flow, and a single upstream emission
     * triggers N state updates / N one-shot loads. Matches the existing
     * `FileBrowserViewModel.observersStarted` pattern (see its KDoc).
     * (Phase 6c device triage, issue #3 — the user reported duplicate
     * snackbars from event paths that share this VM antipattern.)
     */
    private var observersStarted = false

    /** Guards [onItemEditClick] against a double-tap launching two gating coroutines. */
    private var editGatingItemId: String? = null

    /**
     * State exposed to the UI. PR #63 fix-loop-2 — supersedes the imperative
     * `fun onStart()` pattern: subscription itself bootstraps the network
     * observer, sync observer, session-info hydration, and the initial
     * parallel load. The `WhileSubscribed(5s)` grace window keeps the
     * collectors alive across short configuration changes without leaking
     * after the user actually leaves Home. Pattern per `kmp-screen` skill +
     * `FileBrowserViewModel` precedent.
     */
    val state: StateFlow<HomeState> = _state
        .onStart {
            if (observersStarted) return@onStart
            observersStarted = true
            observeNetworkStatus()
            observeSyncStatus()
            observeSyncEventsForRefresh()
            observeOfflineFiles()
            observeItemSyncStatuses()
            observeRefreshingPinnedFiles()
            observeUploadActivity()
            hydrateUserInitial()
            loadAll()
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS),
            initialValue = HomeState(),
        )

    private val eventChannel = Channel<HomeEvent>(capacity = Channel.BUFFERED)
    val events = eventChannel.receiveAsFlow()

    fun onAction(action: HomeAction) {
        when (action) {
            HomeAction.Refresh -> loadAll()
            HomeAction.OnPullToRefresh -> refreshAll()
            HomeAction.OnRetryAll -> loadAll()
            HomeAction.RetrySyncConnection -> retrySync()
            HomeAction.DismissError -> _state.update {
                // Only persist the dismissal when the banner is currently driven by
                // a degraded SSE connection; an inlineError-driven banner is cleared
                // by nulling inlineError, and a stale `true` would wrongly suppress a
                // later ERROR-driven banner.
                it.copy(
                    inlineError = null,
                    syncErrorDismissed = it.syncStatus == SyncStatus.ERROR,
                )
            }
            HomeAction.DismissStorageWarning -> _state.update { it.copy(inlineWarning = null) }
            HomeAction.OnSeeAllRecentsClick -> dispatch(HomeEvent.NavigateToRecents)
            HomeAction.OnSeeAllOfflineClick -> dispatch(HomeEvent.NavigateToOfflineFiles)
            HomeAction.OnOperationsPillClick -> dispatch(HomeEvent.NavigateToOperationsQueue)
            HomeAction.OnStorageWarningClick -> dispatch(HomeEvent.NavigateToStorageSettings)
            HomeAction.OnAccountClick -> dispatch(HomeEvent.NavigateToAccount)
            HomeAction.OnGoToOfflineFiles -> dispatch(HomeEvent.NavigateToOfflineFiles)
            HomeAction.OnCreateFileClick -> dispatch(HomeEvent.NavigateToFiles)
            is HomeAction.OnFileClick -> navigateToParentFolder(action.item)
            // Issue #182 — item-actions sheet wiring.
            is HomeAction.OnItemLongPress ->
                _state.update { it.copy(selectedItemForActions = action.item) }
            is HomeAction.OnItemOverflowClick ->
                _state.update { it.copy(selectedItemForActions = action.item) }
            HomeAction.DismissItemActionsSheet ->
                _state.update { it.copy(selectedItemForActions = null) }
            is HomeAction.OnItemCopyClick -> onItemCopyClick(action.item)
            is HomeAction.OnItemDownloadClick -> onItemDownloadClick(action.item)
            is HomeAction.OnItemAvailableOfflineClick -> onItemAvailableOfflineClick(action.item)
            is HomeAction.OnItemRemoveOfflineClick -> onItemRemoveOfflineClick(action.item)
            is HomeAction.OnItemDeleteClick -> showDeleteDialog(action.item)
            is HomeAction.ConfirmDelete -> deleteItem(action.item)
            is HomeAction.OnItemShowVersionsClick -> onItemShowVersionsClick(action.item)
            is HomeAction.OnItemRenameClick -> showRenameDialog(action.item)
            is HomeAction.ConfirmRename -> renameItem(action.newName)
            is HomeAction.OnItemMoveClick -> showMovePicker(action.item)
            is HomeAction.OnMovePickerResult -> onMovePickerResult(action.moved, action.folderName)
            HomeAction.DismissActionDialog -> dismissActionDialogs()
            is HomeAction.OnItemEditClick -> onItemEditClick(action.item)
            HomeAction.OnConfirmLargeEditDownload -> onConfirmLargeEditDownload()
            HomeAction.OnDismissLargeEditDialog -> onDismissLargeEditDialog()
        }
    }

    // ---- Issue #182 — per-row action handlers -----------------------------
    //
    // Each handler clears `selectedItemForActions` synchronously inside the
    // `update {}` block so the sheet animates away immediately, then launches
    // the suspend work. Mirrors the `dismissDialogs() + launch` shape in
    // FileBrowserViewModel.

    /**
     * Issue #194 (scope correction) — Copy on Home stages the item into the
     * app-global [CopyClipboard]; no API call. The user then navigates to
     * Files and taps **Paste here** (Files-only — that surface owns the
     * destination folder). Pre-#194 this immediately fired
     * `fileRepository.copyFile` with `parentId = null` (same-folder
     * server-default), which both made the destination unpredictable and
     * surfaced the broken backend copy endpoint via Home where the user
     * couldn't recover.
     *
     * Issue #194 polish-1: also emits a stage-time Info snackbar so the user
     * gets immediate confirmation that the clipboard armed — same event
     * across Files / Home / Recents.
     */
    private fun onItemCopyClick(item: Item) {
        _state.update { it.copy(selectedItemForActions = null) }
        copyClipboard.stage(
            ClipboardItem(
                fileId = item.id,
                displayName = item.name,
                kind = item.type,
            ),
        )
        dispatch(HomeEvent.ShowClipboardStagedSnackbar(displayName = item.name))
    }

    /**
     * W5' preview pivot — kebab Download is now an SAF export via
     * [com.plcoding.foldio.externaledit.domain.ExternalEditor.download], NOT a
     * pin to the internal cache. The plaintext lands at the user-picked OS
     * location. Mirrors the `launchExternalDownload` path in
     * `FileVersionsViewModel:359` — LAUNCHED / CANCELLED are silent (picker
     * cancellation is a non-failure), FAILED surfaces a snackbar parameterised
     * with the filename. `CancellationException` propagates so VM teardown
     * cancels cleanly.
     *
     * The internal-cache pin (the OLD body of this method) is now triggered
     * by [HomeAction.OnItemAvailableOfflineClick] → [onItemAvailableOfflineClick].
     */
    private fun onItemDownloadClick(item: Item) {
        _state.update { it.copy(selectedItemForActions = null) }
        if (item.type == FileType.FOLDER) return
        val versionId = item.currentVersionId ?: return
        val mimeType = item.mimeType ?: HOME_DEFAULT_VIEW_MIME_TYPE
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
                if (result != DownloadLaunchResult.LAUNCHED) {
                    // No hand-off happened (CANCELLED/FAILED) — the app never
                    // backgrounded, so the one-shot onForeground clear will never
                    // fire. Lower the flag now so a later real background still
                    // re-locks the vault (#279 review).
                    chooserActivityCoordinator.onChooserResultConsumed()
                }
                when (result) {
                    DownloadLaunchResult.LAUNCHED -> Unit
                    DownloadLaunchResult.CANCELLED -> Unit
                    DownloadLaunchResult.FAILED ->
                        dispatch(HomeEvent.ShowDownloadFailedSnackbar(item.name))
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Throwable) {
                dispatch(HomeEvent.ShowDownloadFailedSnackbar(item.name))
            }
        }
    }

    /**
     * W5' preview pivot — "Available offline" pins the file's ciphertext to
     * `files/download_cipher_cache/` via [DownloadRepository.queueDownload].
     * Same shape as `FileBrowserViewModel.onDownloadClick` (pre-pivot): the
     * Sync feed (ADR-018) is the progress + failure surface so a
     * `Result.Failure` does NOT raise a snackbar here — we only emit the
     * up-front "Downloading for offline access" snackbar on the happy path.
     */
    private fun onItemAvailableOfflineClick(item: Item) {
        _state.update { it.copy(selectedItemForActions = null) }
        if (item.type == FileType.FOLDER) return
        val versionId = item.currentVersionId ?: return
        viewModelScope.launch {
            try {
                val versionNumber = resolveVersionNumber(item.id, versionId)
                downloadRepository.queueDownload(item.id, versionId, item.name, versionNumber)
                dispatch(HomeEvent.ShowAvailableOfflineStartedSnackbar(item.name))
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
     * Inline "Edit" — full parity with FileBrowserViewModel.onEditClick: offline
     * gate (only downloaded files are editable offline), download-gate (queue +
     * await a terminal download for not-yet-cached files), then hand off to the
     * external editor with the auto-lock chooser guard. Strict-scope (download +
     * external-edit + crypto). Dismisses the sheet up front; the downloads feed
     * (ADR-018) surfaces fetch progress, snackbars carry the launch outcome.
     */
    private fun onItemEditClick(item: Item) {
        _state.update { it.copy(selectedItemForActions = null) }
        if (item.type == FileType.FOLDER) return
        val versionId = item.currentVersionId ?: return
        // Guard against a double-tap firing two concurrent gating coroutines.
        if (editGatingItemId == item.id) return
        viewModelScope.launch {
            val downloadedNow = isDownloaded(item.id)
            // Offline edit is allowed only on an already-downloaded file.
            if (_state.value.isOffline && !downloadedNow) {
                dispatch(
                    HomeEvent.ShowError(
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
            // Unit 5 / Defect 2: removed the persistent download-gate. Edit-open
            // no longer pins a non-cached file (no COMPLETED `downloads` row →
            // no spurious Offline entry); the SAF provider resolves bytes via
            // the warm cache (ADR-026 §2). Explicit "Available offline" stays
            // the only persistent-pin path.
            // Edit (ACTION_EDIT) backgrounds the app — raise the chooser flag
            // so AutoLockController skips the re-lock on return.
            chooserActivityCoordinator.onChooserLaunched()
            val result = externalEditor.edit(
                fileId = item.id,
                versionId = versionId,
                displayName = item.name,
                mimeType = item.mimeType ?: HOME_DEFAULT_VIEW_MIME_TYPE,
                plaintextSize = item.sizeBytes ?: 0L,
            )
            if (result != EditLaunchResult.LAUNCHED) {
                chooserActivityCoordinator.onChooserResultConsumed()
            }
            when (result) {
                EditLaunchResult.LAUNCHED -> Unit
                EditLaunchResult.NO_APP -> dispatch(
                    HomeEvent.ShowError(UiText.Resource(Res.string.external_edit_no_app)),
                )
                EditLaunchResult.FAILED -> dispatch(
                    HomeEvent.ShowError(
                        UiText.Resource(Res.string.external_edit_failed, arrayOf(item.name)),
                    ),
                )
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Throwable) {
            dispatch(
                HomeEvent.ShowError(
                    UiText.Resource(Res.string.external_edit_failed, arrayOf(item.name)),
                ),
            )
        } finally {
            if (editGatingItemId == item.id) editGatingItemId = null
        }
    }

    /** True when [fileId] currently has a COMPLETED download row (offline-ready). */
    private suspend fun isDownloaded(fileId: String): Boolean =
        downloadRepository.observeDownloads().first()
            .any { it.fileId == fileId && it.state == DownloadState.COMPLETED }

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
    //
    // Each "show*" handler swaps the actions sheet for its dialog/picker while
    // keeping `selectedItemForActions` as the target. The sheet is gated off
    // whenever any of the dialog flags is set (see HomeScreen). Mirrors
    // FileBrowserViewModel's renameItem / showDeleteDialog / deleteItem.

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
                loadAll()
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

    /** Move picker host result — the picker VM performs the move; we refresh on
     *  success and surface the unified "Moved to X" snackbar (destination not on
     *  screen). */
    private fun onMovePickerResult(moved: Boolean, folderName: String?) {
        _state.update { it.copy(showMovePicker = false, selectedItemForActions = null) }
        if (moved) {
            folderName?.let { dispatch(HomeEvent.ShowMoveSuccessSnackbar(it)) }
            loadAll()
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

    /**
     * Confirmed delete. NOT_FOUND is treated as success per
     * `FileBrowserViewModel` (AC-002-044 — item already gone server-side).
     */
    private fun deleteItem(item: Item) {
        _state.update {
            it.copy(showDeleteDialog = false, selectedItemForActions = null, deleteTargetChildCount = null)
        }
        viewModelScope.launch {
            fileRepository.deleteItem(item.id)
                .onSuccess {
                    // No success snackbar (policy): the row disappears on its
                    // own when the list reloads.
                    loadAll()
                }
                .onFailure { error ->
                    if (error == DataError.Remote.NOT_FOUND) {
                        // Already gone server-side — treat as success: just
                        // reload (no snackbar).
                        loadAll()
                    } else {
                        dispatch(HomeEvent.ShowError(error.toDispatchedUiText()))
                    }
                }
        }
    }

    /** Cancels the rename / delete dialog (move picker dismiss goes through onMovePickerResult). */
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
            // The sheet hides the row for folders, but defend against an
            // unexpected dispatch (same guard FileBrowser uses).
            _state.update { it.copy(selectedItemForActions = null) }
            return
        }
        _state.update { it.copy(selectedItemForActions = null) }
        dispatch(HomeEvent.NavigateToVersions(itemId = item.id, itemName = item.name))
    }

    private fun dispatch(event: HomeEvent) {
        viewModelScope.launch { eventChannel.send(event) }
    }

    private fun navigateToParentFolder(item: Item) {
        dispatch(HomeEvent.NavigateToFile(itemId = item.id, parentId = item.parentId))
    }

    private fun observeNetworkStatus() {
        networkObserver.isConnected
            .onEach { connected ->
                _state.update { it.copy(isOffline = !connected) }
            }
            .launchIn(viewModelScope)
    }

    private fun observeSyncStatus() {
        syncRepository.status
            .onEach { status ->
                _state.update {
                    // Keep the dismissal through a single outage cycle: a continuous
                    // outage flaps ERROR <-> CONNECTING (reconnect backoff), so treating
                    // CONNECTING as recovery would re-show a banner the user dismissed.
                    // Re-arm only on a genuine non-outage state (SYNCED / PAUSED / OFFLINE).
                    val dismissed = when (status) {
                        SyncStatus.ERROR, SyncStatus.CONNECTING -> it.syncErrorDismissed
                        else -> false
                    }
                    it.copy(syncStatus = status, syncErrorDismissed = dismissed)
                }
            }
            .launchIn(viewModelScope)
    }

    /**
     * Home PR4 — auto-refresh on multi-device sync events, debounced.
     *
     * Previously Home only loaded on subscribe + pull-to-refresh, so Recents /
     * storage went stale until the user manually refreshed when another device
     * created / edited / deleted an item. This wires the SSE stream into a
     * quiet background refresh.
     *
     * Two stages, decoupled through [syncRefreshTrigger]:
     *  1. Collect [syncRepository.events] and feed a `Unit` into the trigger for
     *     each event that changes Home's surface. Home shows recents ACROSS ALL
     *     folders + global storage usage, so — unlike [FileBrowserViewModel]
     *     which scopes to `currentFolder` — we do NOT filter by `parentId`: any
     *     create / update / delete (and the batch [SyncEvent.OperationCompleted])
     *     is relevant.
     *  2. A separate `.debounce(SYNC_REFRESH_DEBOUNCE)` collector coalesces a
     *     burst of events into exactly ONE refresh once the stream goes quiet,
     *     then triggers a SILENT reload — `reloadData(showRefreshing = false)`.
     *     A passive multi-device update must not pop the pull-to-refresh spinner
     *     (that affordance is reserved for the user's own explicit gesture).
     */
    @OptIn(FlowPreview::class)
    private fun observeSyncEventsForRefresh() {
        syncRepository.events
            .onEach { event ->
                when (event) {
                    is SyncEvent.ItemCreated,
                    is SyncEvent.ItemUpdated,
                    is SyncEvent.ItemDeleted,
                    is SyncEvent.OperationCompleted,
                        // The server truncated its event log past our
                        // Last-Event-ID, so cached recents/storage may be stale —
                        // a refresh is the cheapest way to reconcile.
                    is SyncEvent.FullSyncRequired,
                    -> {
                        syncRefreshTrigger.tryEmit(Unit)
                    }

                    else -> Unit
                }
            }
            .launchIn(viewModelScope)

        syncRefreshTrigger
            .debounce(SYNC_REFRESH_DEBOUNCE)
            .onEach { reloadData(showRefreshing = false) }
            .launchIn(viewModelScope)
    }

    /**
     * Keeps [HomeState.offlineFiles] in sync with the files the user has made
     * available offline — items with a COMPLETED download — so the Home section
     * can render them (under an "Available offline" header) when offline.
     *
     * Backed by a single reactive local JOIN (items ⨝ downloads, see
     * [FileRepository.observeOfflineAvailableItems]): every row is a real,
     * fully-populated [Item], so the offline rows reuse the identical tap /
     * overflow / actions-sheet path as the online rows with no synthesizing.
     * Runs regardless of connectivity so the list is ready the moment we go
     * offline; the query caps + orders (newest pinned first).
     */
    private fun observeOfflineFiles() {
        fileRepository.observeOfflineAvailableItems(HomeRepository.DEFAULT_RECENT_LIMIT)
            .onEach { items -> _state.update { it.copy(offlineFiles = items) } }
            .launchIn(viewModelScope)
    }

    /**
     * #197 — keeps [HomeState.syncStatusByItemId] fresh from the download
     * lifecycle so each row renders the correct per-item badge. Combines two
     * durable flows:
     *  - [FileRepository.observeOfflineAvailableItems] — pinned + COMPLETED items
     *    (offline readiness → AVAILABLE).
     *  - [DownloadRepository.observeDownloads] — in-flight / queued / failed
     *    downloads (activity → DOWNLOADING / DOWNLOAD_QUEUED / DOWNLOAD_FAILED),
     *    which take priority over offline readiness per the Activity → Freshness
     *    → Offline-readiness model.
     *
     * The badge is resolved by [resolveItemSyncStatus]. Freshness (STALE) is
     * forward-compat — the sync engine exposes no cloud-version-newer signal
     * yet, so `isStale` is always `false` here (TODO(#197)).
     */
    private fun observeItemSyncStatuses() {
        combine(
            fileRepository.observeOfflineAvailableItems(HomeRepository.DEFAULT_RECENT_LIMIT),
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

    /**
     * Drives the storage-card "Syncing" badge from REAL pinned-content sync
     * activity rather than SSE connection health. A pinned (offline-available)
     * file whose server version advances is re-downloaded in the background;
     * while that refresh is queued/in-flight its id sits in
     * [DownloadRepository.observeRefreshingFileIds]. Any non-empty set means
     * "a pinned file is being updated right now" → the card shows SYNCING (see
     * `syncCardState` in HomeScreen). When empty the card rests on SYNCED (when
     * online), regardless of the SSE stream's connect/reconnect state.
     */
    private fun observeRefreshingPinnedFiles() {
        downloadRepository.observeRefreshingFileIds()
            .onEach { ids -> _state.update { it.copy(isPinnedSyncing = ids.isNotEmpty()) } }
            .launchIn(viewModelScope)
    }

    /**
     * Drives the storage-card "Syncing" badge while a file UPLOAD is in flight
     * (new file or new version, from anywhere in the app). The durable
     * `pending_uploads` feed is projected to `fileId → status`; any
     * [UploadActivityStatus.Uploading] row means a transfer is running now.
     * Failed rows do NOT count — a failed upload is surfaced via its own row
     * badge / snackbar, not the ambient "syncing" state.
     */
    private fun observeUploadActivity() {
        uploadRepository.observeUploadsByFileId()
            .map { activity -> activity.values.any { it == UploadActivityStatus.Uploading } }
            .distinctUntilChanged()
            .onEach { uploading -> _state.update { it.copy(isUploading = uploading) } }
            .launchIn(viewModelScope)
    }

    /**
     * Reads the authenticated user's email from [SessionManager] and uses the
     * first character (uppercased) as the avatar initial. The session source
     * is suspend-based (decrypts persisted ciphertext on first read), so this
     * runs on a coroutine, not in the pure `_state.update {}` lambda.
     *
     * Fallback chain when no email is available:
     * 1. First letter of email
     * 2. `null` → UI renders "?" placeholder
     */
    private fun hydrateUserInitial() {
        viewModelScope.launch {
            val email = sessionManager.getEmail()
            val initial = email?.firstOrNull()?.uppercaseChar()?.toString()
            _state.update { it.copy(userInitial = initial) }
        }
    }

    private fun retrySync() {
        _state.update { it.copy(inlineError = null, syncErrorDismissed = false) }
        syncRepository.retry()
    }

    /**
     * Per AC-W45-home-016: parallel loads. Pure `update {}` lambdas only
     * apply already-computed results — suspend work runs in `async`.
     *
     * PR #63 fix-loop-2 — failure-semantics rewrite:
     * - Both fail AND no prior cached data on either field → render the
     *   full-error state (`isFullErrorNoCache = true`). UI replaces the
     *   entire body with `FoldioErrorState`.
     * - One fails, the other succeeds → inline banner above the body, both
     *   render. Previously the second failure was silently swallowed when
     *   the first won the `inlineError` slot; now both errors are surfaced
     *   if they happen in tandem (whichever fires last wins — UI shows
     *   one banner at a time, but the user gets feedback on the latest
     *   problem instead of being told nothing happened).
     * - Either succeeds → previously-cached data on the other field is
     *   retained (reliability rule).
     */
    private fun loadAll() {
        viewModelScope.launch {
            _state.update {
                it.copy(
                    isLoading = true,
                    inlineError = null,
                    isFullErrorNoCache = false,
                )
            }

            val storageDeferred = async { homeRepository.getStorageSummary() }
            val recentsDeferred = async {
                homeRepository.getRecentFiles(HomeRepository.DEFAULT_RECENT_LIMIT)
            }
            val storageResult = storageDeferred.await()
            val recentsResult = recentsDeferred.await()

            applyResults(storageResult, recentsResult)
        }
    }

    // `isRefreshing` is cleared in `finally` so cancellation always resets the indicator.
    private fun refreshAll() = reloadData(showRefreshing = true)

    /**
     * Shared re-fetch path for both the user pull-to-refresh gesture and the
     * SSE-driven background refresh (Home PR4).
     *
     * @param showRefreshing when `true` (pull-to-refresh) the visible
     * pull-to-refresh spinner is toggled via `isRefreshing`; when `false`
     * (SSE auto-refresh) the reload is SILENT — data updates underneath the
     * user without a surprise spinner on a passive multi-device update. The
     * parallel-fetch + `applyResults` body is identical so behavior is
     * preserved for the existing gesture; only the spinner toggle is gated.
     */
    private fun reloadData(showRefreshing: Boolean) {
        viewModelScope.launch {
            if (showRefreshing) {
                _state.update { it.copy(isRefreshing = true, inlineError = null) }
            } else {
                _state.update { it.copy(inlineError = null) }
            }
            try {
                coroutineScope {
                    val storageDeferred = async { homeRepository.getStorageSummary() }
                    val recentsDeferred = async {
                        homeRepository.getRecentFiles(HomeRepository.DEFAULT_RECENT_LIMIT)
                    }
                    applyResults(storageDeferred.await(), recentsDeferred.await())
                }
            } finally {
                if (showRefreshing) {
                    _state.update { it.copy(isRefreshing = false) }
                }
            }
        }
    }

    /**
     * Pure projection of the two Result outcomes into a new state. Extracted
     * so the `update {}` lambda stays free of branching logic.
     */
    private fun applyResults(
        storageResult: Result<StorageUsage, DataError>,
        recentsResult: Result<List<Item>, DataError>,
    ) {
        _state.update { current ->
            val storageSuccess = storageResult as? Result.Success
            val recentsSuccess = recentsResult as? Result.Success
            val storageFailure = storageResult as? Result.Failure
            val recentsFailure = recentsResult as? Result.Failure

            val nextStorage = storageSuccess?.data ?: current.storageSummary
            val nextRecents = recentsSuccess?.data ?: current.recentFiles

            val bothFailed = storageFailure != null && recentsFailure != null
            val noCache = current.storageSummary == null && current.recentFiles.isEmpty()
            val fullError = bothFailed && noCache

            // Per the rewrite — surface the LATEST failure (recents wins
            // when both fired) instead of silently swallowing it. UI shows
            // one banner at a time.
            val nextInlineError = when {
                fullError -> null // full-error state owns the messaging
                recentsFailure != null -> recentsFailure.error.toUiText()
                storageFailure != null -> storageFailure.error.toUiText()
                else -> null
            }

            current.copy(
                isLoading = false,
                storageSummary = nextStorage,
                recentFiles = nextRecents,
                inlineError = nextInlineError,
                isFullErrorNoCache = fullError,
            )
        }
    }

    private companion object {
        // Mirrors FileBrowserViewModel's grace window.
        const val SUBSCRIPTION_TIMEOUT_MS = 5_000L

        /**
         * Home PR4 — quiet window after the LAST relevant [SyncEvent] before a
         * single coalesced auto-refresh fires. Long enough to absorb a burst
         * from a multi-item server operation (e.g. another device moving 20
         * files emits many ItemUpdated events back-to-back) into one reload,
         * short enough that the user sees fresh Recents / storage promptly.
         */
        val SYNC_REFRESH_DEBOUNCE = 800.milliseconds

        /**
         * Fallback MIME type when an [Item.mimeType] is null — mirrors the
         * FileBrowser external-edit fallback. `application/octet-stream` lets
         * the Android picker fall back to a chooser of any installed app
         * rather than NO_APP-ing immediately.
         */
        const val HOME_DEFAULT_VIEW_MIME_TYPE = "application/octet-stream"
    }
}
