package com.plcoding.foldio.auth.presentation.biometric

sealed interface BiometricUnlockAction {
    data object OnUnlockClick : BiometricUnlockAction
    data object OnUsePasswordClick : BiometricUnlockAction
}
