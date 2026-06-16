package com.plcoding.foldio.auth.presentation.passwordchange

sealed interface PasswordChangeEvent {
    /** Back arrow / system back — pop without changing anything. */
    data object NavigateBack : PasswordChangeEvent

    /** Change staged (202) — host shows the "check your email to confirm" snackbar then pops to Settings; failures surface via [PasswordChangeState.inlineError]. */
    data object Succeeded : PasswordChangeEvent
}
