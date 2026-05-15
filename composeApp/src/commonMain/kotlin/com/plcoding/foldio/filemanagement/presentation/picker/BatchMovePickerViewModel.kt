package com.plcoding.foldio.filemanagement.presentation.picker

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.core.domain.util.map
import com.plcoding.foldio.core.domain.util.onFailure
import com.plcoding.foldio.core.domain.util.onSuccess
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.presentation.move.FolderNode
import com.plcoding.foldio.filemanagement.presentation.util.toDispatchedUiText
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * UPG-013 — picker VM for batch (multi-item) Move flow.
 *
 * Mirrors `MovePickerViewModel`'s folder-tree loading / toggle / child-load
 * behaviour but is intentionally thinner: the actual `fileRepository.batchMove`
 * call lives on [com.plcoding.foldio.filemanagement.presentation.browser.FileBrowserViewModel.batchMove]
 * (already shipped in UPG-010 E-flow-1). On [BatchMovePickerAction.ConfirmMove]
 * this VM emits [BatchMovePickerEvent.MoveConfirmed], the NavGraph stores
 * `batchMoveTargetParentId` on the FileBrowser back-stack entry's
 * `savedStateHandle`, and the FileBrowser re-dispatches
 * `FileBrowserAction.ConfirmBatchMove(targetParentId)` — keeping the
 * existing snackbar / retry / refresh surface intact.
 *
 * @param itemIds the selected-item IDs from the FileBrowser at the moment
 *   the user tapped Move. Used here only to filter source items out of the
 *   move-target tree (you can't move a folder into itself).
 * @param fileRepository used to list folders for the picker tree (read-only).
 */
class BatchMovePickerViewModel(
    private val itemIds: List<String>,
    private val fileRepository: FileRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(BatchMovePickerState(itemIds = itemIds))
    val state = _state.asStateFlow()

    private val eventChannel = Channel<BatchMovePickerEvent>()
    val events = eventChannel.receiveAsFlow()

    private val excludedIds: Set<String> = itemIds.toSet()
    private var started = false

    /** Called from the screen via `LaunchedEffect(Unit) { viewModel.onStart() }`. */
    fun onStart() {
        if (started) return
        started = true
        loadRootFolders()
    }

    fun onAction(action: BatchMovePickerAction) {
        when (action) {
            is BatchMovePickerAction.ToggleFolder -> toggleFolder(action.folderId)
            is BatchMovePickerAction.SelectFolder -> {
                _state.update { it.copy(selectedFolderId = action.folderId) }
            }
            BatchMovePickerAction.ConfirmMove -> confirmMove()
            BatchMovePickerAction.GoBack -> {
                viewModelScope.launch {
                    eventChannel.send(BatchMovePickerEvent.NavigateBack)
                }
            }
        }
    }

    private fun loadRootFolders() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }

            fileRepository.getItems(parentId = null, cursor = null, limit = 100)
                .onSuccess { paginated ->
                    val folders = paginated.items
                        .filter { it.type == FileType.FOLDER && it.id !in excludedIds }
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
            // Resolve the new tree OUTSIDE the `update { }` lambda — `MutableStateFlow.update`
            // is a non-suspend CAS-retry loop; calling suspend work inside it fires the
            // network request multiple times on contention and doesn't compile.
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
                    .filter { it.type == FileType.FOLDER && it.id !in excludedIds }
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
     * UPG-013-014 — confirms the target and emits [BatchMovePickerEvent.MoveConfirmed].
     *
     * The picker does NOT call `fileRepository.batchMove` directly; the NavGraph
     * translates this event into a `FileBrowserAction.ConfirmBatchMove(targetParentId)`
     * dispatch on pop-back. This means the existing FileBrowserVM error / retry /
     * refresh path (UPG-010-031) handles failure surfaces — there is no risk of
     * the picker swallowing CIRCULAR_MOVE errors silently because the move call
     * is gated by the existing snackbar surface, not by this picker.
     */
    private fun confirmMove() {
        val targetId = _state.value.selectedFolderId ?: return
        if (_state.value.isConfirming) return

        _state.update { it.copy(isConfirming = true, error = null) }
        viewModelScope.launch {
            eventChannel.send(BatchMovePickerEvent.MoveConfirmed(targetParentId = targetId))
            // MAJOR-001 (Phase 6b fix): clear `isConfirming` after the event is
            // emitted. The single-item MovePickerViewModel clears this because it
            // owns the move RPC; the batch picker only emits a confirm event
            // (the FileBrowserVM owns the RPC). Without this reset, if the pop
            // back to FileBrowser is delayed for any reason the "Move here"
            // button stays disabled forever. Clearing here keeps the state
            // consistent — if the picker is reused (no pop) it remains usable.
            _state.update { it.copy(isConfirming = false) }
        }
    }
}
