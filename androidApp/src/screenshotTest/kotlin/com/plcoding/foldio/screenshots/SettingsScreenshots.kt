package com.plcoding.foldio.screenshots

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import com.plcoding.foldio.core.designsystem.components.FoldioRadioOption
import com.plcoding.foldio.core.designsystem.components.FoldioRadioOptions
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.settings.domain.AutoLockTimeout
import com.plcoding.foldio.settings.domain.DeviceStorageReport
import com.plcoding.foldio.settings.domain.ThemeMode
import com.plcoding.foldio.settings.presentation.SettingsScreenContent
import com.plcoding.foldio.settings.presentation.SettingsState

/**
 * Screenshot coverage for the Wave 6 Settings screen + the new `FoldioRadioOptions`
 * DS atom. Captures the loaded phone layout (all sections), the account-error
 * fallback, the wide/tablet layout, and the theme/auto-lock picker dialogs. Dark
 * mode only (dark-only iteration).
 *
 * [SettingsScreenContent] takes `isWide` as a parameter (not read from the window) so
 * these previews render both layouts deterministically without a window context.
 */

private const val GB = 1024L * 1024L * 1024L

private fun loadedState() = SettingsState(
    accountEmail = "jane@example.com",
    isAccountLoading = false,
    syncWifiOnly = true,
    usedBytes = 3L * GB + 200L * 1024L * 1024L,
    totalBytes = 15L * GB,
    cacheSizeBytes = 124L * 1024L * 1024L,
    biometricUnlockEnabled = true,
    biometricAvailable = true,
    autoLockTimeout = AutoLockTimeout.ONE_MINUTE,
    themeMode = ThemeMode.SYSTEM,
    backgroundSyncEnabled = true,
    deviceStorageReport = DeviceStorageReport(
        totalBytes = 128L * GB,
        freeBytes = 84L * GB + 900L * 1024L * 1024L,
        otherAppsBytes = 38L * GB + 100L * 1024L * 1024L,
        foldioBytes = 4L * GB + 200L * 1024L * 1024L,
        foldioCacheBytes = 820L * 1024L * 1024L,
        manageOfflineBytes = 2L * GB + 100L * 1024L * 1024L,
    ),
)

@PreviewTest
@Preview(name = "Settings - Loaded - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun SettingsLoadedDarkPreview() {
    FoldioTheme(darkTheme = true) {
        SettingsScreenContent(state = loadedState(), onAction = {}, isWide = false)
    }
}

@PreviewTest
@Preview(name = "Settings - Account loading - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun SettingsAccountLoadingDarkPreview() {
    FoldioTheme(darkTheme = true) {
        SettingsScreenContent(
            state = loadedState().copy(accountEmail = null, isAccountLoading = true),
            onAction = {},
            isWide = false,
        )
    }
}

@PreviewTest
@Preview(name = "Settings - Account error - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun SettingsAccountErrorDarkPreview() {
    FoldioTheme(darkTheme = true) {
        SettingsScreenContent(
            state = loadedState().copy(accountEmail = null, isAccountLoading = false, accountError = true),
            onAction = {},
            isWide = false,
        )
    }
}

@PreviewTest
@Preview(
    name = "Settings - Wide - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = 840,
    heightDp = 900,
)
@Composable
fun SettingsWideDarkPreview() {
    FoldioTheme(darkTheme = true) {
        SettingsScreenContent(state = loadedState(), onAction = {}, isWide = true)
    }
}

@PreviewTest
@Preview(name = "Settings - Theme picker - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun SettingsThemePickerDarkPreview() {
    FoldioTheme(darkTheme = true) {
        SettingsScreenContent(
            state = loadedState().copy(showThemePicker = true),
            onAction = {},
            isWide = false,
        )
    }
}

@PreviewTest
@Preview(name = "Settings - Clear-cache dialog - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun SettingsClearCacheDialogDarkPreview() {
    FoldioTheme(darkTheme = true) {
        SettingsScreenContent(
            state = loadedState().copy(showClearCacheDialog = true),
            onAction = {},
            isWide = false,
        )
    }
}

// ---------------------------------------------------------------------------
// FoldioRadioOptions DS atom (Figma `radio-options` 825:281) — standalone group.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(name = "FoldioRadioOptions - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, widthDp = 360)
@Composable
fun FoldioRadioOptionsDarkPreview() {
    FoldioTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Box(modifier = Modifier.padding(16.dp)) {
                FoldioRadioOptions(
                    options = listOf(
                        FoldioRadioOption(ThemeMode.SYSTEM, "System"),
                        FoldioRadioOption(ThemeMode.LIGHT, "Light"),
                        FoldioRadioOption(ThemeMode.DARK, "Dark"),
                    ),
                    selected = ThemeMode.DARK,
                    onSelect = {},
                )
            }
        }
    }
}
