package com.plcoding.foldio.auth.presentation.biometric

sealed interface BiometricUnlockEvent {
    data object Unlocked : BiometricUnlockEvent
    data object NavigateToLogin : BiometricUnlockEvent
}
