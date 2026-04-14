package com.plcoding.foldio.filemanagement.presentation.browser

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.onFailure
import com.plcoding.foldio.core.domain.util.onSuccess
import com.plcoding.foldio.core.presentation.util.toUiText
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.ItemType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class FileBrowserViewModel(
    private val fileRepository: FileRepository,
    networkObserver: NetworkObserver,
) : ViewModel() {

    private val _state = MutableStateFlow(FileBrowserState())
    val state = _state.asStateFlow()

    private val eventChannel = Channel<FileBrowserEvent>()
    val events = eventChannel.receiveAsFlow()

    /**
     * Drives the paged items flow. When the user navigates into a folder or
     * back out, we update this StateFlow and `flatMapLatest` swaps the active
     * `Pager` so `LazyPagingItems` auto-refreshes to the new parent's contents.
     */
    private val parentIdFlow = MutableStateFlow<String?>(null)

    /**
     * Screen refresh trigger. Emits `Unit` from pull-to-refresh; the screen
     * observes via [refreshSignal] and calls `LazyPagingItems.refresh()`.
     * Using a SharedFlow (not StateFlow) so repeated refreshes always deliver.
     */
    private val _refreshSignal = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val refreshSignal = _refreshSignal.asSharedFlow()

    /**
     * The paged items stream. Changes parent → new Pager → new PagingData.
     * Offline-first via `ItemsRemoteMediator` writing to Room; the UI always
     * renders from Room, so cached rows appear immediately even if the API
     * is unreachable.
     */
    val pagedItems: Flow<PagingData<Item>> = parentIdFlow
        .flatMapLatest { parentId -> fileRepository.pagedItems(parentId) }
        .cachedIn(viewModelScope)

    init {
        networkObserver.isConnected
            .onEach { connected ->
                _state.update { it.copy(isOffline = !connected) }
            }
            .launchIn(viewModelScope)

        loadStorageUsage()
    }

    fun onAction(action: FileBrowserAction) {
        when (action) {
            is FileBrowserAction.NavigateToFolder -> navigateToFolder(action.folder)
            FileBrowserAction.NavigateUp -> navigateUp()
            FileBrowserAction.ToggleViewMode -> toggleViewMode()
            FileBrowserAction.Refresh -> refresh()
            is FileBrowserAction.OnItemClick -> onItemClick(action.item)
            is FileBrowserAction.OnItemLongPress -> onItemLongPress(action.item)
            FileBrowserAction.OnFabClick -> _state.update { it.copy(showCreateFolderDialog = true) }
            is FileBrowserAction.CreateFolder -> createFolder(action.name)
            is FileBrowserAction.RenameItem -> renameItem(action.newName)
            is FileBrowserAction.ConfirmDelete -> deleteItem(action.item)
            is FileBrowserAction.MoveItem -> moveItem(action.targetParentId)
            FileBrowserAction.DismissDialog -> dismissDialogs()
            FileBrowserAction.ShowCreateFolderDialog -> {
                _state.update { it.copy(showCreateFolderDialog = true) }
            }
            is FileBrowserAction.ShowRenameDialog -> {
                _state.update { it.copy(selectedItem = action.item, showRenameDialog = true) }
            }
            is FileBrowserAction.ShowDeleteDialog -> {
                _state.update { it.copy(selectedItem = action.item, showDeleteDialog = true) }
            }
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
        }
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
        when (item.type) {
            ItemType.FOLDER -> navigateToFolder(item)
            ItemType.FILE -> {
                viewModelScope.launch {
                    eventChannel.send(FileBrowserEvent.NavigateToFileDetail(item.id))
                }
            }
        }
    }

    private fun onItemLongPress(item: Item) {
        _state.update { it.copy(selectedItem = item) }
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
                            dialogError = error.toUiText(),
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
                            dialogError = error.toUiText(),
                        )
                    }
                }
        }
    }

    private fun deleteItem(item: Item) {
        viewModelScope.launch {
            _state.update { it.copy(showDeleteDialog = false, selectedItem = null) }

            fileRepository.deleteItem(item.id)
                .onSuccess {
                    _refreshSignal.emit(Unit)
                }
                .onFailure { error ->
                    if (error == DataError.Remote.NOT_FOUND) {
                        // Item already gone server-side — treat as success (AC-002-044).
                        _refreshSignal.emit(Unit)
                    } else {
                        eventChannel.send(FileBrowserEvent.ShowError(error.toUiText()))
                    }
                }
        }
    }

    private fun moveItem(targetParentId: String) {
        val item = _state.value.showMovePickerFor ?: return
        _state.update { it.copy(showMovePickerFor = null) }

        viewModelScope.launch {
            fileRepository.moveItem(
                id = item.id,
                targetParentId = targetParentId,
                baseVersionId = item.currentVersionId,
            ).onSuccess {
                    _refreshSignal.emit(Unit)
                }
                .onFailure { error ->
                    eventChannel.send(FileBrowserEvent.ShowError(error.toUiText()))
                }
        }
    }

    private fun dismissDialogs() {
        _state.update {
            it.copy(
                selectedItem = null,
                showCreateFolderDialog = false,
                showRenameDialog = false,
                showDeleteDialog = false,
                showMovePickerFor = null,
                dialogError = null,
                isDialogLoading = false,
            )
        }
    }
}
