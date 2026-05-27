package com.plcoding.foldio.settings.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.content.Context
import com.plcoding.foldio.settings.domain.AutoLockTimeout
import com.plcoding.foldio.settings.domain.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toPath
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertEquals

/**
 * Integration test for [DataStoreSettingsPreferences] over a REAL Preferences
 * DataStore doing real file IO (R6 Settings).
 *
 * `DataStoreSettingsPreferencesTest` (commonTest) uses an in-memory fake
 * DataStore, so it can't prove the write actually persists to disk or that the
 * defaults survive a fresh process opening the same file. This test mirrors the
 * production wiring (`PreferenceDataStoreFactory.createWithPath`, the same
 * factory `PlatformModule.android.kt` uses) against a temp file and:
 *
 *  1. round-trips each preference (themeMode / autoLockTimeout / backgroundSync),
 *  2. proves persistence ACROSS a store re-open — a NEW DataStore instance
 *     pointed at the same file reads back the written value, the closest a unit
 *     test gets to "survives process restart",
 *  3. proves documented defaults when nothing was ever written.
 */
@RunWith(AndroidJUnit4::class)
class SettingsPreferencesIntegrationTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private lateinit var prefsFile: File

    // Each store gets its own cancellable scope. DataStore enforces a
    // single-active-instance-per-file lock for the process lifetime, so the
    // reopen test MUST cancel the writer's scope before opening the reader —
    // cancelling the scope releases the file lock.
    private val openScopes = mutableListOf<CoroutineScope>()

    @Before
    fun setUp() {
        prefsFile = File(context.filesDir, "settings_integration_${System.nanoTime()}.preferences_pb")
        prefsFile.delete()
    }

    @After
    fun tearDown() {
        openScopes.forEach { it.cancel() }
        prefsFile.delete()
    }

    /** A fresh DataStore over the test file, scoped so the caller can release its file lock. */
    private fun newStore(): Pair<DataStore<Preferences>, CoroutineScope> {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        openScopes += scope
        val store = PreferenceDataStoreFactory.createWithPath(
            scope = scope,
            produceFile = { prefsFile.absolutePath.toPath() },
        )
        return store to scope
    }

    @Test
    fun defaults_are_returned_when_nothing_was_ever_written() = runTest {
        val prefs = DataStoreSettingsPreferences(newStore().first)

        assertEquals(ThemeMode.SYSTEM, prefs.themeMode.first())
        assertEquals(AutoLockTimeout.DEFAULT, prefs.autoLockTimeout.first())
        assertEquals(true, prefs.backgroundSyncEnabled.first())
    }

    @Test
    fun themeMode_round_trips_through_real_datastore() = runTest {
        val prefs = DataStoreSettingsPreferences(newStore().first)

        prefs.setThemeMode(ThemeMode.DARK)

        assertEquals(ThemeMode.DARK, prefs.themeMode.first())
    }

    @Test
    fun autoLockTimeout_round_trips_through_real_datastore() = runTest {
        val prefs = DataStoreSettingsPreferences(newStore().first)

        prefs.setAutoLockTimeout(AutoLockTimeout.FIVE_MINUTES)

        assertEquals(AutoLockTimeout.FIVE_MINUTES, prefs.autoLockTimeout.first())
    }

    @Test
    fun backgroundSync_round_trips_through_real_datastore() = runTest {
        val prefs = DataStoreSettingsPreferences(newStore().first)

        prefs.setBackgroundSyncEnabled(false)

        assertEquals(false, prefs.backgroundSyncEnabled.first())
    }

    @Test
    fun written_values_survive_a_store_reopen() = runTest {
        // Write through one store instance...
        val (writerStore, writerScope) = newStore()
        val writer = DataStoreSettingsPreferences(writerStore)
        writer.setThemeMode(ThemeMode.LIGHT)
        writer.setAutoLockTimeout(AutoLockTimeout.FIVE_MINUTES)
        writer.setBackgroundSyncEnabled(false)

        // ...release the first store's file lock (the process-restart analogue),
        // then read through a brand-new store over the SAME file. DataStore must
        // rehydrate the written values from disk.
        writerScope.cancel()

        val reader = DataStoreSettingsPreferences(newStore().first)

        assertEquals(ThemeMode.LIGHT, reader.themeMode.first())
        assertEquals(AutoLockTimeout.FIVE_MINUTES, reader.autoLockTimeout.first())
        assertEquals(false, reader.backgroundSyncEnabled.first())
    }
}
