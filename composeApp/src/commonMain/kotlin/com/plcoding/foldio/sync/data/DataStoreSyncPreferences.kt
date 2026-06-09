package com.plcoding.foldio.sync.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.plcoding.foldio.sync.domain.SyncPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * DataStore-backed [SyncPreferences]. Reuses the shared session [DataStore] registered
 * in `PlatformModule.android.kt` / `.ios.kt` — safe to share because Preferences
 * DataStore is keyed by String and our sync keys (`sync_last_event_id`,
 * `sync_wifi_only`) can't collide with the encrypted auth-token entries.
 *
 * Like [OnboardingPreferencesImpl][com.plcoding.foldio.core.preferences.OnboardingPreferencesImpl]:
 * the `lastEventId` and `wifiOnly` values are not secrets, so no encryption is applied
 * here. The file itself lives under the app's private files dir (Android) /
 * NSUserDefaults-equivalent sandbox (iOS) and is wiped on uninstall — matching the
 * "auth-token / resume-cursor cleared on uninstall" semantics (AC-006-094 corollary).
 *
 * Kept in commonMain because DataStore itself is KMP-compatible from androidx
 * 1.2.x onwards — no platform actual needed for a preferences-style store.
 */
internal class DataStoreSyncPreferences(
    private val dataStore: DataStore<Preferences>,
) : SyncPreferences {

    override val lastEventId: Flow<String?> =
        dataStore.data.map { prefs -> prefs[LAST_EVENT_ID_KEY] }

    override val syncWifiOnly: Flow<Boolean> =
        dataStore.data.map { prefs -> prefs[WIFI_ONLY_KEY] == true }

    // Default ON (Phase J): an ABSENT key reads as `true` so "Available offline"
    // tracks the server's current version out of the box. `!= false` (rather
    // than `== true`) maps null → true and only an explicit user opt-out to
    // false.
    override val autoRefreshOffline: Flow<Boolean> =
        dataStore.data.map { prefs -> prefs[AUTO_REFRESH_OFFLINE_KEY] != false }

    override suspend fun setLastEventId(eventId: String) {
        dataStore.edit { prefs -> prefs[LAST_EVENT_ID_KEY] = eventId }
    }

    override suspend fun clearLastEventId() {
        dataStore.edit { prefs -> prefs.remove(LAST_EVENT_ID_KEY) }
    }

    override suspend fun setSyncWifiOnly(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[WIFI_ONLY_KEY] = enabled }
    }

    override suspend fun setAutoRefreshOffline(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[AUTO_REFRESH_OFFLINE_KEY] = enabled }
    }

    private companion object {
        val LAST_EVENT_ID_KEY = stringPreferencesKey("sync_last_event_id")
        val WIFI_ONLY_KEY = booleanPreferencesKey("sync_wifi_only")
        val AUTO_REFRESH_OFFLINE_KEY = booleanPreferencesKey("auto_refresh_offline")
    }
}
