package com.plcoding.foldio.filemanagement.presentation.move

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.map
import com.plcoding.foldio.core.domain.util.onFailure
import com.plcoding.foldio.core.domain.util.onSuccess
import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.core.presentation.util.toUiText
import com.plcoding.foldio.filemanagement.domain.FileManagementError
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.ItemType
import com.plcoding.foldio.filemanagement.presentation.util.toUiText as toFileManagementUiText
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class MovePickerViewModel(
    private val itemId: String,
    private val fileRepository: FileRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(MovePickerState(itemToMoveId = itemId))
    val state = _state.asStateFlow()

    private val eventChannel = Channel<MovePickerEvent>()
    val events = eventChannel.receiveAsFlow()

    private var started = false

    /**
     * Called from the screen via `LaunchedEffect(Unit) { viewModel.onStart() }`.
     */
    fun onStart() {
        if (started) return
        started = true
        loadItemToMove()
        loadRootFolders()
    }

    fun onAction(action: MovePickerAction) {
        when (action) {
            is MovePickerAction.ToggleFolder -> toggleFolder(action.folderId)
            is MovePickerAction.SelectFolder -> {
                _state.update { it.copy(selectedFolderId = action.folderId) }
            }
            MovePickerAction.ConfirmMove -> confirmMove()
            MovePickerAction.GoBack -> {
                viewModelScope.launch { eventChannel.send(MovePickerEvent.NavigateBack) }
            }
        }
    }

    /**
     * Fetches the item being moved so we have its `currentVersionId` for the
     * optimistic-concurrency check on the PATCH call. Silent on failure — the
     * move call itself will fail later with a clearer error.
     */
    private fun loadItemToMove() {
        viewModelScope.launch {
            fileRepository.getItem(itemId).onSuccess { item ->
                _state.update { it.copy(itemToMove = item) }
            }
        }
    }

    private fun loadRootFolders() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }

            fileRepository.getItems(parentId = null, cursor = null, limit = 100)
                .onSuccess { paginated ->
                    val folders = paginated.items
                        .filter { it.type == ItemType.FOLDER && it.id != itemId }
                        .map { FolderNode(item = it, depth = 0) }
                    _state.update { it.copy(rootFolders = folders, isLoading = false) }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(error = error.toDispatchedUiText(), isLoading = false)
                    }
                }
        }
    }

    private fun toggleFolder(folderId: String) {
        viewModelScope.launch {
            // Resolve the new tree OUTSIDE the `update { }` lambda — MutableStateFlow.update
            // is a non-suspend CAS-retry loop; calling suspend work inside it fires the
            // network request multiple times on contention and doesn't compile in the
            // first place.
            val newTree = toggleInList(_state.value.rootFolders, folderId)
            _state.update { it.copy(rootFolders = newTree) }
        }
    }

    private suspend fun toggleInList(
        nodes: List<FolderNode>,
        targetId: String,
    ): List<FolderNode> {
        return nodes.map { node ->
            if (node.item.id == targetId) {
                if (node.isExpanded) {
                    node.copy(isExpanded = false)
                } else {
                    if (node.children.isEmpty() && !node.isLoadingChildren) {
                        val children = loadChildren(node.item.id, node.depth + 1)
                        node.copy(isExpanded = true, children = children)
                    } else {
                        node.copy(isExpanded = true)
                    }
                }
            } else {
                node.copy(children = toggleInList(node.children, targetId))
            }
        }
    }

    private suspend fun loadChildren(parentId: String, depth: Int): List<FolderNode> {
        return fileRepository.getItems(parentId = parentId, cursor = null, limit = 100)
            .map { paginated ->
                paginated.items
                    .filter { it.type == ItemType.FOLDER && it.id != itemId }
                    .map { FolderNode(item = it, depth = depth) }
            }
            .let { result ->
                when (result) {
                    is com.plcoding.foldio.core.domain.util.Result.Success -> result.data
                    is com.plcoding.foldio.core.domain.util.Result.Failure -> emptyList()
                }
            }
    }

    /**
     * AC-002-094: performs the move PATCH directly. On CIRCULAR_MOVE /
     * VERSION_CONFLICT / any other failure, sets `state.error` and stays open
     * so the user can pick a different target. Previously the picker popped
     * back BEFORE the PATCH resolved, leaving no way to recover when the
     * backend rejected the target.
     */
    private fun confirmMove() {
        val targetId = _state.value.selectedFolderId ?: return
        val item = _state.value.itemToMove ?: return
        if (_state.value.isConfirming) return

        viewModelScope.launch {
            _state.update { it.copy(isConfirming = true, error = null) }

            fileRepository.moveItem(
                id = item.id,
                targetParentId = targetId,
                baseVersionId = item.currentVersionId,
            )
                .onSuccess {
                    _state.update { it.copy(isConfirming = false) }
                    // PATCH succeeded + repo cleared remote_keys for this item.
                    // Close the picker; Files browser re-observes Room automatically.
                    eventChannel.send(MovePickerEvent.MoveSucceeded)
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            isConfirming = false,
                            error = error.toDispatchedUiText(),
                        )
                    }
                }
        }
    }

    /**
     * Dispatches to the feature-specific UiText mapping for FileManagementError
     * (CircularMove / VersionConflict / DuplicateName / ActiveUpload) and
     * falls back to the core DataError mapping otherwise. Keeps feature
     * error strings out of core DataErrorToUiText.
     */
    private fun DataError.toDispatchedUiText(): UiText = when (this) {
        is FileManagementError -> toFileManagementUiText()
        else -> toUiText()
    }
}
