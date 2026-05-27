package com.plcoding.foldio.settings.domain

/**
 * User's theme preference (Settings → Appearance).
 *
 * [SYSTEM] follows the OS light/dark setting; [LIGHT]/[DARK] force a fixed
 * appearance regardless of the OS. Persisted via [SettingsPreferences.themeMode]
 * so the choice survives app restart, and observed reactively so flipping it in
 * Settings re-themes the running app without a relaunch.
 *
 * Note: the 2026-05-07 redesign ships dark-only assets, but the preference is
 * modelled in full now so the light track can land without a data migration.
 */
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}
