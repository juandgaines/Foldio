package com.plcoding.foldio.auth.presentation.passwordchangeconfirm

sealed interface PasswordChangeConfirmAction {
    /** Tapped the success-state primary CTA. Routes to Login. */
    data object OnSignInClick : PasswordChangeConfirmAction

    /**
     * Tapped "Request a new link" on the invalid-token screen. Routes to
     * Login with a follow-up navigation to PasswordChange (the user must
     * re-authenticate to start phase 1 again).
     */
    data object OnRequestNewLinkClick : PasswordChangeConfirmAction

    /** Retry the confirm call — only relevant in [PasswordChangeConfirmState.Stage.Error]. */
    data object OnRetryClick : PasswordChangeConfirmAction
}
