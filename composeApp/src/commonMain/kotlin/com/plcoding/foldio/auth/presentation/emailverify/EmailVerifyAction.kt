package com.plcoding.foldio.auth.presentation.emailverify

sealed interface EmailVerifyAction {
    data object OnResendClick : EmailVerifyAction
    data object OnSignInClick : EmailVerifyAction
    data object OnBackToLoginClick : EmailVerifyAction

    /**
     * Dismisses the inline "Verification email sent." success banner shown after
     * a resend completes. The button stays in cooldown until the timer expires —
     * this only hides the banner. FIX-LOOP-2 #2.
     */
    data object OnDismissResendBanner : EmailVerifyAction
}
