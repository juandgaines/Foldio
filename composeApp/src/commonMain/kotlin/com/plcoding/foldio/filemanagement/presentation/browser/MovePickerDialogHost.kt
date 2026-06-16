package com.plcoding.foldio.filemanagement.presentation.browser

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plcoding.foldio.core.designsystem.components.BreadcrumbItem
import com.plcoding.foldio.core.designsystem.components.FolderEntry
import com.plcoding.foldio.core.designsystem.components.FolderPickerMode
import com.plcoding.foldio.core.designsystem.components.FolderPickerState
import com.plcoding.foldio.core.designsystem.components.FolderTreeHeader
import com.plcoding.foldio.core.designsystem.components.FolderTreeState
import com.plcoding.foldio.core.designsystem.components.FoldioDialog
import com.plcoding.foldio.core.designsystem.components.FoldioFolderPickerDialog
import com.plcoding.foldio.core.designsystem.components.FoldioTextField
import com.plcoding.foldio.core.presentation.util.ObserveAsEvents
import com.plcoding.foldio.filemanagement.presentation.move.MovePickerAction
import com.plcoding.foldio.filemanagement.presentation.move.MovePickerEvent
import com.plcoding.foldio.filemanagement.presentation.move.MovePickerViewModel
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.cancel_button
import foldio.composeapp.generated.resources.create_button
import foldio.composeapp.generated.resources.folder_name_label
import foldio.composeapp.generated.resources.folder_name_placeholder
import foldio.composeapp.generated.resources.move_duplicate_body
import foldio.composeapp.generated.resources.move_duplicate_keep_both
import foldio.composeapp.generated.resources.move_duplicate_title
import foldio.composeapp.generated.resources.move_picker_offline_hint
import foldio.composeapp.generated.resources.new_folder_title
import org.jetbrains.compose.resources.stringResource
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
    // Thin FileBrowser adapter over the generic host. The picker's VM performs
    // the move itself and emits MoveSucceeded; FileBrowser only dismisses +
    // refreshes via its action contract.
    ItemMovePickerHost(
        itemId = itemId,
        onMoved = { folderName ->
            onAction(FileBrowserAction.OnMovePickerSucceeded(folderName))
        },
        onDismiss = { onAction(FileBrowserAction.DismissMovePicker) },
    )
}

/**
 * Generic single-item Move picker host, reusable by any feature (Files, Home,
 * Recents). The internal [MovePickerViewModel] is feature-agnostic — it does the
 * actual `fileRepository.moveItem` PATCH and emits [MovePickerEvent.MoveSucceeded]
 * — so callers only react to "moved" / "dismissed" via plain lambdas instead of
 * a FileBrowser-specific action type.
 */
@Composable
fun ItemMovePickerHost(
    itemId: String,
    onMoved: (folderName: String) -> Unit,
    onDismiss: () -> Unit,
) {
    key(itemId) {
        val viewModel = koinViewModel<MovePickerViewModel>(
            parameters = { parametersOf(itemId) },
        )
        val state by viewModel.state.collectAsStateWithLifecycle()

        LaunchedEffect(Unit) { viewModel.onStart() }

        ObserveAsEvents(viewModel.events) { event ->
            when (event) {
                is MovePickerEvent.MoveSucceeded -> {
                    onMoved(event.folderName)
                }
                MovePickerEvent.Cancelled -> {
                    onDismiss()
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
            // #295: offline → explain why the CTA is disabled (writes blocked).
            state.isOffline -> FolderPickerState.Invalid(
                stringResource(Res.string.move_picker_offline_hint),
            )
            state.isLoading -> FolderPickerState.Loading
            else -> FolderPickerState.Default
        }
        // Single-item picker requires a drilled-in destination (moveItem
        // takes a non-null targetParentId). Disable the CTA at root level —
        // and when offline (#295).
        val primaryEnabled = state.currentParent != null && !state.isConfirming && !state.isOffline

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
                viewModel.onAction(MovePickerAction.ShowCreateFolder)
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

        // #287: in-picker "New folder" creation. Rendered above the picker so
        // the user can add a destination folder without leaving the dialog.
        if (state.showCreateFolderDialog) {
            MoveCreateFolderDialog(
                isLoading = state.isCreatingFolder,
                isOffline = state.isOffline,
                error = state.createFolderError?.asString(),
                onConfirm = { name -> viewModel.onAction(MovePickerAction.SubmitCreateFolder(name)) },
                onCancel = { viewModel.onAction(MovePickerAction.DismissCreateFolder) },
            )
        }

        // Move name-collision (409 FILE_DUPLICATE_NAME): Keep both / Cancel.
        state.duplicateName?.let { collidingName ->
            FoldioDialog(
                title = stringResource(Res.string.move_duplicate_title),
                body = stringResource(Res.string.move_duplicate_body, collidingName),
                confirmText = stringResource(Res.string.move_duplicate_keep_both),
                cancelText = stringResource(Res.string.cancel_button),
                onConfirm = { viewModel.onAction(MovePickerAction.ConfirmKeepBoth) },
                onCancel = { viewModel.onAction(MovePickerAction.DismissDuplicate) },
            )
        }
    }
}

/** #287: "New folder" name-input dialog for the Move picker. */
@Composable
private fun MoveCreateFolderDialog(
    isLoading: Boolean,
    isOffline: Boolean,
    error: String?,
    onConfirm: (String) -> Unit,
    onCancel: () -> Unit,
) {
    var folderName by rememberSaveable { mutableStateOf("") }
    FoldioDialog(
        title = stringResource(Res.string.new_folder_title),
        confirmText = stringResource(Res.string.create_button),
        cancelText = stringResource(Res.string.cancel_button),
        onConfirm = { onConfirm(folderName) },
        onCancel = onCancel,
        isConfirmLoading = isLoading,
        // #295: can't create folders offline (write blocked).
        isConfirmEnabled = folderName.isNotBlank() && !isLoading && !isOffline,
        content = {
            FoldioTextField(
                value = folderName,
                onValueChange = { folderName = it },
                label = stringResource(Res.string.folder_name_label),
                placeholder = stringResource(Res.string.folder_name_placeholder),
                error = error,
            )
        },
    )
}
