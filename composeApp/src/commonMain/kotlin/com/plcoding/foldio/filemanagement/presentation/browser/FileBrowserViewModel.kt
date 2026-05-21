package com.plcoding.foldio.filemanagement.presentation.browser

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.domain.util.onFailure
import com.plcoding.foldio.core.domain.util.onSuccess
import com.plcoding.foldio.core.presentation.filepicker.PickResult
import com.plcoding.foldio.core.presentation.filepicker.PickedFile
import com.plcoding.foldio.filemanagement.domain.FileKind
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.SortBy
import com.plcoding.foldio.filemanagement.domain.SortOrder
import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.filemanagement.presentation.util.toDispatchedUiText
import com.plcoding.foldio.sync.domain.SyncEvent
import com.plcoding.foldio.sync.domain.SyncRepository
import com.plcoding.foldio.sync.domain.SyncStatus
import com.plcoding.foldio.upload.data.UploadProgressObserver
import com.plcoding.foldio.upload.data.UploadTerminalEvent
import com.plcoding.foldio.upload.domain.SourceFileFactory
import com.plcoding.foldio.upload.domain.UploadError
import com.plcoding.foldio.upload.domain.UploadProgress
import com.plcoding.foldio.upload.domain.UploadRepository
import com.plcoding.foldio.upload.presentation.toUploadUiText
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.files_batch_failed
import foldio.composeapp.generated.resources.snackbar_upload_failed_unknown
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class FileBrowserViewModel(
    private val fileRepository: FileRepository,
    private val networkObserver: NetworkObserver,
    private val syncRepository: SyncRepository,
    private val uploadRepository: UploadRepository,
    private val sourceFileFactory: SourceFileFactory,
    private val uploadProgressObserver: UploadProgressObserver,
) : ViewModel() {

    private val _state = MutableStateFlow(FileBrowserState())

    /**
     * State exposed to the screen. Observation work (network gate, sync status,
     * storage usage) is wired in `.onStart {}` so it kicks in the first time the
     * screen subscribes — and tears down when the last subscriber leaves the
     * configured grace window — instead of via an imperative `onStart()` call
     * from the route composable. Pattern per `kmp-screen` skill.
     */
    val state: StateFlow<FileBrowserState> = _state
        .onStart {
            observeNetworkStatus()
            observeSyncStatus()
            observeBatchSyncEvents()
            loadStorageUsage()
            // UPG-011 (rail/content same-source): the rail's folder list is
            // a reactive collection of Room's FOLDER children keyed on the
            // same parentIdFlow that drives content paging. Both views
            // update at the same Room-tick. The flow is auto-cancelled by
            // `flatMapLatest` when parentIdFlow changes (no need to
            // explicitly clear stale entries). Network freshness is
            // delegated to the content pane's paging RemoteMediator — the
            // rail is a Room observer, not a network client.
            observeRailFolders()
            // R5.2c — terminal-state observer for Worker-driven uploads.
            // The chunk PUT loop runs out-of-process; the VM's `startUpload`
            // returns the moment the Worker is enqueued. This observer
            // surfaces the matching terminal snackbars (UploadCompleted /
            // UploadFailed) once the Worker finishes — AC-R5-2c-037.
            observeUploadTerminalEvents()
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS),
            initialValue = FileBrowserState(),
        )

    private val eventChannel = Channel<FileBrowserEvent>()
    val events = eventChannel.receiveAsFlow()

    /**
     * R5.2a: upload-flow one-time events (open picker, upload started /
     * completed / failed). Kept in a separate channel from [events] so the
     * upload pipeline can emit a `UploadCompleted` while a CRUD `ShowError`
     * is still queued without one starving the other. Consumed in the
     * Screen via the canonical `ObserveAsEvents` pattern.
     */
    private val uploadEventChannel = Channel<FileBrowserUploadEvent>()
    val uploadEvents = uploadEventChannel.receiveAsFlow()

    private val parentIdFlow = MutableStateFlow<String?>(null)
    private val sortByFlow = MutableStateFlow(SortBy.NAME)
    private val sortOrderFlow = MutableStateFlow(SortOrder.ASC)
    private val kindFilterFlow = MutableStateFlow<FileKind?>(null)

    /**
     * UPG-016 Pattern A — set by the adaptive container via the
     * `OnTwoPaneChange` action whenever the window class changes
     * (rotation / multi-window split). When `true`, the content pane's
     * paged stream filters out folders so the rail (folders-only) and
     * the content pane (files-only) don't render the same entries twice.
     * Phone single-pane stays `false` so the mixed list with folders
     * pinned first is preserved.
     */
    private val _isTwoPane = MutableStateFlow(false)

    private val _refreshSignal = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val refreshSignal = _refreshSignal.asSharedFlow()

    /**
     * UPG-002-016: combine parent + sort + order + kind into a single
     * `PagedQuery` flow, then `flatMapLatest` so the Paging stream is rebuilt
     * (cursors reset, mediator re-fetched) whenever any of the four inputs
     * change. `distinctUntilChanged` avoids re-emitting on no-op state
     * updates from `_state.update {}` for unrelated fields.
     */
    val pagedItems: Flow<PagingData<Item>> = combine(
        parentIdFlow,
        sortByFlow,
        sortOrderFlow,
        kindFilterFlow,
        _isTwoPane,
    ) { parentId, sortBy, sortOrder, kindFilter, isTwoPane ->
        PagedQuery(parentId, sortBy, sortOrder, kindFilter, filesOnly = isTwoPane)
    }
        .distinctUntilChanged()
        .flatMapLatest { query ->
            fileRepository.pagedItems(
                parentId = query.parentId,
                sortBy = query.sortBy,
                sortOrder = query.sortOrder,
                kindFilter = query.kindFilter,
                filesOnly = query.filesOnly,
            )
        }
        .cachedIn(viewModelScope)

    private data class PagedQuery(
        val parentId: String?,
        val sortBy: SortBy,
        val sortOrder: SortOrder,
        val kindFilter: FileKind?,
        // UPG-016 Pattern A — sourced from `_isTwoPane`. When `true`, the
        // content paging stream filters out folders so the tablet two-pane
        // rail + content don't duplicate the same entries.
        val filesOnly: Boolean,
    )

    /**
     * UPG-002-029: subscribe to SSE batch-operation events. Only emissions
     * matching [_state]'s active operationId are applied; everything else
     * is ignored so two batches (own + remote) can't trample each other.
     */
    private fun observeBatchSyncEvents() {
        syncRepository.events
            .onEach { event ->
                val active = _state.value.activeBatchOperation ?: return@onEach
                when (event) {
                    is SyncEvent.OperationProgress -> {
                        if (event.operationId != active.operationId) return@onEach
                        _state.update {
                            val current = it.activeBatchOperation ?: return@update it
                            it.copy(
                                activeBatchOperation = current.copy(progress = event.progress),
                            )
                        }
                    }
                    is SyncEvent.OperationCompleted -> {
                        if (event.operationId != active.operationId) return@onEach
                        _state.update {
                            val current = it.activeBatchOperation ?: return@update it
                            it.copy(
                                activeBatchOperation = current.copy(
                                    progress = 100,
                                    isComplete = true,
                                ),
                            )
                        }
                        _refreshSignal.emit(Unit)
                    }
                    is SyncEvent.OperationFailed -> {
                        if (event.operationId != active.operationId) return@onEach
                        _state.update { it.copy(activeBatchOperation = null) }
                        eventChannel.send(
                            FileBrowserEvent.ShowError(
                                UiText.Resource(Res.string.files_batch_failed),
                            ),
                        )
                    }
                    else -> Unit
                }
            }
            .launchIn(viewModelScope)
    }

    private fun observeNetworkStatus() {
        networkObserver.isConnected
            .onEach { connected ->
                _state.update { it.copy(isOffline = !connected) }
            }
            .launchIn(viewModelScope)
    }

    /**
     * AC-006-100..107: mirror SyncRepository.status into state and run the
     * happy-path 3s SYNCED auto-hide. The `delay` lives here (not the DS
     * component) per `feedback_no_remember_in_ds_components` — the pill stays
     * a pure function of state.
     */
    private fun observeSyncStatus() {
        syncRepository.status
            .onEach { status ->
                _state.update { it.copy(syncStatus = status, showSyncPill = true) }
                if (status == SyncStatus.SYNCED) {
                    delay(SYNC_PILL_AUTO_HIDE_DELAY)
                    // Only hide if the state is still SYNCED — a transition
                    // out of SYNCED during the delay should keep the pill
                    // visible so the new state is announced.
                    _state.update { current ->
                        if (current.syncStatus == SyncStatus.SYNCED) {
                            current.copy(showSyncPill = false)
                        } else {
                            current
                        }
                    }
                }
            }
            .launchIn(viewModelScope)
    }

    fun onAction(action: FileBrowserAction) {
        when (action) {
            is FileBrowserAction.NavigateToFolder -> navigateToFolder(action.folder)
            is FileBrowserAction.OpenFolder -> openFolder(action.folderId)
            FileBrowserAction.NavigateUp -> navigateUp()
            FileBrowserAction.NavigateToRoot -> navigateToRoot()
            FileBrowserAction.ToggleViewMode -> toggleViewMode()
            FileBrowserAction.Refresh -> refresh()
            is FileBrowserAction.OnItemClick -> onItemClick(action.item)
            is FileBrowserAction.OnItemLongPress -> onItemLongPress(action.item)
            is FileBrowserAction.OnItemOverflowClick -> {
                // UPG-010 UX FIX: overflow tap opens the single-item context
                // menu without entering selection mode. Suppressed while
                // selection mode is active (the bar's actions cover the
                // multi-select equivalents).
                if (!_state.value.isSelectionMode) {
                    _state.update { it.copy(selectedItem = action.item) }
                }
            }
            FileBrowserAction.OnFabClick -> viewModelScope.launch {
                // R5.2a: FAB now triggers the OS file picker for upload. The
                // "New folder" affordance moved to a dedicated TopAppBar
                // IconButton (FileBrowserAction.ShowCreateFolderDialog), so
                // the FAB has a single responsibility.
                uploadEventChannel.send(FileBrowserUploadEvent.OpenUploadPicker)
            }
            is FileBrowserAction.PickerResult -> onPickerResult(action.result)
            FileBrowserAction.RetryUpload -> retryLastUpload()
            is FileBrowserAction.CreateFolder -> createFolder(action.name)
            is FileBrowserAction.RenameItem -> renameItem(action.newName)
            is FileBrowserAction.ConfirmDelete -> deleteItem(action.item)
            FileBrowserAction.DismissDialog -> dismissDialogs()
            FileBrowserAction.ShowCreateFolderDialog -> {
                _state.update { it.copy(showCreateFolderDialog = true) }
            }
            is FileBrowserAction.ShowRenameDialog -> {
                _state.update { it.copy(selectedItem = action.item, showRenameDialog = true) }
            }
            is FileBrowserAction.ShowDeleteDialog -> showDeleteDialog(action.item)
            is FileBrowserAction.ShowMovePicker -> {
                // UPG-014: the Move picker is now a dialog hosted from
                // FileBrowserScreen; setting this state field renders the
                // dialog. No navigate-event emit.
                _state.update { it.copy(showMovePickerFor = action.item) }
            }
            FileBrowserAction.DismissMovePicker -> {
                _state.update { it.copy(showMovePickerFor = null) }
            }
            FileBrowserAction.DismissBatchMovePicker -> {
                // Selection state intentionally preserved (R-013-003).
                _state.update { it.copy(showBatchMovePickerForIds = null) }
            }
            FileBrowserAction.OnMovePickerSucceeded -> {
                // UPG-014: single-item picker performed the PATCH itself.
                // Dismiss + trigger Refresh for storage usage / cursor sync.
                _state.update { it.copy(showMovePickerFor = null) }
                refresh()
            }
            FileBrowserAction.OnSearchClick -> {
                viewModelScope.launch {
                    val folder = _state.value.currentFolder
                    eventChannel.send(
                        FileBrowserEvent.NavigateToSearch(
                            currentFolderId = folder?.id,
                            currentFolderName = folder?.name,
                        )
                    )
                }
            }
            FileBrowserAction.RetrySyncConnection -> retrySyncConnection()
            FileBrowserAction.HideSyncPill -> _state.update { it.copy(showSyncPill = false) }
            is FileBrowserAction.SetSortFilterSheetOpen -> {
                // UPG-002-022: don't open the sheet while offline — a sort or
                // kind change requires a network re-fetch (CLAUDE.md §Offline).
                if (action.open && _state.value.isOffline) return
                _state.update { it.copy(showSortFilterSheet = action.open) }
            }
            is FileBrowserAction.SetSort -> {
                _state.update {
                    it.copy(
                        sortBy = action.sortBy,
                        sortOrder = action.sortOrder,
                    )
                }
                sortByFlow.value = action.sortBy
                sortOrderFlow.value = action.sortOrder
            }
            is FileBrowserAction.SetKindFilter -> {
                _state.update { it.copy(kindFilter = action.kind) }
                kindFilterFlow.value = action.kind
            }
            is FileBrowserAction.EnterSelectionMode -> {
                _state.update {
                    it.copy(
                        isSelectionMode = true,
                        selectedIds = setOf(action.item.id),
                    )
                }
            }
            FileBrowserAction.ExitSelectionMode -> {
                _state.update { it.copy(isSelectionMode = false, selectedIds = emptySet()) }
            }
            is FileBrowserAction.ToggleItemSelected -> {
                _state.update { current ->
                    val nextIds = if (action.item.id in current.selectedIds) {
                        current.selectedIds - action.item.id
                    } else {
                        current.selectedIds + action.item.id
                    }
                    // Auto-leave selection mode when the last item is removed.
                    current.copy(
                        selectedIds = nextIds,
                        isSelectionMode = nextIds.isNotEmpty(),
                    )
                }
            }
            FileBrowserAction.ShowBatchDeleteDialog -> {
                if (_state.value.selectedIds.isNotEmpty()) {
                    _state.update { it.copy(showBatchDeleteDialog = true) }
                }
            }
            FileBrowserAction.ConfirmBatchDelete -> {
                _state.update { it.copy(showBatchDeleteDialog = false) }
                batchDelete()
            }
            is FileBrowserAction.ConfirmBatchMove -> {
                // UPG-014: clear picker-dialog state up-front so the dialog
                // dismisses immediately when the user confirms; the actual
                // batchMove RPC runs through the existing path (UPG-010-031),
                // surfacing success/error via snackbar without keeping the
                // dialog in the way.
                _state.update { it.copy(showBatchMovePickerForIds = null) }
                batchMove(action.targetParentId)
            }
            FileBrowserAction.ShowBatchMovePicker -> {
                // UPG-014: snapshot selectedIds into a state field that
                // drives the dialog render in FileBrowserScreen. Selection
                // state (isSelectionMode + selectedIds) is intentionally
                // PRESERVED — DismissBatchMovePicker clears only the
                // picker-payload field, leaving selection so the user can
                // retry without re-selecting (R-013-003).
                val ids = _state.value.selectedIds.toList()
                if (ids.isEmpty() || _state.value.isOffline) return
                _state.update { it.copy(showBatchMovePickerForIds = ids) }
            }
            FileBrowserAction.DismissBatchProgress -> {
                _state.update { it.copy(activeBatchOperation = null) }
            }
            // UPG-010 E-flow-1: drag + retry handlers
            is FileBrowserAction.DragStarted -> onDragStarted(action.item)
            is FileBrowserAction.DragUpdated -> onDragUpdated(action.hoveredItemId)
            FileBrowserAction.DragCancelled -> onDragCancelled()
            is FileBrowserAction.DragDropped -> onDragDropped(
                targetFolderId = action.targetFolderId,
                targetFolderName = action.targetFolderName,
            )
            FileBrowserAction.ConfirmPendingMove -> onConfirmPendingMove()
            FileBrowserAction.CancelPendingMove -> {
                _state.update { it.copy(pendingMoveTarget = null) }
            }
            FileBrowserAction.DismissErrorSnackbar -> {
                _state.update {
                    it.copy(
                        batchDeleteRetryIds = emptyList(),
                        batchMoveRetryItemIds = emptyList(),
                        batchMoveRetryTarget = null,
                    )
                }
            }
            is FileBrowserAction.RetryBatchDelete -> retryBatchDelete(action.itemIds)
            is FileBrowserAction.RetryBatchMove -> retryBatchMove(
                itemIds = action.itemIds,
                targetParentId = action.targetParentId,
            )
            // UPG-011 E-flow-3 — tablet folder-tree rail
            is FileBrowserAction.RailNavigateInto -> railNavigateInto(action.folder)
            is FileBrowserAction.RailNavigateUp -> railNavigateUp(action.crumbIndex)
            FileBrowserAction.RailCreateFolder -> {
                // GAP-011-004: same dialog as the FAB / context-menu path; the
                // only difference is the parent id stashed in
                // `pendingCreateFolderParentId` so `createFolder()` picks up
                // the rail's current folder instead of the content pane's.
                _state.update {
                    it.copy(
                        showCreateFolderDialog = true,
                        pendingCreateFolderParentId = it.railCurrentFolder?.id,
                    )
                }
            }
            FileBrowserAction.LoadRailRoot -> Unit // No-op — observeRailFolders auto-loads.
            is FileBrowserAction.OnTwoPaneChange -> {
                // UPG-016 Pattern A — adaptive container reports the current
                // window class's two-pane mode. The MutableStateFlow update
                // is participating in the `pagedItems` combine, so a flip
                // tears down and rebuilds the paging stream with the new
                // `filesOnly` value. distinctUntilChanged on the upstream
                // dedupes no-op replays.
                _isTwoPane.value = action.isTwoPane
            }
        }
    }

    /**
     * UPG-011 MAJOR-001 fix: prime the rail's root-level folders. Idempotent —
     * skips the reload if the rail is already populated (e.g. configuration
     * change replays the `LaunchedEffect(Unit)` dispatch from the adaptive
     * container's two-pane branch). Only dispatched when the rail actually
     * renders, so phone sessions never pay the network cost.
     */
    // -----------------------------------------------------------------
    // UPG-011 E-flow-3 — tablet folder-tree rail handlers
    // -----------------------------------------------------------------

    /**
     * UPG-011-010/011/025: drill the rail (and content pane) into [folder].
     * Pushes onto the rail stack and also routes the content pane to the same
     * folder. Per UPG-011-025 (which mirrors UPG-010-005 for `NavigateUp`),
     * rail-folder taps clear selection mode in the content pane.
     */
    private fun railNavigateInto(folder: Item) {
        val snapshot = _state.value
        // Push current rail folder onto stack if it exists; otherwise we're
        // drilling from root and the stack stays empty until next drill.
        val newRailStack = snapshot.railFolderStack + listOfNotNull(snapshot.railCurrentFolder)
        val newContentStack = snapshot.folderStack + listOfNotNull(snapshot.currentFolder)
        _state.update {
            it.copy(
                // Rail side
                railCurrentFolder = folder,
                railFolderStack = newRailStack,
                // Content pane mirrors the rail tap so the user sees the
                // tapped folder's children alongside the rail's drill state.
                currentFolder = folder,
                folderStack = newContentStack,
                // UPG-011-025: clear selection mode like NavigateUp does.
                isSelectionMode = false,
                selectedIds = emptySet(),
            )
        }
        parentIdFlow.value = folder.id
        // Rail entries auto-refresh via observeRailFolders flatMapLatest on parentIdFlow.
    }

    /**
     * UPG-011-013: jump the rail to a breadcrumb ancestor at [crumbIndex].
     * Crumb index 0 = root (rail back to top-level). Higher indices step
     * into ancestors of `railCurrentFolder`. The content pane mirrors the new
     * rail scope (consistent with UPG-011-010 navigation contract).
     */
    private fun railNavigateUp(crumbIndex: Int) {
        val snapshot = _state.value
        // Build the full breadcrumb the same way the rail header does:
        // Root (idx 0) → stack entries → railCurrentFolder.
        // crumbIndex 0 = Root; we drop the rail to its empty state.
        // crumbIndex i ∈ [1..stack.size] = railFolderStack[i-1] becomes the
        // new railCurrentFolder; entries before it stay on the stack.
        if (crumbIndex == 0) {
            _state.update {
                it.copy(
                    railCurrentFolder = null,
                    railFolderStack = emptyList(),
                    // Content pane follows rail to root.
                    currentFolder = null,
                    folderStack = emptyList(),
                    isSelectionMode = false,
                    selectedIds = emptySet(),
                )
            }
            parentIdFlow.value = null
            // Rail auto-refreshes via observeRailFolders.
            return
        }
        val targetIndex = crumbIndex - 1 // crumb 1 = stack[0]
        if (targetIndex !in snapshot.railFolderStack.indices) return
        val target = snapshot.railFolderStack[targetIndex]
        val newStack = snapshot.railFolderStack.subList(0, targetIndex)
        _state.update {
            it.copy(
                railCurrentFolder = target,
                railFolderStack = newStack,
                // Content pane mirrors the rail.
                currentFolder = target,
                folderStack = newStack,
                isSelectionMode = false,
                selectedIds = emptySet(),
            )
        }
        parentIdFlow.value = target.id
        // Rail auto-refreshes via observeRailFolders.
    }

    /**
     * Fetch the rail's entry list (folder children of [parentId]) via the
     * existing `FileRepository.getItems` endpoint. The rail is folders-only;
     * file entries are filtered out before commit. Errors are swallowed
     * silently — the rail falls back to empty rather than blocking the screen.
     */
    /**
     * UPG-011 BUG FIX (rail/content same-source): observe FOLDER children of
     * the current parent from Room. Subscribes to the same Room table that
     * backs the content pane's paging — both views update at the same
     * Room-tick. `flatMapLatest` on `parentIdFlow` auto-cancels the
     * previous emission when the user navigates, so there's no stale-list
     * window where rail and content disagree.
     *
     * Always-on for the lifetime of the ViewModel: collecting a Room Flow
     * is essentially free (no network), and keeping it warm means
     * navigation transitions don't have to set up a fresh collector. The
     * collector lives in viewModelScope and is cancelled on VM clear.
     */
    private fun observeRailFolders() {
        // Rail shows the CURRENT folder's children (folders only). The user
        // drills into a child by tapping it — that child becomes the new
        // current folder and the rail re-anchors. The rail-header breadcrumb
        // (built in `FileBrowserRailPane`) shows the full ancestor chain
        // *including* current so the user always sees where they are.
        //  - Root view (currentFolder == null) → rail shows root's children.
        //  - One level in (currentFolder = /Work) → rail shows /Work's children.
        //  - Deep (currentFolder = /Work/Web) → rail shows /Web's children.
        //
        // Supersedes the UPG-015 "sibling view with highlighted current" choice,
        // which made drilling impossible once Pattern A removed folder rows
        // from the content pane (issue: rail-tap drill broken on tablet,
        // 2026-05-19).
        _state
            .map { it.currentFolder?.id }
            .distinctUntilChanged()
            .flatMapLatest { railParentId -> fileRepository.observeFolderChildren(railParentId) }
            .onEach { folders ->
                _state.update {
                    it.copy(
                        railEntries = folders.sortedBy { f -> f.name.lowercase() },
                        railIsLoading = false,
                    )
                }
            }
            .launchIn(viewModelScope)
    }

    // -----------------------------------------------------------------
    // UPG-010 E-flow-1 — drag handlers
    // -----------------------------------------------------------------

    /**
     * UPG-010-018/019/028: start a drag. Blocked when offline. Routes by
     * current selection mode:
     *  - `isSelectionMode == false` → [DragState.SingleItemDrag] (the dragged
     *    item only). Does NOT enter selection mode per GAP-010-001 Option A.
     *  - `isSelectionMode == true` → [DragState.MultiSelectDrag] with the
     *    full selected set + the dragged row auto-added if missing.
     */
    private fun onDragStarted(item: Item) {
        val snapshot = _state.value
        if (snapshot.isOffline) return // UPG-010-028
        if (snapshot.dragState !is DragState.Idle) return
        val next = if (snapshot.isSelectionMode) {
            DragState.MultiSelectDrag(
                selectedIds = snapshot.selectedIds + item.id,
            )
        } else {
            DragState.SingleItemDrag(itemId = item.id)
        }
        _state.update { it.copy(dragState = next) }
    }

    /**
     * UPG-010-021/022/023: update the hovered target on the active drag
     * variant. No-op when [DragState.Idle] (drag gesture ended before this
     * pointer event landed).
     */
    private fun onDragUpdated(hoveredItemId: String?) {
        _state.update { current ->
            current.copy(
                dragState = when (val active = current.dragState) {
                    DragState.Idle -> active
                    is DragState.SingleItemDrag -> active.copy(hoveredTargetId = hoveredItemId)
                    is DragState.MultiSelectDrag -> active.copy(hoveredTargetId = hoveredItemId)
                },
            )
        }
    }

    /**
     * UPG-010-025: drag released on an invalid target. Reset to Idle.
     * Preserves selection state for `MultiSelectDrag` (UPG-010-035) — the
     * user might still want to move via the action sheet.
     */
    private fun onDragCancelled() {
        _state.update { it.copy(dragState = DragState.Idle) }
    }

    /**
     * UPG-010-024 + UX FIX: drag released on a valid folder target. Stages
     * the move in [FileBrowserState.pendingMoveTarget] and surfaces a
     * confirmation dialog instead of firing batchMove directly. Drag state
     * is reset so the row's drop highlight clears; selection state is
     * preserved until the user confirms (cancel keeps selection so they
     * can re-drag).
     */
    private fun onDragDropped(targetFolderId: String, targetFolderName: String) {
        val snapshot = _state.value
        val ids: List<String> = when (val active = snapshot.dragState) {
            is DragState.SingleItemDrag -> listOf(active.itemId)
            is DragState.MultiSelectDrag -> active.selectedIds.toList()
            DragState.Idle -> return
        }
        val wasMulti = snapshot.dragState is DragState.MultiSelectDrag
        _state.update {
            it.copy(
                dragState = DragState.Idle,
                pendingMoveTarget = PendingMoveTarget(
                    targetFolderId = targetFolderId,
                    targetFolderName = targetFolderName,
                    itemIds = ids,
                    wasMultiSelect = wasMulti,
                ),
            )
        }
    }

    /**
     * UX FIX: user tapped Move in the drag-drop confirmation dialog. Fires
     * the staged batchMove against the destination and clears
     * [FileBrowserState.pendingMoveTarget]. Selection mode is cleared
     * for the multi-select case (matches the pre-confirmation behaviour
     * once the move is committed).
     */
    private fun onConfirmPendingMove() {
        val target = _state.value.pendingMoveTarget ?: return
        _state.update {
            it.copy(
                pendingMoveTarget = null,
                isSelectionMode = if (target.wasMultiSelect) false else it.isSelectionMode,
                selectedIds = if (target.wasMultiSelect) emptySet() else it.selectedIds,
            )
        }
        viewModelScope.launch {
            executeDragMove(target.itemIds, target.targetFolderId, target.targetFolderName)
        }
    }

    /**
     * UPG-010-024/026: drag-initiated move uses the sync batch endpoint (≤100
     * items — the UI page size is below the threshold). On success emits a
     * `Kind=Move` snackbar with the destination folder name; on failure emits
     * a `Kind=Error` + Retry snackbar carrying the same ids + target.
     */
    private suspend fun executeDragMove(
        ids: List<String>,
        targetFolderId: String,
        targetFolderName: String,
    ) {
        if (ids.isEmpty()) return
        // GAP-010-004: sync batch endpoints return atomic 204-or-error, no per-item breakdown.
        // Kind=BulkPartial reserved for async batch path (>100 items). Use Kind=Error + Retry at sync tier.
        fileRepository.batchMove(ids, targetFolderId)
            .onSuccess {
                _state.update {
                    it.copy(
                        batchMoveRetryItemIds = emptyList(),
                        batchMoveRetryTarget = null,
                    )
                }
                eventChannel.send(
                    FileBrowserEvent.ShowMoveSuccessSnackbar(folderName = targetFolderName),
                )
                _refreshSignal.emit(Unit)
            }
            .onFailure {
                _state.update {
                    it.copy(
                        batchMoveRetryItemIds = ids,
                        batchMoveRetryTarget = targetFolderId,
                    )
                }
                eventChannel.send(
                    FileBrowserEvent.ShowMoveErrorSnackbar(
                        failedCount = ids.size,
                        retryIds = ids,
                        targetParentId = targetFolderId,
                    ),
                )
            }
    }

    /**
     * UPG-010-030: Retry from the delete-error snackbar. Re-runs the sync
     * batch delete with the same IDs. Bypasses the confirmation dialog —
     * the user already confirmed once before the failure.
     */
    private fun retryBatchDelete(itemIds: List<String>) {
        if (itemIds.isEmpty()) return
        viewModelScope.launch {
            // GAP-010-004: sync batch endpoints return atomic 204-or-error, no per-item breakdown.
            // Kind=BulkPartial reserved for async batch path (>100 items). Use Kind=Error + Retry at sync tier.
            fileRepository.batchDelete(itemIds)
                .onSuccess {
                    _state.update {
                        it.copy(
                            isSelectionMode = false,
                            selectedIds = emptySet(),
                            batchDeleteRetryIds = emptyList(),
                        )
                    }
                    eventChannel.send(
                        FileBrowserEvent.ShowDeleteSuccessSnackbar(deletedCount = itemIds.size),
                    )
                    _refreshSignal.emit(Unit)
                }
                .onFailure {
                    _state.update { it.copy(batchDeleteRetryIds = itemIds) }
                    eventChannel.send(
                        FileBrowserEvent.ShowDeleteErrorSnackbar(
                            failedCount = itemIds.size,
                            retryIds = itemIds,
                        ),
                    )
                }
        }
    }

    /**
     * UPG-010-031: Retry from the move-error snackbar. Re-runs the sync batch
     * move with the same IDs + target.
     */
    private fun retryBatchMove(itemIds: List<String>, targetParentId: String?) {
        if (itemIds.isEmpty()) return
        viewModelScope.launch {
            // GAP-010-004: sync batch endpoints return atomic 204-or-error, no per-item breakdown.
            // Kind=BulkPartial reserved for async batch path (>100 items). Use Kind=Error + Retry at sync tier.
            fileRepository.batchMove(itemIds, targetParentId)
                .onSuccess {
                    _state.update {
                        it.copy(
                            batchMoveRetryItemIds = emptyList(),
                            batchMoveRetryTarget = null,
                        )
                    }
                    _refreshSignal.emit(Unit)
                }
                .onFailure {
                    // UPG-014 ARCH-001 fix: coerce null root-target to "" so
                    // the retry-snackbar gate fires (null = no-pending sentinel).
                    _state.update {
                        it.copy(
                            batchMoveRetryItemIds = itemIds,
                            batchMoveRetryTarget = targetParentId ?: "",
                        )
                    }
                    eventChannel.send(
                        FileBrowserEvent.ShowMoveErrorSnackbar(
                            failedCount = itemIds.size,
                            retryIds = itemIds,
                            targetParentId = targetParentId,
                        ),
                    )
                }
        }
    }

    /**
     * AC-006-105: Tap Retry on the sync-error banner. Delegates to
     * [SyncRepository.retry] which resets the backoff counter and forces the
     * upstream gate to re-evaluate, reopening the SSE flow. The subsequent
     * `status` emissions drive the pill back through CONNECTING → SYNCED.
     */
    private fun retrySyncConnection() {
        syncRepository.retry()
    }

    private fun navigateToFolder(folder: Item) {
        val currentState = _state.value
        val newStack = currentState.folderStack + listOfNotNull(currentState.currentFolder)

        _state.update {
            it.copy(currentFolder = folder, folderStack = newStack)
        }
        parentIdFlow.value = folder.id
    }

    private fun navigateUp() {
        val currentState = _state.value
        if (currentState.folderStack.isEmpty() && currentState.currentFolder == null) return

        val newStack = currentState.folderStack.dropLast(1)
        val parentFolder = currentState.folderStack.lastOrNull()

        // UPG-011 BUG FIX: rail and content navigate together. Pop the rail
        // one level alongside content so the tablet panel doesn't stall on
        // back-nav. Rail invariant: railFolderStack mirrors folderStack and
        // railCurrentFolder mirrors currentFolder (kept in sync by every
        // navigation handler — railNavigateInto, NavigateToFolder, and now
        // navigateUp + navigateToRoot).
        val newRailStack = currentState.railFolderStack.dropLast(1)
        val newRailCurrent = currentState.railFolderStack.lastOrNull()

        // UPG-010-005: navigating up while in selection mode clears the selection.
        _state.update {
            it.copy(
                currentFolder = parentFolder,
                folderStack = newStack,
                railCurrentFolder = newRailCurrent,
                railFolderStack = newRailStack,
                isSelectionMode = false,
                selectedIds = emptySet(),
            )
        }
        parentIdFlow.value = parentFolder?.id
        // Rail auto-refreshes via observeRailFolders flatMapLatest on parentIdFlow.
    }

    /**
     * Jumps directly to root, clearing the entire folder stack atomically.
     * Replaces the synchronous while-NavigateUp loop in the breadcrumb lambda
     * which spun forever on a stale state snapshot (PR #13 review).
     */
    private fun navigateToRoot() {
        if (_state.value.folderStack.isEmpty() && _state.value.currentFolder == null) return
        // UPG-010-005: navigating to root while in selection mode clears the selection.
        // UPG-011 BUG FIX: rail also resets to root so the tablet panel
        // doesn't stall pointing at a deeper folder.
        _state.update {
            it.copy(
                currentFolder = null,
                folderStack = emptyList(),
                railCurrentFolder = null,
                railFolderStack = emptyList(),
                isSelectionMode = false,
                selectedIds = emptySet(),
            )
        }
        parentIdFlow.value = null
        // Rail auto-refreshes via observeRailFolders.
    }

    /**
     * Deep-link entry point (AC-002-057, AC-002-063): resolve a parent folder
     * by id and jump into it. No-ops silently if already showing that folder
     * (repeat deep-links on the same parent during a single app session).
     * On lookup failure (e.g. folder deleted by another device), falls back
     * to root and surfaces a snackbar error.
     */
    private fun openFolder(folderId: String) {
        if (_state.value.currentFolder?.id == folderId) return
        viewModelScope.launch {
            fileRepository.getItem(folderId)
                .onSuccess { item ->
                    // Reset stack to root first so the target folder's ancestor
                    // path doesn't get piled on top of whatever was showing.
                    _state.update { it.copy(currentFolder = null, folderStack = emptyList()) }
                    navigateToFolder(item)
                }
                .onFailure { error ->
                    eventChannel.send(FileBrowserEvent.ShowError(error.toDispatchedUiText()))
                }
        }
    }

    private fun toggleViewMode() {
        _state.update {
            it.copy(
                viewMode = when (it.viewMode) {
                    ViewMode.LIST -> ViewMode.GRID
                    ViewMode.GRID -> ViewMode.LIST
                },
            )
        }
    }

    private fun refresh() {
        viewModelScope.launch { _refreshSignal.emit(Unit) }
        loadStorageUsage()
    }

    private fun loadStorageUsage() {
        viewModelScope.launch {
            fileRepository.getStorageUsage()
                .onSuccess { usage ->
                    _state.update { it.copy(storageUsage = usage) }
                }
        }
    }

    private fun onItemClick(item: Item) {
        // In selection mode, taps toggle selection instead of navigating /
        // opening file detail (UPG-002-027 UX).
        if (_state.value.isSelectionMode) {
            onAction(FileBrowserAction.ToggleItemSelected(item))
            return
        }
        when (item.type) {
            FileType.FOLDER -> navigateToFolder(item)
            FileType.REGULAR -> {
                viewModelScope.launch {
                    eventChannel.send(FileBrowserEvent.NavigateToFileDetail(item.id))
                }
            }
        }
    }

    private fun onItemLongPress(item: Item) {
        // First long-press flips the screen into selection mode + selects the
        // pressed item. Subsequent long-presses are no-ops (taps drive the
        // toggle from then on per `onItemClick`).
        if (_state.value.isSelectionMode) return
        _state.update {
            it.copy(
                isSelectionMode = true,
                selectedIds = setOf(item.id),
                // Clear the legacy single-item context menu state — the
                // selection-mode UX supersedes it.
                selectedItem = null,
            )
        }
    }

    private fun createFolder(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(isDialogLoading = true, dialogError = null) }

            // UPG-011-014: rail-driven create-folder targets the rail's
            // current folder (set via `pendingCreateFolderParentId`); legacy
            // FAB / context-menu paths fall back to the content pane folder.
            val snapshot = _state.value
            val parentId = snapshot.pendingCreateFolderParentId
                ?: snapshot.currentFolder?.id
            fileRepository.createFolder(name = name.trim(), parentId = parentId)
                .onSuccess {
                    _state.update {
                        it.copy(
                            showCreateFolderDialog = false,
                            isDialogLoading = false,
                            dialogError = null,
                            pendingCreateFolderParentId = null,
                        )
                    }
                    _refreshSignal.emit(Unit)
                    // UPG-011-014: rail auto-refreshes via observeRailFolders
                    // — the new folder lands in Room and the rail's Flow
                    // re-emits with the updated list. No manual reload here.
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            isDialogLoading = false,
                            dialogError = error.toDispatchedUiText(),
                        )
                    }
                }
        }
    }

    private fun renameItem(newName: String) {
        val item = _state.value.selectedItem ?: return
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
                            selectedItem = null,
                            isDialogLoading = false,
                            dialogError = null,
                        )
                    }
                    _refreshSignal.emit(Unit)
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            isDialogLoading = false,
                            dialogError = error.toDispatchedUiText(),
                        )
                    }
                }
        }
    }

    /**
     * Opens the delete dialog and, for folders, fetches the locally-cached
     * child count so the dialog can render the empty-folder variant when
     * applicable (AC-002-041). Uses Room-only lookup — no network call — so
     * the dialog opens immediately and the count races in.
     */
    private fun showDeleteDialog(item: Item) {
        _state.update {
            it.copy(
                selectedItem = item,
                showDeleteDialog = true,
                deleteTargetChildCount = null,
            )
        }
        if (item.type == FileType.FOLDER) {
            viewModelScope.launch {
                val count = fileRepository.countChildren(item.id)
                _state.update { current ->
                    // Guard against the user cancelling + picking a different item
                    // before the count returns; only apply when the same folder
                    // is still the dialog target.
                    if (current.selectedItem?.id == item.id) {
                        current.copy(deleteTargetChildCount = count)
                    } else current
                }
            }
        }
    }

    private fun deleteItem(item: Item) {
        viewModelScope.launch {
            _state.update {
                it.copy(showDeleteDialog = false, selectedItem = null, deleteTargetChildCount = null)
            }

            fileRepository.deleteItem(item.id)
                .onSuccess {
                    _refreshSignal.emit(Unit)
                }
                .onFailure { error ->
                    if (error == DataError.Remote.NOT_FOUND) {
                        // Item already gone server-side — treat as success (AC-002-044).
                        _refreshSignal.emit(Unit)
                    } else {
                        eventChannel.send(FileBrowserEvent.ShowError(error.toDispatchedUiText()))
                    }
                }
        }
    }

    // The move PATCH now runs inside `MovePickerViewModel` (AC-002-094) so the
    // picker can stay open on CIRCULAR_MOVE / VERSION_CONFLICT. FileBrowser
    // just listens for the `moveDidSucceed` signal from the MovePicker route
    // and fires `Refresh` on return — handled in the route composable.

    private fun dismissDialogs() {
        _state.update {
            it.copy(
                selectedItem = null,
                showCreateFolderDialog = false,
                showRenameDialog = false,
                showDeleteDialog = false,
                showBatchDeleteDialog = false,
                showMovePickerFor = null,
                deleteTargetChildCount = null,
                dialogError = null,
                isDialogLoading = false,
                pendingCreateFolderParentId = null,
            )
        }
    }

    /**
     * UPG-002-027 + external-review (fix-loop-1b): route by selection size.
     * At-or-below [FileRepository.BATCH_SYNC_THRESHOLD] (= 100) we block-and-refresh
     * via the sync endpoint, which the server hard-caps at 100 via `@Valid`.
     * Above the threshold we route to the async endpoint, which the backend
     * intentionally does NOT cap (the async path is the cap-bypass route by design);
     * the operation runs server-side and we drive UI via SSE
     * `OPERATION_PROGRESS` / `OPERATION_COMPLETED` / `OPERATION_FAILED`.
     *
     * No client-side >100 rejection — async is the path for large batches.
     */
    private fun batchDelete() {
        val ids = _state.value.selectedIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            if (ids.size <= FileRepository.BATCH_SYNC_THRESHOLD) {
                // GAP-010-004: sync batch endpoints return atomic 204-or-error, no per-item breakdown.
                // Kind=BulkPartial reserved for async batch path (>100 items). Use Kind=Error + Retry at sync tier.
                fileRepository.batchDelete(ids)
                    .onSuccess {
                        _state.update {
                            it.copy(
                                isSelectionMode = false,
                                selectedIds = emptySet(),
                                batchDeleteRetryIds = emptyList(),
                            )
                        }
                        eventChannel.send(
                            FileBrowserEvent.ShowDeleteSuccessSnackbar(deletedCount = ids.size),
                        )
                        _refreshSignal.emit(Unit)
                    }
                    .onFailure {
                        // UPG-010-016/029: preserve isSelectionMode + selectedIds so user can retry.
                        _state.update { it.copy(batchDeleteRetryIds = ids) }
                        eventChannel.send(
                            FileBrowserEvent.ShowDeleteErrorSnackbar(
                                failedCount = ids.size,
                                retryIds = ids,
                            ),
                        )
                    }
            } else {
                fileRepository.batchDeleteAsync(ids)
                    .onSuccess { handle ->
                        _state.update {
                            it.copy(
                                isSelectionMode = false,
                                selectedIds = emptySet(),
                                activeBatchOperation = BatchProgress(
                                    operationId = handle.operationId,
                                    kind = BatchKind.DELETE,
                                    totalItems = handle.totalItems,
                                ),
                            )
                        }
                    }
                    .onFailure { error ->
                        eventChannel.send(FileBrowserEvent.ShowError(error.toDispatchedUiText()))
                    }
            }
        }
    }

    private fun batchMove(targetParentId: String?) {
        val ids = _state.value.selectedIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            if (ids.size <= FileRepository.BATCH_SYNC_THRESHOLD) {
                // GAP-010-004: sync batch endpoints return atomic 204-or-error, no per-item breakdown.
                // Kind=BulkPartial reserved for async batch path (>100 items). Use Kind=Error + Retry at sync tier.
                fileRepository.batchMove(ids, targetParentId)
                    .onSuccess {
                        _state.update {
                            it.copy(
                                isSelectionMode = false,
                                selectedIds = emptySet(),
                                batchMoveRetryItemIds = emptyList(),
                                batchMoveRetryTarget = null,
                            )
                        }
                        _refreshSignal.emit(Unit)
                    }
                    .onFailure {
                        // UPG-010-031: preserve selection + populate retry state.
                        // UPG-014 ARCH-001 fix: `batchMoveRetryTarget` uses null
                        // as "no pending retry" sentinel and "" as the root-move
                        // target. A null `targetParentId` here means "move to
                        // root" — coerce to "" so the retry-snackbar gate
                        // (`batchMoveRetryTarget != null`) fires.
                        _state.update {
                            it.copy(
                                batchMoveRetryItemIds = ids,
                                batchMoveRetryTarget = targetParentId ?: "",
                            )
                        }
                        eventChannel.send(
                            FileBrowserEvent.ShowMoveErrorSnackbar(
                                failedCount = ids.size,
                                retryIds = ids,
                                targetParentId = targetParentId,
                            ),
                        )
                    }
            } else {
                fileRepository.batchMoveAsync(ids, targetParentId)
                    .onSuccess { handle ->
                        _state.update {
                            it.copy(
                                isSelectionMode = false,
                                selectedIds = emptySet(),
                                activeBatchOperation = BatchProgress(
                                    operationId = handle.operationId,
                                    kind = BatchKind.MOVE,
                                    totalItems = handle.totalItems,
                                ),
                            )
                        }
                    }
                    .onFailure { error ->
                        eventChannel.send(FileBrowserEvent.ShowError(error.toDispatchedUiText()))
                    }
            }
        }
    }

    // -----------------------------------------------------------------
    // R5.2a — upload flow (FAB → OS picker → UploadRepository.upload)
    // -----------------------------------------------------------------

    /**
     * R5.2a: result of the OS file picker delivered by
     * [FileBrowserAction.PickerResult]. Routes by [PickResult] variant:
     *  - [PickResult.Cancelled] is a neutral user action — no event emitted
     *    (AC-R5-2a-007 / AC-R5-2a-020).
     *  - [PickResult.Unreadable] emits an `UploadFailed` snackbar event with
     *    the mapped `SourceUnreadable` UiText (AC-R5-2a-021).
     *  - [PickResult.Picked] kicks off [startUpload] with the current
     *    folder id as parent (AC-R5-2a-013).
     */
    private fun onPickerResult(result: PickResult) {
        when (result) {
            PickResult.Cancelled -> Unit
            is PickResult.Unreadable -> {
                val reason = UploadError.SourceUnreadable(detail = result.message)
                    .toUploadUiText()
                if (reason != null) {
                    viewModelScope.launch {
                        uploadEventChannel.send(
                            FileBrowserUploadEvent.UploadFailed(
                                displayName = "",
                                reason = reason,
                            ),
                        )
                    }
                }
            }
            is PickResult.Picked -> {
                val parentId = _state.value.currentFolder?.id
                startUpload(picked = result.file, parentId = parentId)
            }
        }
    }

    /**
     * R5.2a: invoked when the user taps "Retry" on the upload-error snackbar.
     * Re-runs the upload pipeline with the previously-picked file. No-op when
     * there is no prior attempt to retry (snackbar should not be visible in
     * that case).
     */
    private fun retryLastUpload() {
        val attempt = _state.value.lastUploadAttempt ?: return
        startUpload(picked = attempt.picked, parentId = attempt.parentId)
    }

    /**
     * R5.2c — enqueue-and-return upload kickoff. The pipeline is now:
     *
     *  1. Build a [com.plcoding.foldio.upload.domain.SourceFile] from the
     *     picked reference.
     *  2. Call [UploadRepository.upload] — which encrypts to a temp cipher
     *     blob, opens the session via `/uploads/initiate`, persists a
     *     `PendingUploadEntity`, enqueues the platform Worker / BGTask, and
     *     returns the server-issued `uploadId` IMMEDIATELY (per the
     *     enqueue-and-return contract documented on
     *     [UploadRepository.upload]).
     *  3. Fire `UploadStarted` for the in-foreground snackbar IMMEDIATELY
     *     after the source opens — before [UploadRepository.upload]'s
     *     inline encryption pass + `/uploads/initiate` round-trip, which
     *     together take 1-3s for a 10-50MB file. Synchronous failures
     *     (VaultLocked, initiate 4xx) fire UploadFailed which dismisses
     *     and replaces the Started snackbar in HomeNavGraph.
     *  4. Close the source — the Worker re-opens ciphertext from
     *     `PendingUploadEntity.temporaryCipherFilePath`; the SourceFile
     *     handle is not needed across the Worker run.
     *  5. The matching terminal snackbar (`UploadCompleted` /
     *     `UploadFailed`) fires from [observeUploadTerminalEvents] when the
     *     Worker reaches a terminal state (Android only — iOS is a stub
     *     until the BGTask progress bridge ships).
     *
     * Snapshots the attempt into [FileBrowserState.lastUploadAttempt] so
     * the error-snackbar Retry can re-fire without re-prompting the OS
     * picker. The snapshot is cleared on terminal `Completed` (see
     * [observeUploadTerminalEvents]) so a successful upload doesn't leave
     * stale retry state behind.
     */
    private fun startUpload(picked: PickedFile, parentId: String?) {
        _state.update {
            it.copy(lastUploadAttempt = UploadAttempt(picked = picked, parentId = parentId))
        }
        viewModelScope.launch {
            sourceFileFactory.create(picked)
                .onFailure { error ->
                    error.toUploadUiText()?.let { reason ->
                        uploadEventChannel.send(
                            FileBrowserUploadEvent.UploadFailed(
                                displayName = picked.displayName,
                                reason = reason,
                            ),
                        )
                    }
                }
                .onSuccess { source ->
                    // Fire `UploadStarted` BEFORE calling upload() so the
                    // "Uploading…" snackbar appears the moment the file is
                    // picked, not 1-3s later after the inline encryption
                    // pass + /uploads/initiate round-trip finishes. The
                    // user is otherwise staring at a quiet screen for the
                    // duration of the encrypt-to-temp-file work even
                    // though nothing is wrong.
                    //
                    // If upload() then fails synchronously (VaultLocked,
                    // SourceUnreadable on stream-open, initiate 4xx/5xx),
                    // the UploadFailed snackbar dismisses + replaces the
                    // Started one in HomeNavGraph's ObserveAsEvents
                    // handler — same net UX as the prior "wait then
                    // succeed/fail" order, but immediate feedback on the
                    // happy path.
                    uploadEventChannel.send(
                        FileBrowserUploadEvent.UploadStarted(picked.displayName),
                    )
                    try {
                        uploadRepository.upload(
                            source = source,
                            parentId = parentId,
                            baseVersionId = null,
                            keepBothToken = null,
                        )
                            .onFailure { error ->
                                // Synchronous enqueue-time failure
                                // (VaultLocked, SourceUnreadable, initiate
                                // 4xx/5xx). The Worker never started, so no
                                // terminal event will arrive — surface
                                // UploadFailed directly here. This will
                                // replace the optimistic Started snackbar
                                // (HomeNavGraph dismisses the current one
                                // before showing the new visual).
                                error.toUploadUiText()?.let { reason ->
                                    uploadEventChannel.send(
                                        FileBrowserUploadEvent.UploadFailed(
                                            displayName = picked.displayName,
                                            reason = reason,
                                        ),
                                    )
                                }
                            }
                    } finally {
                        source.close()
                    }
                }
        }
    }

    /**
     * R5.2c — collect Worker / BGTask terminal events and dispatch the
     * matching snackbar.
     *
     * [UploadProgressObserver] is backed by
     * `WorkManager.getWorkInfosByTagFlow` on Android and is an inert stub
     * on iOS (`emptyFlow()`) — see `UploadProgressObserver.ios.kt`. On a
     * successful Worker completion we also clear [UploadAttempt] so a
     * follow-up failure on a NEW upload doesn't replay a stale Retry
     * against the previously-completed file, and poke [_refreshSignal] so
     * any storage-usage / list-cache refresh tied to upload completion
     * runs.
     *
     * On failure, the observer's [UploadTerminalEvent.Failed.error] may be
     * `null` if the Worker died abnormally (CANCELLED state, or pre-R5.2d
     * Worker that didn't publish an errorKey on `Result.failure`
     * outputData). In that case we fall back to a generic snackbar copy
     * — the R5.2d / W8 progress sheet will wire structured failure
     * reasons.
     */
    private fun observeUploadTerminalEvents() {
        uploadProgressObserver.observe()
            .onEach { event ->
                when (event) {
                    is UploadTerminalEvent.Completed -> {
                        _state.update { it.copy(lastUploadAttempt = null) }
                        uploadEventChannel.send(
                            FileBrowserUploadEvent.UploadCompleted(event.displayName),
                        )
                        _refreshSignal.emit(Unit)
                    }
                    is UploadTerminalEvent.Failed -> {
                        val reason = event.error?.toUploadUiText()
                            ?: UiText.Resource(Res.string.snackbar_upload_failed_unknown)
                        uploadEventChannel.send(
                            FileBrowserUploadEvent.UploadFailed(
                                displayName = event.displayName,
                                reason = reason,
                            ),
                        )
                    }
                }
            }
            .launchIn(viewModelScope)
    }

    private companion object {
        // AC-006-101 happy-path auto-hide: once we hit SYNCED, the pill stays
        // visible long enough to be readable, then fades so the UI goes quiet.
        val SYNC_PILL_AUTO_HIDE_DELAY = 3.seconds

        // Bridge brief screen-leave/return cycles (e.g. dialogs, configuration
        // changes) without re-running `onStart` and re-issuing the storage-usage
        // fetch. Matches the canonical kmp-screen pattern.
        const val SUBSCRIPTION_TIMEOUT_MS = 5_000L
    }
}
