package com.plcoding.foldio.quotarecovery.presentation

/** User intents for the quota-recovery flow (#299). */
sealed interface QuotaRecoveryAction {
    /** "Review active uploads" — open the sheet + load `GET /uploads`. */
    data object ReviewActiveUploads : QuotaRecoveryAction

    /** Retry `GET /uploads` after a load failure (from the sheet error row). */
    data object RetrySessions : QuotaRecoveryAction

    /** "Free up space" — navigate to the Files root to delete files. */
    data object FreeUpSpace : QuotaRecoveryAction

    /** Dismiss the "Storage full" dialog (close the whole flow). */
    data object DismissDialog : QuotaRecoveryAction

    /** Dismiss the "Active uploads" sheet (close the whole flow). */
    data object DismissSheet : QuotaRecoveryAction

    /** Tap a device row's ✕ — ask to cancel that device's uploads. */
    data class CancelDevice(val group: DeviceUploadGroup) : QuotaRecoveryAction

    /** "Cancel all uploads" footer — ask to cancel every session. */
    data object CancelAll : QuotaRecoveryAction

    /** Confirm the pending cancel ([QuotaRecoveryState.confirm]). */
    data object ConfirmCancel : QuotaRecoveryAction

    /** Dismiss the cancel-confirmation dialog without cancelling. */
    data object DismissConfirm : QuotaRecoveryAction
}
