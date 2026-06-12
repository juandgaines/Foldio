package com.plcoding.foldio.settings.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.plcoding.foldio.settings.domain.AutoLockTimeout
import com.plcoding.foldio.settings.domain.SettingsPreferences
import com.plcoding.foldio.settings.domain.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * DataStore-backed [SettingsPreferences]. Reuses the shared Preferences
 * [DataStore] registered in `PlatformModule.android.kt` / `.ios.kt` — the same
 * store [com.plcoding.foldio.sync.data.DataStoreSyncPreferences] uses. Safe to
 * share because Preferences DataStore is keyed by String and these `settings_*`
 * keys can't collide with the sync (`sync_*`) or onboarding keys.
 *
 * None of these values are secrets (a theme choice / lock window), so no
 * encryption is applied — the file lives in the app-private sandbox and is
 * wiped on uninstall, mirroring [DataStoreSyncPreferences].
 *
 * Enums are persisted by [Enum.name] (a stable string), decoded defensively:
 * an unknown / absent stored name falls back to the documented default rather
 * than throwing, so a downgrade or a renamed enum constant can never crash the
 * settings read path.
 *
 * Phase 6c (issue #6): the legacy `settings_background_sync_enabled` key is
 * not actively removed at runtime — DataStore tolerates an unread key
 * indefinitely, so deleting it on every read would just cost a write. New
 * installs never write it; old installs leave it as orphaned bytes until the
 * next uninstall.
 */
internal class DataStoreSettingsPreferences(
    private val dataStore: DataStore<Preferences>,
) : SettingsPreferences {

    override val themeMode: Flow<ThemeMode> =
        dataStore.data.map { prefs ->
            prefs[THEME_MODE_KEY].toThemeModeOrDefault()
        }

    override val autoLockTimeout: Flow<AutoLockTimeout> =
        dataStore.data.map { prefs ->
            prefs[AUTO_LOCK_KEY].toAutoLockOrDefault()
        }

    override val userOptedOutOfBiometric: Flow<Boolean> =
        dataStore.data.map { prefs ->
            prefs[BIOMETRIC_OPTED_OUT_KEY] ?: DEFAULT_BIOMETRIC_OPTED_OUT
        }

    override val filesGridView: Flow<Boolean> =
        dataStore.data.map { prefs ->
            prefs[FILES_GRID_VIEW_KEY] ?: DEFAULT_FILES_GRID_VIEW
        }

    override suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { prefs -> prefs[THEME_MODE_KEY] = mode.name }
    }

    override suspend fun setAutoLockTimeout(timeout: AutoLockTimeout) {
        dataStore.edit { prefs -> prefs[AUTO_LOCK_KEY] = timeout.name }
    }

    override suspend fun setUserOptedOutOfBiometric(optedOut: Boolean) {
        dataStore.edit { prefs -> prefs[BIOMETRIC_OPTED_OUT_KEY] = optedOut }
    }

    override suspend fun setFilesGridView(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[FILES_GRID_VIEW_KEY] = enabled }
    }

    private fun String?.toThemeModeOrDefault(): ThemeMode =
        ThemeMode.entries.firstOrNull { it.name == this } ?: ThemeMode.SYSTEM

    private fun String?.toAutoLockOrDefault(): AutoLockTimeout =
        AutoLockTimeout.entries.firstOrNull { it.name == this } ?: AutoLockTimeout.DEFAULT

    private companion object {
        const val DEFAULT_BIOMETRIC_OPTED_OUT = false
        const val DEFAULT_FILES_GRID_VIEW = false

        val THEME_MODE_KEY = stringPreferencesKey("settings_theme_mode")
        val AUTO_LOCK_KEY = stringPreferencesKey("settings_auto_lock_timeout")
        val BIOMETRIC_OPTED_OUT_KEY = booleanPreferencesKey("settings_user_opted_out_of_biometric")
        val FILES_GRID_VIEW_KEY = booleanPreferencesKey("settings_files_grid_view")
        // Removed in Phase 6c (issue #6):
        //   - DEFAULT_BACKGROUND_SYNC + BACKGROUND_SYNC_KEY
    }
}
