package com.plcoding.foldio.settings.data

import com.plcoding.foldio.settings.domain.AutoLockTimeout
import com.plcoding.foldio.settings.domain.ThemeMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class DataStoreSettingsPreferencesTest {

    private fun prefs() = DataStoreSettingsPreferences(FakePreferencesDataStore())

    @Test
    fun themeMode_defaults_to_system_when_unset() = runTest {
        assertEquals(ThemeMode.SYSTEM, prefs().themeMode.first())
    }

    @Test
    fun autoLockTimeout_defaults_to_default_when_unset() = runTest {
        assertEquals(AutoLockTimeout.DEFAULT, prefs().autoLockTimeout.first())
    }

    @Test
    fun backgroundSync_defaults_to_true_when_unset() = runTest {
        assertEquals(true, prefs().backgroundSyncEnabled.first())
    }

    @Test
    fun themeMode_round_trips() = runTest {
        val prefs = prefs()
        prefs.setThemeMode(ThemeMode.DARK)
        assertEquals(ThemeMode.DARK, prefs.themeMode.first())

        prefs.setThemeMode(ThemeMode.LIGHT)
        assertEquals(ThemeMode.LIGHT, prefs.themeMode.first())
    }

    @Test
    fun autoLockTimeout_round_trips() = runTest {
        val prefs = prefs()
        prefs.setAutoLockTimeout(AutoLockTimeout.FIFTEEN_MINUTES)
        assertEquals(AutoLockTimeout.FIFTEEN_MINUTES, prefs.autoLockTimeout.first())

        prefs.setAutoLockTimeout(AutoLockTimeout.NEVER)
        assertEquals(AutoLockTimeout.NEVER, prefs.autoLockTimeout.first())
    }

    @Test
    fun backgroundSync_round_trips() = runTest {
        val prefs = prefs()
        prefs.setBackgroundSyncEnabled(false)
        assertEquals(false, prefs.backgroundSyncEnabled.first())

        prefs.setBackgroundSyncEnabled(true)
        assertEquals(true, prefs.backgroundSyncEnabled.first())
    }

    @Test
    fun independent_keys_do_not_clobber_each_other() = runTest {
        val prefs = prefs()
        prefs.setThemeMode(ThemeMode.DARK)
        prefs.setAutoLockTimeout(AutoLockTimeout.FIVE_MINUTES)
        prefs.setBackgroundSyncEnabled(false)

        assertEquals(ThemeMode.DARK, prefs.themeMode.first())
        assertEquals(AutoLockTimeout.FIVE_MINUTES, prefs.autoLockTimeout.first())
        assertEquals(false, prefs.backgroundSyncEnabled.first())
    }
}
