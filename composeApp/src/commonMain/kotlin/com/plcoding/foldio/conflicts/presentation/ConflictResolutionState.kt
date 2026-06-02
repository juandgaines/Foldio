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
