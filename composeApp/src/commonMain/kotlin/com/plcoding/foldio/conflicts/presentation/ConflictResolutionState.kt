package com.plcoding.foldio.conflicts.presentation

import com.plcoding.foldio.conflicts.domain.ConflictRecord
import com.plcoding.foldio.core.designsystem.components.VersionDeviceKind
import com.plcoding.foldio.core.presentation.util.UiText

/**
 * UI state for the W5' conflict-resolution modal dialog.
 *
 * Three orthogonal axes:
 *  - [detection] — drives variant selection (D1 EditEdit vs D2 DeletedElsewhere).
 *    `null` while the underlying `ConflictRecord` is still being loaded from Room
 *    (the dialog renders an inert loading shell rather than guessing a variant).
 *  - [mineCell] / [theirsCell] — pre-formatted [VersionCellData] rows ready for
 *    the cell DS atom. [theirsCell] is always `null` for D2 (no remote version).
 *  - [isLoading] — `true` while a resolution API call is in flight, disabling
 *    all CTAs + the × close per AC-W5p-B-011.
 *
 * [errorBanner] / [errorSnackbar] are NOT part of this state — errors are emitted
 * one-shot via [ConflictResolutionEvent.ShowError] (kmp-observe-events pattern).
 * Failures keep the dialog open per AC-W5p-B-043.
 *
 * State is pure data per [[feedback_presentation_patterns]] — no Compose types,
 * no Route classes, no flows.
 */
data class ConflictResolutionState(
    val fileId: String,
    val fileName: String = "",
    val detection: ConflictRecord.Detection? = null,
    val mineCell: VersionCellData? = null,
    val theirsCell: VersionCellData? = null,
    val isLoading: Boolean = false,
    /**
     * Set to `true` once [ConflictResolutionViewModel] finishes its initial Room
     * read and there is NO `ConflictRecord` matching [fileId] — surfaces a small
     * "no longer available" empty state instead of an indefinite loader. (A
     * conflict can disappear between Sync row tap and dialog open if SSE
     * resolved it elsewhere.)
     */
    val isMissing: Boolean = false,
    /**
     * True when [com.plcoding.foldio.core.data.network.NetworkObserver] last
     * reported `isConnected = false`. Resolution actions short-circuit while
     * offline (CLAUDE.md cross-cutting "All writes blocked when offline — no
     * offline write queue in v1"; reviewed via EXT-001). Mirrors the pattern
     * in [com.plcoding.foldio.versioning.presentation.FileVersionsState] and
     * [com.plcoding.foldio.filemanagement.presentation.browser.FileBrowserState].
     *
     * The UI disables every CTA when this is `true`; the VM also rejects the
     * action with an [ConflictResolutionEvent.ShowError] using the canonical
     * `error_no_internet` string. The guard is uniform across keepMine /
     * keepTheirs / keepBoth / discardLocal / saveAsNew — even though
     * `discardLocal` is purely client-side, keeping the guard uniform avoids
     * the offline-then-discard race noted by the reviewer (a partially
     * completed re-upload could leave inconsistent state if discard fires
     * while offline).
     */
    val isOffline: Boolean = false,
    /**
     * `false` when the conflict has no real `mineVersionId` (initiate-stage 409 —
     * the client hadn't minted a version yet, so the server-side payload's
     * `mine.versionId` is null). Keep Mine and Keep Both both need this id to
     * call their resolve endpoints; they're disabled on D1 dialogs when this is
     * `false`. Use Server still works (only needs `theirsVersionId`).
     *
     * Defends the user against the literal string `"null"` that leaked into
     * Room from pre-fix-1j rows (kotlinx-serialization JsonNull → "null"
     * gotcha) — the VM treats `mineVersionId == "null"` the same as actually
     * null.
     */
    val canResolveAsMine: Boolean = false,
) {

    /** Convenience for the dialog's `when` on which variant to render. */
    val isEditEdit: Boolean
        get() = detection is ConflictRecord.Detection.EditEdit

    /** Convenience for D2 branch. */
    val isDeletedElsewhere: Boolean
        get() = detection is ConflictRecord.Detection.DeletedElsewhere
}

/**
 * Pre-formatted row content for the [com.plcoding.foldio.core.designsystem.components.FoldioVersionCell]
 * DS atom. The ViewModel pre-formats so the dialog never resolves locales / time
 * formatters during composition.
 */
data class VersionCellData(
    val deviceName: UiText,
    val deviceKind: VersionDeviceKind,
    val timestamp: UiText,
    val sizeLabel: UiText,
)
