package com.plcoding.foldio.auth.presentation.passwordchange

sealed interface PasswordChangeEvent {
    /** Back arrow / system back — pop without changing anything. */
    data object NavigateBack : PasswordChangeEvent

    /**
     * Change succeeded — the host shows the "Master password changed" success
     * snackbar (Figma 1642:10311) then pops back to Settings. Save/network
     * failures are surfaced inline via [PasswordChangeState.inlineError] (the top
     * banner), not as an event.
     */
    data object Succeeded : PasswordChangeEvent
}
