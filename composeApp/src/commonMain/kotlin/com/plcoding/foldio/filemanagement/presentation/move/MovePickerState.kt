package com.plcoding.foldio.filemanagement.presentation.move

import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.filemanagement.domain.Item

/**
 * UPG-014: state for the single-item Move picker dialog.
 *
 * Re-modelled from the previous "expand-tree" flat-list shape (rootFolders
 * with [FolderNode] children + isExpanded) into a level-by-level drill-down
 * shape that maps directly onto `FoldioFolderPickerDialog`'s
 * `FolderTreeHeader` / `FolderTreeState`. Tapping a row drills INTO that
 * folder; tapping a breadcrumb crumb drills back up; primary "Move" moves
 * the item into the current drill level ([currentParent]).
 *
 * @property itemToMoveId Source item id (carried through for the eventual
 *  PATCH).
 * @property itemToMove Resolved [Item] for [itemToMoveId]. Populated by an
 *  initial repo lookup so we can pass `currentVersionId` to the move PATCH
 *  and so the dialog title can render the filename.
 * @property drillStack Ancestors from root down to (but not including)
 *  [currentParent]. Drives the breadcrumb. Empty list = currently at root.
 * @property currentParent Folder whose children are currently displayed.
 *  `null` = at root (showing top-level folders). Move destination = this
 *  field's id; CTA is disabled when this is `null` (no destination picked).
 * @property entries Children of [currentParent] (folders only, source items
 *  filtered out to prevent circular moves). Loaded by [MovePickerViewModel]
 *  on every drill / root-load.
 * @property isLoading True while [entries] is being fetched.
 * @property isConfirming True while the move PATCH is in flight. Keeps the
 *  CTA disabled without closing the dialog.
 * @property error Inline-banner error (currently surfaced via inline state
 *  only — the dialog atom's Invalid state is reserved for circular-move
 *  warnings).
 */
data class MovePickerState(
    val itemToMoveId: String,
    val itemToMove: Item? = null,
    val drillStack: List<Item> = emptyList(),
    val currentParent: Item? = null,
    val entries: List<Item> = emptyList(),
    val isLoading: Boolean = false,
    val isConfirming: Boolean = false,
    /** #295: offline → Move + Create-folder CTAs disabled (writes blocked offline). */
    val isOffline: Boolean = false,
    val error: UiText? = null,
    // #287: in-picker "New folder" creation dialog.
    val showCreateFolderDialog: Boolean = false,
    val isCreatingFolder: Boolean = false,
    val createFolderError: UiText? = null,
    /**
     * Non-null when the move hit a `409 FILE_DUPLICATE_NAME` (an item of the
     * same name already exists in the target) — holds that name and drives the
     * "Keep both / Cancel" dialog. Keep both retries the move under a free
     * `name (n)`; Cancel clears this and leaves the picker open.
     */
    val duplicateName: String? = null,
)

// UPG-014: legacy `FolderNode` (expand-tree node) removed — the picker is
// now a drill-down dialog hosted via `FoldioFolderPickerDialog` and operates
// on flat `Item` lists per level instead of nested trees.
