package com.plcoding.foldio.notifications

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * One-shot pref for the "Stay in the loop" rationale screen — once flipped
 * `true`, the screen is never shown again on this device. Cleared on
 * uninstall (DataStore lives in the app sandbox).
 */
interface NotificationsRationalePreferences {
    val isRationaleSeen: Flow<Boolean>
    suspend fun markRationaleSeen()
}

internal class DataStoreNotificationsRationalePreferences(
    private val dataStore: DataStore<Preferences>,
) : NotificationsRationalePreferences {

    override val isRationaleSeen: Flow<Boolean> =
        dataStore.data.map { prefs -> prefs[KEY] == true }

    override suspend fun markRationaleSeen() {
        dataStore.edit { prefs -> prefs[KEY] = true }
    }

    private companion object {
        val KEY = booleanPreferencesKey("notifications_rationale_seen")
    }
}
