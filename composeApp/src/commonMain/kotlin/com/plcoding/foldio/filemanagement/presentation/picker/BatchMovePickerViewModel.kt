package com.plcoding.foldio.filemanagement.presentation.picker

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.domain.util.onFailure
import com.plcoding.foldio.core.domain.util.onSuccess
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.presentation.util.toDispatchedUiText
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * UPG-014 — batch (multi-item) Move picker, dialog-hosted.
 *
 * Re-modelled from the previous full-screen expand-tree variant into a
 * drill-down picker matching `FoldioFolderPickerDialog` (Figma 2019:13338).
 * Behavioural contract is unchanged: the picker does NOT perform the batch
 * RPC itself — on [BatchMovePickerAction.ConfirmMove] it emits
 * [BatchMovePickerEvent.MoveConfirmed] carrying the current drill level's
 * id, and the host re-dispatches `FileBrowserAction.ConfirmBatchMove` so
 * the existing FileBrowserViewModel.batchMove path stays single-source-of-
 * truth (UPG-010-031).
 *
 * Constructor signature is unchanged from UPG-013 — what changes is the
 * state-shape and the action surface.
 */
class BatchMovePickerViewModel(
    private val itemIds: List<String>,
    private val fileRepository: FileRepository,
    private val networkObserver: NetworkObserver,
) : ViewModel() {

    private val _state = MutableStateFlow(BatchMovePickerState(itemIds = itemIds))
    val state = _state.asStateFlow()

    private val eventChannel = Channel<BatchMovePickerEvent>()
    val events = eventChannel.receiveAsFlow()

    private val excludedIds: Set<String> = itemIds.toSet()
    private var started = false

    fun onStart() {
        if (started) return
        started = true
        // #295: mirror connectivity so the host disables the Move CTA offline.
        networkObserver.isConnected
            .onEach { connected -> _state.update { it.copy(isOffline = !connected) } }
            .launchIn(viewModelScope)
        loadEntries(parent = null)
    }

    fun onAction(action: BatchMovePickerAction) {
        when (action) {
            is BatchMovePickerAction.DrillInto -> drillInto(action.folderId)
            is BatchMovePickerAction.DrillUp -> drillUp(action.crumbIndex)
            BatchMovePickerAction.ConfirmMove -> confirmMove()
            BatchMovePickerAction.Cancel -> {
                viewModelScope.launch {
                    eventChannel.send(BatchMovePickerEvent.Cancelled)
                }
            }
        }
    }

    private fun loadEntries(parent: Item?) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }

            fileRepository.getItems(parentId = parent?.id, cursor = null, limit = 100)
                .onSuccess { paginated ->
                    val folders = paginated.items
                        .filter { it.type == FileType.FOLDER && it.id !in excludedIds }
                    _state.update {
                        it.copy(
                            currentParent = parent,
                            entries = folders,
                            isLoading = false,
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            isLoading = false,
                            error = error.toDispatchedUiText(),
                        )
                    }
                }
        }
    }

    private fun drillInto(folderId: String) {
        val target = _state.value.entries.firstOrNull { it.id == folderId } ?: return
        val newStack = _state.value.currentParent
            ?.let { _state.value.drillStack + it }
            ?: _state.value.drillStack
        _state.update { it.copy(drillStack = newStack) }
        loadEntries(parent = target)
    }

    private fun drillUp(crumbIndex: Int) {
        val current = _state.value
        if (crumbIndex == 0) {
            _state.update { it.copy(drillStack = emptyList()) }
            loadEntries(parent = null)
            return
        }
        val stackIdx = crumbIndex - 1
        if (stackIdx !in current.drillStack.indices) return
        val newParent = current.drillStack[stackIdx]
        val newStack = current.drillStack.take(stackIdx)
        _state.update { it.copy(drillStack = newStack) }
        loadEntries(parent = newParent)
    }

    /**
     * Emits [BatchMovePickerEvent.MoveConfirmed] with the current drill
     * level's id (or null if at root — batchMove accepts root targets).
     * Clears `isConfirming` immediately after emit so the picker is reusable
     * if for any reason the host dismiss is delayed.
     */
    private fun confirmMove() {
        if (_state.value.isConfirming || _state.value.isOffline) return
        val targetId = _state.value.currentParent?.id // null = root

        _state.update { it.copy(isConfirming = true, error = null) }
        viewModelScope.launch {
            eventChannel.send(BatchMovePickerEvent.MoveConfirmed(targetParentId = targetId))
            _state.update { it.copy(isConfirming = false) }
        }
    }
}
