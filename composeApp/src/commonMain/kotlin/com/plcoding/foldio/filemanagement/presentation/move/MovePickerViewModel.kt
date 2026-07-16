package com.plcoding.foldio.filemanagement.presentation.move

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.domain.util.onFailure
import com.plcoding.foldio.core.domain.util.onSuccess
import com.plcoding.foldio.filemanagement.domain.FileManagementError
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.presentation.browser.nextAvailableName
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
 * UPG-014 — single-item Move picker (dialog-hosted).
 *
 * Re-modelled from the previous full-screen expand-tree picker to a drill-
 * down picker matching the `FoldioFolderPickerDialog` DS atom (Figma
 * 2019:13338). The flow is:
 *
 *  1. Open dialog at root: VM loads top-level folders.
 *  2. User taps a folder row → drill into it (load its children, push it
 *     on the drill stack, update [MovePickerState.currentParent]).
 *  3. User taps a breadcrumb crumb → drill back up to that ancestor.
 *  4. User taps "Move" → PATCH `moveItem` with the current drill level as
 *     target. The picker stays open on failure so the user can pick a
 *     different target.
 *
 * The VM constructor is unchanged from UPG-013 (itemId + FileRepository) —
 * what changes is the internal state-shape and the action surface.
 */
class MovePickerViewModel(
    private val itemId: String,
    private val fileRepository: FileRepository,
    private val networkObserver: NetworkObserver,
) : ViewModel() {

    private val _state = MutableStateFlow(MovePickerState(itemToMoveId = itemId))
    val state = _state.asStateFlow()

    private val eventChannel = Channel<MovePickerEvent>()
    val events = eventChannel.receiveAsFlow()

    private var started = false

    /**
     * Called from the host composable via `LaunchedEffect(Unit) { vm.onStart() }`.
     * Loads the source item (for currentVersionId on PATCH) and the root
     * folder entries.
     */
    fun onStart() {
        if (started) return
        started = true
        // #295: mirror connectivity into state so the host can proactively
        // disable the Move / Create-folder CTAs offline (writes are blocked
        // offline app-wide) instead of letting the PATCH/POST fail.
        networkObserver.isConnected
            .onEach { connected -> _state.update { it.copy(isOffline = !connected) } }
            .launchIn(viewModelScope)
        loadItemToMove()
        loadEntries(parent = null)
    }

    fun onAction(action: MovePickerAction) {
        when (action) {
            is MovePickerAction.DrillInto -> drillInto(action.folderId)
            is MovePickerAction.DrillUp -> drillUp(action.crumbIndex)
            MovePickerAction.ConfirmMove -> confirmMove()
            MovePickerAction.ShowCreateFolder ->
                _state.update { it.copy(showCreateFolderDialog = true, createFolderError = null) }
            is MovePickerAction.SubmitCreateFolder -> createFolder(action.name)
            MovePickerAction.DismissCreateFolder ->
                _state.update { it.copy(showCreateFolderDialog = false, createFolderError = null) }
            MovePickerAction.Cancel -> {
                viewModelScope.launch { eventChannel.send(MovePickerEvent.Cancelled) }
            }
            MovePickerAction.ConfirmKeepBoth -> keepBoth()
            MovePickerAction.DismissDuplicate ->
                _state.update { it.copy(duplicateName = null) }
        }
    }

    private fun loadItemToMove() {
        viewModelScope.launch {
            fileRepository.getItem(itemId).onSuccess { item ->
                _state.update { it.copy(itemToMove = item) }
            }
        }
    }

    /**
     * Loads folder children of [parent] (null = root) and replaces the
     * picker's current-level data. Source item is filtered out so it can't
     * be selected as its own destination.
     */
    private fun loadEntries(parent: Item?) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }

            fileRepository.getItems(parentId = parent?.id, cursor = null, limit = 100)
                .onSuccess { paginated ->
                    val folders = paginated.items
                        .filter { it.type == FileType.FOLDER && it.id != itemId }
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
        // Crumb 0 = root. Crumb N (N >= 1) = drillStack[N-1] becomes new
        // currentParent and stack truncates to drillStack[0..N-2].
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
     * #287: create a folder at the current drill level ([currentParent], null =
     * root). On success closes the input dialog and reloads the level so the new
     * folder appears; on failure keeps the dialog open with an inline error.
     */
    private fun createFolder(rawName: String) {
        val name = rawName.trim()
        if (name.isBlank() || _state.value.isCreatingFolder || _state.value.isOffline) return
        viewModelScope.launch {
            _state.update { it.copy(isCreatingFolder = true, createFolderError = null) }
            fileRepository.createFolder(name = name, parentId = _state.value.currentParent?.id)
                .onSuccess {
                    _state.update {
                        it.copy(isCreatingFolder = false, showCreateFolderDialog = false)
                    }
                    loadEntries(parent = _state.value.currentParent)
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(isCreatingFolder = false, createFolderError = error.toDispatchedUiText())
                    }
                }
        }
    }

    /**
     * AC-002-094: performs the move PATCH directly. On CIRCULAR_MOVE /
     * VERSION_CONFLICT / any other failure, sets `state.error` and stays
     * open so the user can pick a different target.
     */
    private fun confirmMove() {
        val target = _state.value.currentParent ?: return
        val item = _state.value.itemToMove ?: return
        if (_state.value.isConfirming || _state.value.isOffline) return

        viewModelScope.launch {
            _state.update { it.copy(isConfirming = true, error = null) }

            fileRepository.moveItem(
                id = item.id,
                targetParentId = target.id,
                baseVersionId = item.currentVersionId,
            )
                .onSuccess {
                    _state.update { it.copy(isConfirming = false) }
                    eventChannel.send(MovePickerEvent.MoveSucceeded(folderName = target.name))
                }
                .onFailure { error ->
                    // Server-authoritative name collision in the target folder —
                    // offer Keep both / Cancel instead of a generic error. The
                    // colliding name IS the moved item's own name.
                    if (error is FileManagementError.DuplicateName) {
                        _state.update { it.copy(isConfirming = false, duplicateName = item.name) }
                    } else {
                        _state.update {
                            it.copy(isConfirming = false, error = error.toDispatchedUiText())
                        }
                    }
                }
        }
    }

    /**
     * "Keep both" on a move name collision: move the item into the target under
     * the next free `name (n)`. The candidate is computed from the target's
     * cached children seeded with the colliding name (the server already told us
     * it collides), so it always differs; the server stays the authoritative
     * guard — a still-colliding guess just re-opens the dialog.
     */
    private fun keepBoth() {
        val target = _state.value.currentParent ?: return
        val item = _state.value.itemToMove ?: return
        if (_state.value.isConfirming) return

        viewModelScope.launch {
            _state.update { it.copy(isConfirming = true, duplicateName = null, error = null) }

            val existingNames = fileRepository.getCachedChildren(target.id)
                .map { it.name }
                .toSet() + item.name
            val newName = nextAvailableName(item.name, existingNames)

            fileRepository.moveItemRenamed(
                id = item.id,
                targetParentId = target.id,
                newName = newName,
                baseVersionId = item.currentVersionId,
            )
                .onSuccess {
                    _state.update { it.copy(isConfirming = false) }
                    eventChannel.send(MovePickerEvent.MoveSucceeded(folderName = target.name))
                }
                .onFailure { error ->
                    if (error is FileManagementError.DuplicateName) {
                        // The guessed name still collided (stale cache) — re-prompt.
                        _state.update { it.copy(isConfirming = false, duplicateName = item.name) }
                    } else {
                        _state.update {
                            it.copy(isConfirming = false, error = error.toDispatchedUiText())
                        }
                    }
                }
        }
    }
}
