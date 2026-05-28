package com.plcoding.foldio.settings.presentation

import com.plcoding.foldio.settings.domain.AutoLockTimeout
import com.plcoding.foldio.settings.domain.ThemeMode

/**
 * Every user intent on the Settings screen. Navigation intents (change password,
 * manage offline files) become one-time [SettingsEvent]s; preference flips mutate the
 * durable DataStore and flow back into [SettingsState] via the observed preference.
 */
sealed interface SettingsAction {
    // Account
    data object OnRetryAccount : SettingsAction
    data object OnChangeMasterPasswordClick : SettingsAction
    data object OnSignOutClick : SettingsAction
    data object OnConfirmSignOut : SettingsAction
    data object OnDismissSignOutDialog : SettingsAction

    // Sync
    data class OnSyncWifiOnlyChange(val enabled: Boolean) : SettingsAction
    // OnBackgroundSyncChange removed in Phase 6c (issue #6) — see SettingsScreen
    // comment + docs/pending/figma-impl-gaps.md.

    // Storage
    data object OnManageOfflineFilesClick : SettingsAction
    data object OnClearCacheClick : SettingsAction
    data object OnConfirmClearCache : SettingsAction
    data object OnDismissClearCacheDialog : SettingsAction

    // Security
    data class OnBiometricUnlockChange(val enabled: Boolean) : SettingsAction
    data object OnAutoLockClick : SettingsAction
    data class OnAutoLockSelected(val timeout: AutoLockTimeout) : SettingsAction
    data object OnDismissAutoLockPicker : SettingsAction

    // Appearance
    data object OnThemeClick : SettingsAction
    data class OnThemeSelected(val mode: ThemeMode) : SettingsAction
    data object OnDismissThemePicker : SettingsAction
}
