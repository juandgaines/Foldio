package com.plcoding.foldio.filemanagement.presentation.browser

import com.plcoding.foldio.filemanagement.domain.FileType

/**
 * Issue #194 — in-memory single-item clipboard for the Copy → Paste here flow.
 *
 * Tapping **Copy** on the item-actions-sheet no longer fires the network
 * `POST /files/{id}/copy` request directly. Instead it stages the item into
 * [FileBrowserState.clipboardItem]; the floating **Paste here** button (visible
 * everywhere the clipboard is non-empty) is what actually calls the repo,
 * with `parentId = state.currentFolder?.id` so the user picks the destination.
 *
 * v1 scope per Figma `1173:5025`:
 *  - **FileBrowser only.** Not app-global; lives inside `FileBrowserViewModel`.
 *    The clipboard is cleared on VM destruction (no DataStore persistence).
 *  - **Single item.** Nullable field, not a list. Multi-item clipboard deferred.
 *  - **No timeout.** Stays armed until paste succeeds or VM dies.
 *  - **No explicit cancel gesture.** Navigating away does NOT clear; only a
 *    successful paste auto-clears. Follow-up tracks adding a long-press-X /
 *    undo affordance per designer feedback.
 *
 * @property fileId Source item id passed as the `sourceFileId` path param.
 * @property displayName Captured at stage-time so the snackbar / button can
 *   show the file name without re-resolving from Room.
 * @property kind FILE vs FOLDER drives the outcome path in the VM:
 *   FILE → 200 sync + [FileBrowserEvent.ShowCopySuccessSnackbar];
 *   FOLDER → 202 async + [FileBrowserEvent.ShowCopyInflightSnackbar] (existing
 *   Sync feed surfaces progress).
 */
data class ClipboardItem(
    val fileId: String,
    val displayName: String,
    val kind: FileType,
)
