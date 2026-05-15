package com.plcoding.foldio.filemanagement.presentation.picker

import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.filemanagement.presentation.move.FolderNode

/**
 * UPG-013 — state for [BatchMovePickerScreen].
 *
 * Mirrors `MovePickerState` but stores the full list of [itemIds] being
 * moved instead of a single `itemToMove` (used only to filter the
 * source items out of the target tree — circular-move prevention).
 *
 * Note: [BatchMovePickerState] does NOT carry a `showCurrentLocation`
 * concept (UPG-013-016) — items in a batch may have different parents,
 * so the "Current location" subtitle is meaningless and is suppressed.
 *
 * @property itemIds source-item IDs the picker is moving — used to filter
 *  these IDs out of the folder tree so the user can't move items into
 *  themselves.
 * @property rootFolders top-level folder nodes available as move targets.
 * @property isLoading folder tree fetch in flight.
 * @property error inline-banner error (UiText so it resolves at draw time).
 * @property selectedFolderId currently-selected target folder, or null.
 * @property isConfirming kept for API parity with [MovePickerState] —
 *  the batch picker does NOT perform the move call itself so this flag
 *  is only briefly true between Confirm tap + event-emit + pop-back. It
 *  prevents double-tap navigation.
 */
data class BatchMovePickerState(
    val itemIds: List<String> = emptyList(),
    val rootFolders: List<FolderNode> = emptyList(),
    val isLoading: Boolean = false,
    val isConfirming: Boolean = false,
    val error: UiText? = null,
    val selectedFolderId: String? = null,
)
