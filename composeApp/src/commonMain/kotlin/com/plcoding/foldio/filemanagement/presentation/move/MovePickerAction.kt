package com.plcoding.foldio.filemanagement.presentation.move

/**
 * UPG-014: actions for the single-item Move picker dialog.
 *
 * Re-modelled for the drill-down dialog: instead of the flat ToggleFolder /
 * SelectFolder pair (expand-tree model), the actions are now drill-in,
 * drill-up (via breadcrumb), and confirm. The picker's primary CTA always
 * targets the current drill level — there is no separate "selected folder"
 * concept.
 */
sealed interface MovePickerAction {
    /** Drill into [folderId]: load its children and push it onto the drill stack. */
    data class DrillInto(val folderId: String) : MovePickerAction

    /**
     * Drill back up via a breadcrumb crumb tap. [crumbIndex] is the index in
     * the breadcrumb path the user tapped; 0 = root.
     */
    data class DrillUp(val crumbIndex: Int) : MovePickerAction

    /** Confirm the move into the current drill level ([MovePickerState.currentParent]). */
    data object ConfirmMove : MovePickerAction

    /** #287: open the "New folder" input dialog to create a folder at the current level. */
    data object ShowCreateFolder : MovePickerAction

    /** #287: submit the new-folder name; creates it under [MovePickerState.currentParent]. */
    data class SubmitCreateFolder(val name: String) : MovePickerAction

    /** #287: dismiss the "New folder" input dialog without creating. */
    data object DismissCreateFolder : MovePickerAction

    /** Dismiss the picker without confirming (cancel button, outside tap, system back). */
    data object Cancel : MovePickerAction

    /** Keep both on a move name collision — retry the move under a free `name (n)`. */
    data object ConfirmKeepBoth : MovePickerAction

    /** Dismiss the duplicate-name "Keep both / Cancel" dialog; picker stays open. */
    data object DismissDuplicate : MovePickerAction
}
