package com.plcoding.foldio.filemanagement.presentation.browser

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.geometry.Offset
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import com.plcoding.foldio.filemanagement.domain.Item
import kotlinx.coroutines.flow.Flow

/**
 * Adaptive wrapper for the File Browser. #148: single-pane on every size —
 * the tablet two-pane folder-tree rail was dropped; the browser shows the same
 * mixed folders+files list everywhere, just with more columns on wider screens
 * (handled inside [FileBrowserScreen]). The folder tree now lives only in the
 * Move picker.
 *
 * Owns the OS back gesture (walk the folder stack / exit selection before the
 * nav graph pops) and hosts the drag chip at the root Box so its coordinate
 * space matches the window-root pointer offsets the rows publish.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun FileBrowserAdaptiveContainer(
    state: FileBrowserState,
    pagedItems: Flow<PagingData<Item>>,
    refreshSignal: Flow<Unit>,
    onAction: (FileBrowserAction) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState? = null,
) {
    val backHandlerEnabled = state.isSelectionMode ||
        state.folderStack.isNotEmpty() ||
        state.currentFolder != null
    BackHandler(enabled = backHandlerEnabled) {
        when {
            state.isSelectionMode -> onAction(FileBrowserAction.ExitSelectionMode)
            else -> onAction(FileBrowserAction.NavigateUp)
        }
    }

    var dragChipOffset by remember { mutableStateOf(Offset.Zero) }
    // Independent snapshot over the same `.cachedIn` paging cache, used only by
    // the drag overlay to resolve the dragged item's name.
    val itemsForOverlay = pagedItems.collectAsLazyPagingItems()

    Box(modifier = modifier.fillMaxSize()) {
        FileBrowserScreen(
            state = state,
            pagedItems = pagedItems,
            refreshSignal = refreshSignal,
            onAction = onAction,
            snackbarHostState = snackbarHostState,
            onChipOffsetChange = { dragChipOffset = it },
            breadcrumbExpandable = true,
        )
        DragOverlay(
            dragState = state.dragState,
            chipOffset = dragChipOffset,
            items = itemsForOverlay,
        )
    }
}
