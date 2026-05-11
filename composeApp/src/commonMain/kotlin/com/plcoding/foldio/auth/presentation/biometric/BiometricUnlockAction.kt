package com.plcoding.foldio.auth.presentation.biometric

sealed interface BiometricUnlockAction {
    data class OnPasswordChange(val value: String) : BiometricUnlockAction
    data object OnTogglePasswordVisibility : BiometricUnlockAction
    data object OnUnlockClick : BiometricUnlockAction
    data object OnUseBiometricClick : BiometricUnlockAction
    data object OnSignInDifferentAccountClick : BiometricUnlockAction
}
