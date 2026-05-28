package com.plcoding.foldio.settings.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * In-memory [DataStore]<[Preferences]> for commonTest. `DataStore` is an
 * interface (`data` + `updateData`), and `Preferences.edit { }` is built on
 * `updateData`, so backing it with a [MutableStateFlow] gives a fully
 * functional store without touching disk. Mirrors the real
 * `DataStore<Preferences>` binding that `DataStoreSettingsPreferences` resolves
 * in production.
 */
internal class FakePreferencesDataStore(
    initial: Preferences = emptyPreferences(),
) : DataStore<Preferences> {

    private val state = MutableStateFlow(initial)

    override val data: Flow<Preferences> = state.asStateFlow()

    override suspend fun updateData(
        transform: suspend (t: Preferences) -> Preferences,
    ): Preferences {
        val updated = transform(state.value)
        state.value = updated
        return updated
    }
}
