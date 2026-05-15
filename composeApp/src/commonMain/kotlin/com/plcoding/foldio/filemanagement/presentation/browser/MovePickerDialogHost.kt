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
import com.plcoding.foldio.filemanagement.presentation.move.MovePickerAction
import com.plcoding.foldio.filemanagement.presentation.move.MovePickerEvent
import com.plcoding.foldio.filemanagement.presentation.move.MovePickerViewModel
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * UPG-014 — hosts the single-item Move picker dialog driven by
 * [MovePickerViewModel]. Wraps the VM inside a `key()` scope so the dialog
 * is given a fresh VM instance for each invocation (the picker carries
 * per-invocation state — drill stack, source item id).
 *
 * Maps VM state to the `FoldioFolderPickerDialog` DS atom contract
 * (FolderTreeHeader / FolderTreeState / FolderPickerState) and translates
 * dialog callbacks into picker [MovePickerAction]s. On
 * [MovePickerEvent.MoveSucceeded] dispatches
 * [FileBrowserAction.OnMovePickerSucceeded] to the surrounding FileBrowser
 * VM, which dismisses the dialog + triggers Refresh.
 */
@Composable
fun MovePickerDialogHost(
    itemId: String,
    onAction: (FileBrowserAction) -> Unit,
) {
    key(itemId) {
        val viewModel = koinViewModel<MovePickerViewModel>(
            parameters = { parametersOf(itemId) },
        )
        val state by viewModel.state.collectAsStateWithLifecycle()

        LaunchedEffect(Unit) { viewModel.onStart() }

        ObserveAsEvents(viewModel.events) { event ->
            when (event) {
                MovePickerEvent.MoveSucceeded -> {
                    onAction(FileBrowserAction.OnMovePickerSucceeded)
                }
                MovePickerEvent.Cancelled -> {
                    onAction(FileBrowserAction.DismissMovePicker)
                }
                is MovePickerEvent.ShowError -> {
                    // Inline-banner only; picker stays open. Future: surface
                    // through state.error once the DS atom exposes a banner
                    // slot. For now the in-VM `state.error` already drives
                    // any user-visible recovery cue.
                }
            }
        }

        val mode = FolderPickerMode.Move(
            itemCount = 1,
            singleItemName = state.itemToMove?.name,
        )
        val treeHeader: FolderTreeHeader = if (state.drillStack.isEmpty() && state.currentParent == null) {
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
                entries = state.entries.map { item ->
                    FolderEntry(id = item.id, name = item.name)
                },
            )
        }
        val pickerState: FolderPickerState = when {
            state.isLoading -> FolderPickerState.Loading
            else -> FolderPickerState.Default
        }
        // Single-item picker requires a drilled-in destination (moveItem
        // takes a non-null targetParentId). Disable the CTA at root level.
        val primaryEnabled = state.currentParent != null && !state.isConfirming

        FoldioFolderPickerDialog(
            mode = mode,
            state = pickerState,
            treeHeader = treeHeader,
            treeState = treeState,
            onFolderClick = { folderId ->
                viewModel.onAction(MovePickerAction.DrillInto(folderId))
            },
            onBreadcrumbCrumbClick = { crumbIndex ->
                viewModel.onAction(MovePickerAction.DrillUp(crumbIndex))
            },
            onCreateFolder = {
                // UPG-014: "Create folder here" inside the picker dialog is
                // out of scope. The icon-button stays visible per the DS
                // contract but is a no-op for the migration; tracked as
                // follow-up if needed.
            },
            onPrimaryAction = {
                viewModel.onAction(MovePickerAction.ConfirmMove)
            },
            onUploadToRoot = {
                // Move mode never invokes this — atom contract.
            },
            onCancel = {
                viewModel.onAction(MovePickerAction.Cancel)
            },
            primaryEnabledOverride = primaryEnabled,
        )
    }
}
