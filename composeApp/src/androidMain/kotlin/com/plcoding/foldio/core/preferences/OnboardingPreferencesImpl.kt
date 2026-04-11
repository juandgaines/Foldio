package com.plcoding.foldio.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Android implementation of [OnboardingPreferences] backed by Jetpack DataStore.
 *
 * Reuses the app-wide session [DataStore] registered in `PlatformModule.android.kt`.
 * The onboarding flag is an unencrypted boolean (no secret material), so it can safely
 * share the file with encrypted session tokens (Preferences DataStore is keyed by
 * String, so there are no collisions).
 *
 * DataStore files live under the app's private `filesDir`, which is wiped on uninstall
 * — this satisfies AC-001-060 (uninstall clears the device-local onboarding flag).
 */
class OnboardingPreferencesImpl(
    private val dataStore: DataStore<Preferences>,
    private val dispatchers: DispatcherProvider,
) : OnboardingPreferences {

    override suspend fun isOnboardingComplete(): Boolean = withContext(dispatchers.io) {
        val prefs = dataStore.data.first()
        prefs[ONBOARDING_COMPLETE_KEY] == true
    }

    override suspend fun markOnboardingComplete() {
        withContext(dispatchers.io) {
            dataStore.edit { prefs ->
                prefs[ONBOARDING_COMPLETE_KEY] = true
            }
        }
    }

    companion object {
        private val ONBOARDING_COMPLETE_KEY = booleanPreferencesKey("onboarding_complete")
    }
}
