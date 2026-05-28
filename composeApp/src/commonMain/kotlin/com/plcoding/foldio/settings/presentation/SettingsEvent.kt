package com.plcoding.foldio.settings.presentation

import com.plcoding.foldio.core.presentation.util.UiText

/**
 * One-time effects emitted by [SettingsViewModel] and consumed at the NavGraph layer
 * via `ObserveAsEvents`. Navigation targets stay here as intents (not Route classes —
 * the VM must not depend on navigation types); the NavGraph maps each to the concrete
 * route. Toast/snackbar copy is carried as [UiText] so the VM never holds Android
 * Context.
 */
sealed interface SettingsEvent {
    /** Master-password change → push `PasswordChangeRoute`. */
    data object NavigateToChangePassword : SettingsEvent

    /** Manage offline files → push `OfflineFilesRoute`. */
    data object NavigateToOfflineFiles : SettingsEvent

    /**
     * Sign-out completed (durable cleanup done). The root session gate observes the
     * cleared session and routes back to Login; the screen need only stop showing the
     * spinner. Emitted on BOTH success and failure of the server logout call — the
     * local session is always cleared so the user is never trapped in a signed-out
     * limbo (AC-011-114/116).
     */
    data object SignedOut : SettingsEvent

    /**
     * Biometric enrolment opt-in requested — the host launches the platform prompt
     * and calls `MasterKeyStore.enroll(masterKey, BIOMETRIC)`, then nudges the VM via
     * `refreshBiometricState()`.
     */
    data object RequestBiometricEnrolment : SettingsEvent

    /**
     * Biometric unlock turned off — the host re-enrols the master key as
     * `DEVICE_CREDENTIAL` (silent "remember me", no prompt) so cold start still
     * auto-unlocks, then nudges the VM via `refreshBiometricState()`.
     */
    data object RequestBiometricDisable : SettingsEvent

    /** Surface an error (cache clear failed, etc.) as a snackbar. */
    data class ShowError(val message: UiText) : SettingsEvent
}
