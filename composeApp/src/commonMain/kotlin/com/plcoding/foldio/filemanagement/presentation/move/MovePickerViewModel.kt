package com.plcoding.foldio.filemanagement.presentation.move

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.core.domain.util.onFailure
import com.plcoding.foldio.core.domain.util.onSuccess
import com.plcoding.foldio.core.presentation.util.toUiText
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.ItemType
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

    init {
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
                    _state.update { it.copy(error = error.toUiText(), isLoading = false) }
                }
        }
    }

    private fun toggleFolder(folderId: String) {
        viewModelScope.launch {
            _state.update { current ->
                current.copy(rootFolders = toggleInList(current.rootFolders, folderId))
            }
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
        val result = fileRepository.getItems(parentId = parentId, cursor = null, limit = 100)
        return when (result) {
            is com.plcoding.foldio.core.domain.util.Result.Success -> {
                result.data.items
                    .filter { it.type == ItemType.FOLDER && it.id != itemId }
                    .map { FolderNode(item = it, depth = depth) }
            }
            is com.plcoding.foldio.core.domain.util.Result.Failure -> emptyList()
        }
    }

    private fun confirmMove() {
        val targetId = _state.value.selectedFolderId ?: return
        viewModelScope.launch {
            eventChannel.send(MovePickerEvent.MoveConfirmed(targetId))
        }
    }
}
