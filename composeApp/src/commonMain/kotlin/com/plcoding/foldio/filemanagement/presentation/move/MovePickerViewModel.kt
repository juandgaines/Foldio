package com.plcoding.foldio.filemanagement.presentation.move

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.core.domain.util.map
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

    private var started = false

    /**
     * Called from the screen via `LaunchedEffect(Unit) { viewModel.onStart() }`.
     * Keeps load timing under the UI's lifecycle instead of construction time
     * — tests don't implicitly run the network, and the load re-triggers on
     * re-subscription (PR #13 review).
     */
    fun onStart() {
        if (started) return
        started = true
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
            // Resolve the new tree OUTSIDE the `update { }` lambda — MutableStateFlow.update
            // is a non-suspend CAS-retry loop; calling suspend work inside it fires the
            // network request multiple times on contention and doesn't compile in the
            // first place (PR #13 review).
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

    private fun confirmMove() {
        val targetId = _state.value.selectedFolderId ?: return
        viewModelScope.launch {
            eventChannel.send(MovePickerEvent.MoveConfirmed(targetId))
        }
    }
}
