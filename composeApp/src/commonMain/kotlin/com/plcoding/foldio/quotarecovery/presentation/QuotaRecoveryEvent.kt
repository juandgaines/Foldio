package com.plcoding.foldio.quotarecovery.presentation

import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarKind
import com.plcoding.foldio.core.presentation.util.UiText

/** One-time UI reactions for the quota-recovery flow (#299). */
sealed interface QuotaRecoveryEvent {
    data class ShowSnackbar(
        val message: UiText,
        val kind: FoldioSnackbarKind,
    ) : QuotaRecoveryEvent

    /** "Free up space" was chosen — host navigates to the Files root. */
    data object NavigateToFilesRoot : QuotaRecoveryEvent

    /** The flow is finished — host clears the overlay. */
    data object Close : QuotaRecoveryEvent
}
