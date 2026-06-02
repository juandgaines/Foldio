package com.plcoding.foldio.filemanagement.domain.clipboard

import com.plcoding.foldio.filemanagement.presentation.browser.ClipboardItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Issue #194 (scope correction) — app-global single-item clipboard for the
 * Copy → Paste here flow per Figma `1173:5025`.
 *
 * The original PR #195 confined the clipboard to `FileBrowserViewModel` ("Q1
 * decision: FileBrowser only"), which forced the user to initiate a Copy
 * inside Files. On-device feedback corrected that: **Copy** can be initiated
 * from any surface (Home item-actions sheet, Recents item-actions sheet,
 * Files item-actions sheet), but **Paste** must remain Files-only because
 * that is the only screen where `currentFolder` is meaningful — the paste
 * target.
 *
 * Shape:
 *  - Process-scoped Koin `single`. One instance per app process; cleared on
 *    successful paste only.
 *  - In-memory `MutableStateFlow<ClipboardItem?>` — no DataStore, no
 *    persistence across app restarts (per the v1 scope decisions captured
 *    on PR #195).
 *  - Single-item (nullable). Multi-item clipboard deferred.
 *  - No timeout. Auto-clear on a successful paste (Files VM calls [clear]).
 *  - No cancel gesture in v1 — the public [clear] method exists as a test
 *    seam + the v1.1 hook for a long-press-X / undo affordance the designer
 *    requested.
 *
 * Consumers:
 *  - **Stagers** (Home / Recents / Files) call [stage] from the actions-
 *    sheet Copy row. Stagers do NOT fire `fileRepository.copyFile(...)`;
 *    the paste does.
 *  - **Paster** (`FileBrowserViewModel.onPasteHereClick`) reads
 *    `clipboard.value` (or collects [clipboard]) and calls
 *    `fileRepository.copyFile(parentId = currentFolder?.id, ...)`. Success
 *    triggers [clear].
 *  - Home + Recents screens do **not** render the Paste here button — they
 *    have no folder context to resolve `parentId` against.
 */
interface CopyClipboard {
    /**
     * Currently armed clipboard entry, or `null` when empty. Hot StateFlow —
     * the latest value replays to new collectors, which is correct for
     * paste-button visibility (recomposition needs the current state).
     */
    val clipboard: StateFlow<ClipboardItem?>

    /**
     * Stage [item] as the active clipboard. Replaces any previously armed
     * entry (single-item semantics — staging a second item discards the
     * first; this matches the user mental model of "I copied X, now I'm
     * copying Y instead").
     */
    fun stage(item: ClipboardItem)

    /**
     * Clear the clipboard. Called by the Files VM on successful paste, and
     * available as a public action for the future v1.1 cancel gesture.
     */
    fun clear()
}

/**
 * Default in-memory implementation. Backed by a [MutableStateFlow] so reads
 * are lock-free and the StateFlow contract guarantees coalesced emissions
 * (the canonical pattern for app-global presentation state per Foldio's
 * existing `BatchUploadAggregator` / `BiometricEnrolmentSignal` singletons).
 */
class InMemoryCopyClipboard : CopyClipboard {
    private val _clipboard = MutableStateFlow<ClipboardItem?>(null)
    override val clipboard: StateFlow<ClipboardItem?> = _clipboard.asStateFlow()

    override fun stage(item: ClipboardItem) {
        _clipboard.value = item
    }

    override fun clear() {
        _clipboard.value = null
    }
}
