package com.plcoding.foldio.auth.presentation.emailverify

sealed interface EmailVerifyAction {
    data object OnResendClick : EmailVerifyAction
    data object OnSignInClick : EmailVerifyAction
    data object OnBackToLoginClick : EmailVerifyAction
}
