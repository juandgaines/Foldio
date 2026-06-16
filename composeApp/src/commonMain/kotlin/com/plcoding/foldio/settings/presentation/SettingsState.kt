package com.plcoding.foldio.settings.presentation

import com.plcoding.foldio.settings.domain.AutoLockTimeout
import com.plcoding.foldio.settings.domain.ThemeMode

/**
 * UI state for the Settings screen (design cache Row 1.1). One flat state object
 * holds every section's data; the screen is a pure function of it.
 *
 * [accountEmail] is null while `AccountRepository.getAccount()` is in flight; the
 * Account row renders a skeleton until it resolves (REL-002 — never a blank
 * surface). [accountError] latches when the lookup fails so the row can show a
 * retry affordance rather than a permanent skeleton. The avatar shows the email's
 * first letter — the backend account profile carries no name/photo.
 *
 * Storage/cache bytes default to 0 until their sources resolve. [clearingCache]
 * gates the Clear-cache row while the wipe runs.
 *
 * The toggles ([syncWifiOnly]) and pickers ([themeMode], [autoLockTimeout])
 * mirror the durable preferences; flipping one dispatches an
 * Action and the new value lands back here via the preference Flow (no optimistic
 * local state — the DataStore Flow is the single source of truth).
 *
 * [biometricUnlockEnabled] is NOT a preference — it is derived from
 * `MasterKeyStore.enrolledKind() == BIOMETRIC`. [biometricAvailable] gates whether
 * the toggle row is shown at all (hidden when the device has no usable biometric
 * hardware — UPG-001-034).
 */
data class SettingsState(
    // Account
    val accountEmail: String? = null,
    val isAccountLoading: Boolean = true,
    val accountError: Boolean = false,
    // Sync
    val syncWifiOnly: Boolean = false,
    // Storage
    val usedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val cacheSizeBytes: Long = 0L,
    // Device storage breakdown (#162, Unit 2). Presentation view-data, mapped from
    // the domain report in the VM (not the composable). Null while the report is in
    // flight or on error — the card renders its skeleton, never zeros (REL / U2-ERR).
    val deviceStorageCardData: DeviceStorageCardData? = null,
    // "Manage offline files" trailing value (sum of COMPLETED download sizes).
    val manageOfflineBytes: Long? = null,
    val clearingCache: Boolean = false,
    val showClearCacheDialog: Boolean = false,
    // Security
    val biometricUnlockEnabled: Boolean = false,
    val biometricAvailable: Boolean = false,
    val autoLockTimeout: AutoLockTimeout = AutoLockTimeout.DEFAULT,
    val showAutoLockPicker: Boolean = false,
    // Appearance
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val showThemePicker: Boolean = false,
    // Sign out
    val showSignOutDialog: Boolean = false,
    val signingOut: Boolean = false,
) {
    /** First letter of the email for the avatar placeholder; empty when unresolved. */
    val accountInitial: String
        get() = accountEmail?.trim()?.firstOrNull()?.uppercase() ?: ""
}
