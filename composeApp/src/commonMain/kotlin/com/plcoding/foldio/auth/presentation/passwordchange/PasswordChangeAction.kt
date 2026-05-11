package com.plcoding.foldio.auth.presentation.passwordchange

sealed interface PasswordChangeAction {
    data class OnCurrentPasswordChange(val value: String) : PasswordChangeAction
    data class OnNewPasswordChange(val value: String) : PasswordChangeAction
    data class OnConfirmPasswordChange(val value: String) : PasswordChangeAction
    data object OnToggleCurrentPasswordVisibility : PasswordChangeAction
    data object OnToggleNewPasswordVisibility : PasswordChangeAction
    data object OnToggleConfirmPasswordVisibility : PasswordChangeAction
    data object OnSubmitClick : PasswordChangeAction
    data object OnDismissInlineError : PasswordChangeAction
    data object OnBackClick : PasswordChangeAction
    data object OnBackToSettingsClick : PasswordChangeAction
}
