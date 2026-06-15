package com.plcoding.foldio.filemanagement.presentation.browser

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plcoding.foldio.core.designsystem.components.BreadcrumbItem
import com.plcoding.foldio.core.designsystem.components.FolderEntry
import com.plcoding.foldio.core.designsystem.components.FolderPickerMode
import com.plcoding.foldio.core.designsystem.components.FolderPickerState
import com.plcoding.foldio.core.designsystem.components.FolderTreeHeader
import com.plcoding.foldio.core.designsystem.components.FolderTreeState
import com.plcoding.foldio.core.designsystem.components.FoldioFolderPickerDialog
import com.plcoding.foldio.core.presentation.util.ObserveAsEvents
import com.plcoding.foldio.filemanagement.presentation.picker.BatchMovePickerAction
import com.plcoding.foldio.filemanagement.presentation.picker.BatchMovePickerEvent
import com.plcoding.foldio.filemanagement.presentation.picker.BatchMovePickerViewModel
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.move_picker_offline_hint
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * UPG-014 — hosts the batch (multi-item) Move picker dialog driven by
 * [BatchMovePickerViewModel]. Wraps the VM in a `key()` scope keyed on the
 * payload so the dialog gets a fresh VM per invocation.
 *
 * Maps VM state to the `FoldioFolderPickerDialog` DS atom contract and
 * translates dialog callbacks into picker [BatchMovePickerAction]s. On
 * [BatchMovePickerEvent.MoveConfirmed] dispatches
 * [FileBrowserAction.ConfirmBatchMove] to the surrounding FileBrowser VM,
 * which clears the picker payload + runs the batchMove RPC + surfaces the
 * existing UPG-010 retry / success snackbar. On
 * [BatchMovePickerEvent.Cancelled] dispatches
 * [FileBrowserAction.DismissBatchMovePicker] — selection is preserved.
 */
@Composable
fun BatchMovePickerDialogHost(
    itemIds: List<String>,
    onAction: (FileBrowserAction) -> Unit,
) {
    // joinToString keys the VM on the payload identity. Same itemIds = same
    // VM instance across recompositions; a new selection re-keys.
    val key = itemIds.joinToString(",")
    key(key) {
        val viewModel = koinViewModel<BatchMovePickerViewModel>(
            parameters = { parametersOf(itemIds) },
        )
        val state by viewModel.state.collectAsStateWithLifecycle()

        LaunchedEffect(Unit) { viewModel.onStart() }

        ObserveAsEvents(viewModel.events) { event ->
            when (event) {
                is BatchMovePickerEvent.MoveConfirmed -> {
                    onAction(
                        FileBrowserAction.ConfirmBatchMove(targetParentId = event.targetParentId),
                    )
                }
                BatchMovePickerEvent.Cancelled -> {
                    onAction(FileBrowserAction.DismissBatchMovePicker)
                }
            }
        }

        val mode = FolderPickerMode.Move(itemCount = itemIds.size)
        val treeHeader: FolderTreeHeader =
            if (state.drillStack.isEmpty() && state.currentParent == null) {
                FolderTreeHeader.Root
            } else {
                val crumbs = buildList {
                    add(BreadcrumbItem(id = null, name = "Root"))
                    state.drillStack.forEach { add(BreadcrumbItem(id = it.id, name = it.name)) }
                    state.currentParent?.let { add(BreadcrumbItem(id = it.id, name = it.name)) }
                }
                FolderTreeHeader.Nested(crumbs = crumbs)
            }
        val treeState: FolderTreeState = when {
            state.isLoading -> FolderTreeState.Loading
            state.entries.isEmpty() -> FolderTreeState.Empty
            else -> FolderTreeState.Loaded(
                entries = state.entries.map { FolderEntry(id = it.id, name = it.name) },
            )
        }
        val pickerState: FolderPickerState = when {
            // #295: offline → explain why the CTA is disabled (writes blocked).
            state.isOffline -> FolderPickerState.Invalid(
                stringResource(Res.string.move_picker_offline_hint),
            )
            state.isLoading -> FolderPickerState.Loading
            else -> FolderPickerState.Default
        }
        // Batch picker allows root as a destination — `batchMove(null)` is a
        // legal RPC. CTA is enabled as long as the entries are loaded — and not
        // offline (#295).
        val primaryEnabled = !state.isLoading && !state.isConfirming && !state.isOffline

        FoldioFolderPickerDialog(
            mode = mode,
            state = pickerState,
            treeHeader = treeHeader,
            treeState = treeState,
            onFolderClick = { folderId ->
                viewModel.onAction(BatchMovePickerAction.DrillInto(folderId))
            },
            onBreadcrumbCrumbClick = { crumbIndex ->
                viewModel.onAction(BatchMovePickerAction.DrillUp(crumbIndex))
            },
            onCreateFolder = {
                // Out of scope for UPG-014 — see MovePickerDialogHost.
            },
            onPrimaryAction = {
                viewModel.onAction(BatchMovePickerAction.ConfirmMove)
            },
            onUploadToRoot = {
                // Move mode never invokes this.
            },
            onCancel = {
                viewModel.onAction(BatchMovePickerAction.Cancel)
            },
            primaryEnabledOverride = primaryEnabled,
        )
    }
}
