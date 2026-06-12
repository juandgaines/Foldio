package com.plcoding.foldio.settings.domain

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Durable, user-facing app preferences owned by the Settings feature (Wave 6,
 * spec `011-user-settings`). Stored in DataStore so each value survives app
 * kill / device restart, and exposed as [Flow]s so a change in Settings takes
 * effect on the running app without a relaunch.
 *
 * Kept as a domain interface so the ViewModel has no direct dependency on
 * AndroidX DataStore; the commonMain DataStore-backed implementation lives in
 * `settings/data/` and is registered in `settingsModule`.
 *
 * The Wi-Fi-only sync preference is intentionally NOT here — it already lives on
 * [com.plcoding.foldio.sync.domain.SyncPreferences] (`syncWifiOnly`) and the
 * Settings ViewModel reads/writes it there directly to avoid two sources of
 * truth for the same toggle.
 */
interface SettingsPreferences {

    /**
     * Appearance preference. Defaults to [ThemeMode.SYSTEM] when nothing has been
     * persisted (first launch). Reactive so flipping it re-themes the app live.
     */
    val themeMode: Flow<ThemeMode>

    /**
     * Session auto-lock window. Defaults to [AutoLockTimeout.DEFAULT] when unset.
     * Read by the session-lock timer to decide when a backgrounded app re-locks.
     */
    val autoLockTimeout: Flow<AutoLockTimeout>

    // `backgroundSyncEnabled` preference removed in Phase 6c (issue #6) — the
    // toggle it backed is gone from Settings until Figma specs a real
    // cadence/behavior. See docs/pending/figma-impl-gaps.md.

    /**
     * `true` when the user has explicitly disabled biometric unlock in Settings.
     * The Login flow uses this to suppress the post-login biometric enrolment
     * offer for users who said no — without it, the offer fires on every login
     * because the persisted enrolment kind is `DEVICE_CREDENTIAL` (not
     * `BIOMETRIC`), so the existing `enrolledKind != BIOMETRIC` check alone
     * cannot distinguish "user never chose" from "user said no."
     *
     * Defaults to `false` so first-launch / never-touched users still see the
     * offer once. Flipped to `true` by `SettingsViewModel.setBiometricUnlock(false)`
     * and back to `false` by either a successful enrolment (toggle ON) or the
     * settings host completing `RequestBiometricEnrolment`. (Phase 6c device
     * triage, issue #1.)
     */
    val userOptedOutOfBiometric: Flow<Boolean>

    /**
     * #289: Files browser layout preference — `true` = grid, `false` = list.
     * Defaults to `false` (list) when unset. Reactive so a returning user sees
     * their last-chosen layout. Defaulted here so test fakes that don't care
     * about it inherit a no-op; the DataStore impl overrides both.
     */
    val filesGridView: Flow<Boolean>
        get() = flowOf(false)

    /** Persists the appearance preference. */
    suspend fun setThemeMode(mode: ThemeMode)

    /** Persists the auto-lock window. */
    suspend fun setAutoLockTimeout(timeout: AutoLockTimeout)

    /** Persists the user's explicit biometric opt-out flag. See [userOptedOutOfBiometric]. */
    suspend fun setUserOptedOutOfBiometric(optedOut: Boolean)

    /** Persists the Files browser layout preference (#289). No-op by default. */
    suspend fun setFilesGridView(enabled: Boolean) = Unit
}
