package com.plcoding.foldio.filemanagement.presentation.move

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.components.FoldioLoadingIndicator
import com.plcoding.foldio.core.designsystem.components.FoldioPrimaryButton
import com.plcoding.foldio.core.designsystem.components.FoldioScaffold
import com.plcoding.foldio.core.designsystem.components.HorizontalSpacer
import com.plcoding.foldio.core.designsystem.components.VerticalSpacer
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.move_picker_current_location
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MovePickerScreen(
    state: MovePickerState,
    onAction: (MovePickerAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    FoldioScaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Move to",
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { onAction(MovePickerAction.GoBack) }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Default.ArrowBack,
                            contentDescription = "Go back",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (state.isLoading) {
                FoldioLoadingIndicator(modifier = Modifier.weight(1f))
            } else {
                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(
                        items = flattenNodes(state.rootFolders),
                        key = { it.item.id },
                    ) { node ->
                        FolderRow(
                            node = node,
                            isSelected = node.item.id == state.selectedFolderId,
                            // AC-002-034: mark the item's current parent so the user
                            // doesn't "move to" where it already lives.
                            isCurrentLocation = node.item.id == state.itemToMove?.parentId,
                            onToggle = { onAction(MovePickerAction.ToggleFolder(node.item.id)) },
                            onSelect = { onAction(MovePickerAction.SelectFolder(node.item.id)) },
                        )
                    }
                }
            }

            state.error?.let { error ->
                // Inline error banner (AC-002-094) — stays visible alongside the
                // folder tree so the user can pick a different target without
                // losing the picker. Cleared on the next Confirm attempt.
                Text(
                    text = error.asString(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }

            FoldioPrimaryButton(
                text = "Move here",
                onClick = { onAction(MovePickerAction.ConfirmMove) },
                enabled = state.selectedFolderId != null &&
                    state.itemToMove != null &&
                    !state.isConfirming,
                isLoading = state.isConfirming,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            )
        }
    }
}

@Composable
private fun FolderRow(
    node: FolderNode,
    isSelected: Boolean,
    isCurrentLocation: Boolean,
    onToggle: () -> Unit,
    onSelect: () -> Unit,
) {
    val backgroundColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val textColor = if (isSelected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(backgroundColor)
            .clickable(onClick = onSelect)
            .padding(start = (16 + node.depth * 24).dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Default.Folder,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
        HorizontalSpacer(width = 12.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = node.item.name,
                style = MaterialTheme.typography.titleSmall,
                color = textColor,
            )
            if (isCurrentLocation) {
                // AC-002-034: subtitle label so the user can see which folder
                // the item is currently in. Uses `labelSmall` + `onSurfaceVariant`
                // for muted distinction from the selected-highlight state.
                Text(
                    text = stringResource(Res.string.move_picker_current_location),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        IconButton(onClick = onToggle) {
            Icon(
                imageVector = if (node.isExpanded) {
                    Icons.Default.KeyboardArrowDown
                } else {
                    Icons.Default.ChevronRight
                },
                contentDescription = if (node.isExpanded) "Collapse" else "Expand",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun flattenNodes(nodes: List<FolderNode>): List<FolderNode> {
    val result = mutableListOf<FolderNode>()
    for (node in nodes) {
        result.add(node)
        if (node.isExpanded) {
            result.addAll(flattenNodes(node.children))
        }
    }
    return result
}
