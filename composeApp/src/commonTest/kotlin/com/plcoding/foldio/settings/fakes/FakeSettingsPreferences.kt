package com.plcoding.foldio.settings.fakes

import com.plcoding.foldio.settings.domain.AutoLockTimeout
import com.plcoding.foldio.settings.domain.SettingsPreferences
import com.plcoding.foldio.settings.domain.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Reusable in-memory [SettingsPreferences] test double. Each value is a
 * [MutableStateFlow] so a setter is observable by the matching flow — enough to
 * exercise reactive consumers (e.g. the Files view-mode persistence in #289)
 * without a real DataStore.
 */
class FakeSettingsPreferences(
    initialThemeMode: ThemeMode = ThemeMode.SYSTEM,
    initialAutoLockTimeout: AutoLockTimeout = AutoLockTimeout.DEFAULT,
    initialOptedOutOfBiometric: Boolean = false,
    initialFilesGridView: Boolean = false,
) : SettingsPreferences {

    override val themeMode = MutableStateFlow(initialThemeMode)
    override val autoLockTimeout = MutableStateFlow(initialAutoLockTimeout)
    override val userOptedOutOfBiometric = MutableStateFlow(initialOptedOutOfBiometric)
    override val filesGridView = MutableStateFlow(initialFilesGridView)

    override suspend fun setThemeMode(mode: ThemeMode) { themeMode.value = mode }
    override suspend fun setAutoLockTimeout(timeout: AutoLockTimeout) { autoLockTimeout.value = timeout }
    override suspend fun setUserOptedOutOfBiometric(optedOut: Boolean) { userOptedOutOfBiometric.value = optedOut }
    override suspend fun setFilesGridView(enabled: Boolean) { filesGridView.value = enabled }
}
