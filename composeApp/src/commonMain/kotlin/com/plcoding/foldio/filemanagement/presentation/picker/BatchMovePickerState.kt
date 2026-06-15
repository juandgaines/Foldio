package com.plcoding.foldio.filemanagement.presentation.picker

import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.filemanagement.domain.Item

/**
 * UPG-014: state for the batch (multi-item) Move picker dialog.
 *
 * Re-modelled to a drill-down shape matching `FoldioFolderPickerDialog`.
 * The picker is a thin target-selection UI: on confirm it emits
 * [BatchMovePickerEvent.MoveConfirmed], leaving the actual `batchMove`
 * RPC to `FileBrowserViewModel.batchMove` (single source of truth for the
 * batch RPC + retry + refresh surface — UPG-010-031).
 *
 * @property itemIds Source-item IDs the picker is moving. Used to filter
 *  these IDs out of the folder tree so the user can't pick a source folder
 *  as a destination (circular-move prevention).
 * @property drillStack Ancestors from root down to (but not including)
 *  [currentParent]. Drives the breadcrumb. Empty = at root.
 * @property currentParent Folder whose children are currently displayed.
 *  `null` = at root. Batch picker DOES allow root as a target (batchMove
 *  accepts a nullable parent id), so the CTA is enabled at root once
 *  loading finishes.
 * @property entries Folder children of [currentParent], filtered against
 *  [itemIds] to prevent self-into-self moves.
 * @property isLoading Folder-tree fetch in flight.
 * @property error Inline-banner error (UiText so it resolves at draw time).
 * @property isConfirming Brief between Confirm tap + event-emit. Prevents
 *  double-tap navigation. The picker does NOT perform the move RPC itself.
 */
data class BatchMovePickerState(
    val itemIds: List<String> = emptyList(),
    val drillStack: List<Item> = emptyList(),
    val currentParent: Item? = null,
    val entries: List<Item> = emptyList(),
    val isLoading: Boolean = false,
    val isConfirming: Boolean = false,
    /** #295: offline → the Move CTA is disabled (writes blocked offline). */
    val isOffline: Boolean = false,
    val error: UiText? = null,
)
