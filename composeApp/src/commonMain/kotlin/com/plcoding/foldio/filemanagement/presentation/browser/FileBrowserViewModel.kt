package com.plcoding.foldio.filemanagement.presentation.browser

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.onFailure
import com.plcoding.foldio.core.domain.util.onSuccess
import com.plcoding.foldio.filemanagement.domain.FileKind
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.ItemType
import com.plcoding.foldio.filemanagement.domain.SortBy
import com.plcoding.foldio.filemanagement.domain.SortOrder
import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.filemanagement.presentation.util.toDispatchedUiText
import com.plcoding.foldio.sync.domain.SyncEvent
import com.plcoding.foldio.sync.domain.SyncRepository
import com.plcoding.foldio.sync.domain.SyncStatus
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.files_batch_too_many
import foldio.composeapp.generated.resources.files_batch_failed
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
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS),
            initialValue = FileBrowserState(),
        )

    private val eventChannel = Channel<FileBrowserEvent>()
    val events = eventChannel.receiveAsFlow()

    private val parentIdFlow = MutableStateFlow<String?>(null)
    private val sortByFlow = MutableStateFlow(SortBy.NAME)
    private val sortOrderFlow = MutableStateFlow(SortOrder.ASC)
    private val kindFilterFlow = MutableStateFlow<FileKind?>(null)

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
    ) { parentId, sortBy, sortOrder, kindFilter ->
        PagedQuery(parentId, sortBy, sortOrder, kindFilter)
    }
        .distinctUntilChanged()
        .flatMapLatest { query ->
            fileRepository.pagedItems(
                parentId = query.parentId,
                sortBy = query.sortBy,
                sortOrder = query.sortOrder,
                kindFilter = query.kindFilter,
            )
        }
        .cachedIn(viewModelScope)

    private data class PagedQuery(
        val parentId: String?,
        val sortBy: SortBy,
        val sortOrder: SortOrder,
        val kindFilter: FileKind?,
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
            FileBrowserAction.OnFabClick -> _state.update { it.copy(showCreateFolderDialog = true) }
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
                _state.update { it.copy(showMovePickerFor = action.item) }
                viewModelScope.launch {
                    eventChannel.send(FileBrowserEvent.NavigateToMovePicker(action.item.id))
                }
            }
            FileBrowserAction.OnSearchClick -> {
                viewModelScope.launch {
                    eventChannel.send(FileBrowserEvent.NavigateToSearch)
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
            FileBrowserAction.ConfirmBatchDelete -> batchDelete()
            is FileBrowserAction.ConfirmBatchMove -> batchMove(action.targetParentId)
            FileBrowserAction.DismissBatchProgress -> {
                _state.update { it.copy(activeBatchOperation = null) }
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

        _state.update {
            it.copy(currentFolder = parentFolder, folderStack = newStack)
        }
        parentIdFlow.value = parentFolder?.id
    }

    /**
     * Jumps directly to root, clearing the entire folder stack atomically.
     * Replaces the synchronous while-NavigateUp loop in the breadcrumb lambda
     * which spun forever on a stale state snapshot (PR #13 review).
     */
    private fun navigateToRoot() {
        if (_state.value.folderStack.isEmpty() && _state.value.currentFolder == null) return
        _state.update { it.copy(currentFolder = null, folderStack = emptyList()) }
        parentIdFlow.value = null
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
            ItemType.FOLDER -> navigateToFolder(item)
            ItemType.REGULAR -> {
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

            val parentId = _state.value.currentFolder?.id
            fileRepository.createFolder(name = name.trim(), parentId = parentId)
                .onSuccess {
                    _state.update {
                        it.copy(
                            showCreateFolderDialog = false,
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
        if (item.type == ItemType.FOLDER) {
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
                showMovePickerFor = null,
                deleteTargetChildCount = null,
                dialogError = null,
                isDialogLoading = false,
            )
        }
    }

    /**
     * UPG-002-027 + UPG-002-031: route by selection size. At-or-below
     * [FileRepository.BATCH_SYNC_THRESHOLD] we block-and-refresh; above the
     * threshold we kick the async endpoint and let the SSE listener +
     * progress card drive the UI. > 100 items rejects client-side per the
     * server cap.
     */
    private fun batchDelete() {
        val ids = _state.value.selectedIds.toList()
        if (ids.isEmpty()) return
        if (ids.size > FileRepository.BATCH_SYNC_THRESHOLD) {
            // The threshold equals the server hard-cap (100), so anything
            // larger must be rejected before any wire call.
            viewModelScope.launch {
                eventChannel.send(
                    FileBrowserEvent.ShowError(
                        UiText.Resource(Res.string.files_batch_too_many),
                    ),
                )
            }
            return
        }
        viewModelScope.launch {
            if (ids.size <= FileRepository.BATCH_SYNC_THRESHOLD) {
                fileRepository.batchDelete(ids)
                    .onSuccess {
                        _state.update {
                            it.copy(isSelectionMode = false, selectedIds = emptySet())
                        }
                        _refreshSignal.emit(Unit)
                    }
                    .onFailure { error ->
                        eventChannel.send(FileBrowserEvent.ShowError(error.toDispatchedUiText()))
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
        if (ids.size > FileRepository.BATCH_SYNC_THRESHOLD) {
            viewModelScope.launch {
                eventChannel.send(
                    FileBrowserEvent.ShowError(
                        UiText.Resource(Res.string.files_batch_too_many),
                    ),
                )
            }
            return
        }
        viewModelScope.launch {
            if (ids.size <= FileRepository.BATCH_SYNC_THRESHOLD) {
                fileRepository.batchMove(ids, targetParentId)
                    .onSuccess {
                        _state.update {
                            it.copy(isSelectionMode = false, selectedIds = emptySet())
                        }
                        _refreshSignal.emit(Unit)
                    }
                    .onFailure { error ->
                        eventChannel.send(FileBrowserEvent.ShowError(error.toDispatchedUiText()))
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
