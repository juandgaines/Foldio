package com.plcoding.foldio.settings.presentation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.components.BrowseTopBarVariant
import com.plcoding.foldio.core.designsystem.components.FoldioAvatar
import com.plcoding.foldio.core.designsystem.components.FoldioBrowseTopBar
import com.plcoding.foldio.core.designsystem.components.FoldioDialog
import com.plcoding.foldio.core.designsystem.components.FoldioDialogCancelVariant
import com.plcoding.foldio.core.designsystem.components.FoldioDialogKind
import com.plcoding.foldio.core.designsystem.components.FoldioDialogLayout
import com.plcoding.foldio.core.designsystem.components.FoldioListSectionHeader
import com.plcoding.foldio.core.designsystem.components.FoldioRadioOption
import com.plcoding.foldio.core.designsystem.components.FoldioRadioOptions
import com.plcoding.foldio.core.designsystem.components.FoldioSettingsCard
import com.plcoding.foldio.core.designsystem.components.FoldioSkeletonRow
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbar
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarKind
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarVisuals
import com.plcoding.foldio.core.designsystem.components.FoldioSwitch
import com.plcoding.foldio.core.designsystem.components.HorizontalSpacer
import com.plcoding.foldio.core.designsystem.components.formatStorageBytes
import com.plcoding.foldio.core.designsystem.util.currentDeviceConfiguration
import com.plcoding.foldio.settings.domain.AutoLockTimeout
import com.plcoding.foldio.settings.domain.ThemeMode
import androidx.compose.material3.SnackbarHostState
import com.plcoding.foldio.core.designsystem.components.FoldioScaffold
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.settings_account_email_fallback
import foldio.composeapp.generated.resources.settings_account_error
import foldio.composeapp.generated.resources.settings_account_retry
import foldio.composeapp.generated.resources.settings_appearance_section
import foldio.composeapp.generated.resources.settings_appearance_theme
import foldio.composeapp.generated.resources.settings_account_section
import foldio.composeapp.generated.resources.settings_auto_lock
import foldio.composeapp.generated.resources.settings_auto_lock_dialog_title
import foldio.composeapp.generated.resources.settings_auto_lock_15_minutes
import foldio.composeapp.generated.resources.settings_auto_lock_1_minute
import foldio.composeapp.generated.resources.settings_auto_lock_5_minutes
import foldio.composeapp.generated.resources.settings_auto_lock_immediately
import foldio.composeapp.generated.resources.settings_auto_lock_never
import foldio.composeapp.generated.resources.settings_biometric_unlock
import foldio.composeapp.generated.resources.settings_change_master_password
import foldio.composeapp.generated.resources.settings_clear_cache
import foldio.composeapp.generated.resources.settings_clear_cache_dialog_body
import foldio.composeapp.generated.resources.settings_clear_cache_dialog_confirm
import foldio.composeapp.generated.resources.settings_clear_cache_dialog_title
import foldio.composeapp.generated.resources.settings_dialog_cancel
import foldio.composeapp.generated.resources.settings_dialog_done
import foldio.composeapp.generated.resources.settings_manage_offline_files
import foldio.composeapp.generated.resources.settings_security_section
import foldio.composeapp.generated.resources.settings_sign_out
import foldio.composeapp.generated.resources.settings_sign_out_dialog_body
import foldio.composeapp.generated.resources.settings_sign_out_dialog_confirm
import foldio.composeapp.generated.resources.settings_sign_out_dialog_title
import foldio.composeapp.generated.resources.settings_storage_section
import foldio.composeapp.generated.resources.settings_sync_section
import foldio.composeapp.generated.resources.settings_sync_wifi_only
import foldio.composeapp.generated.resources.settings_theme_dark
import foldio.composeapp.generated.resources.settings_theme_dialog_title
import foldio.composeapp.generated.resources.settings_theme_light
import foldio.composeapp.generated.resources.settings_theme_system
import foldio.composeapp.generated.resources.settings_title
import org.jetbrains.compose.resources.stringResource

/**
 * Stateless Settings screen — Figma settings redesign
 * ([1658:10423](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1658-10423);
 * spec 011 + 015). Receives [state] and dispatches [SettingsAction]s — no ViewModel,
 * no Koin, no side effects in the composition body, fully previewable.
 *
 * Layout: a single [FoldioScaffold] (App.kt owns the bottom bar — ADR-003) with a
 * "Settings" [FoldioBrowseTopBar], over a vertically scrolling list of grouped rounded
 * [FoldioSettingsCard]s: Account → Security → Sync → Appearance → Storage. Each section
 * is a [FoldioListSectionHeader] + a card whose rows stack flush (no dividers). On wide
 * screens the sections flow into two columns (left: Account, Security, Appearance; right:
 * Sync, Storage) per the landscape Figma frame `1658:10551`.
 *
 * Four confirmation/picker surfaces render as [FoldioDialog]s gated by state flags:
 * sign-out + clear-cache (destructive) and the theme + auto-lock radio pickers.
 */
@Composable
fun SettingsScreen(
    state: SettingsState,
    onAction: (SettingsAction) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState? = null,
) {
    // The adaptive read happens here and is threaded as a parameter into the
    // stateless [SettingsScreenContent] so a @Preview / golden can drive both the
    // phone and wide layouts without a window context (matches `SyncScreenContent`).
    SettingsScreenContent(
        state = state,
        onAction = onAction,
        isWide = currentDeviceConfiguration().isWideScreen,
        modifier = modifier,
        snackbarHostState = snackbarHostState,
    )
}

/**
 * Stateless, window-context-free Settings content. [isWide] is passed in (not read
 * from the window) so previews/goldens can render either layout deterministically.
 */
@Composable
fun SettingsScreenContent(
    state: SettingsState,
    onAction: (SettingsAction) -> Unit,
    isWide: Boolean,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState? = null,
) {
    FoldioScaffold(
        modifier = modifier,
        snackbarHostState = snackbarHostState,
        snackbarContent = { data ->
            val kind = (data.visuals as? FoldioSnackbarVisuals)?.kind ?: FoldioSnackbarKind.INFO
            FoldioSnackbar(message = data.visuals.message, kind = kind)
        },
        topBar = {
            FoldioBrowseTopBar(
                title = stringResource(Res.string.settings_title),
                variant = BrowseTopBarVariant.DEFAULT_LIST,
            )
        },
    ) { padding ->
        SettingsBody(
            state = state,
            onAction = onAction,
            isWide = isWide,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        )
    }

    // ---- Dialogs / pickers (state-gated; no side effects in composition) ----
    if (state.showSignOutDialog) {
        FoldioDialog(
            title = stringResource(Res.string.settings_sign_out_dialog_title),
            body = stringResource(Res.string.settings_sign_out_dialog_body),
            confirmText = stringResource(Res.string.settings_sign_out_dialog_confirm),
            cancelText = stringResource(Res.string.settings_dialog_cancel),
            kind = FoldioDialogKind.DESTRUCTIVE,
            cancelButtonVariant = FoldioDialogCancelVariant.GHOST,
            onConfirm = { onAction(SettingsAction.OnConfirmSignOut) },
            onCancel = { onAction(SettingsAction.OnDismissSignOutDialog) },
        )
    }
    if (state.showClearCacheDialog) {
        FoldioDialog(
            title = stringResource(Res.string.settings_clear_cache_dialog_title),
            body = stringResource(Res.string.settings_clear_cache_dialog_body),
            confirmText = stringResource(Res.string.settings_clear_cache_dialog_confirm),
            cancelText = stringResource(Res.string.settings_dialog_cancel),
            kind = FoldioDialogKind.DESTRUCTIVE,
            cancelButtonVariant = FoldioDialogCancelVariant.GHOST,
            onConfirm = { onAction(SettingsAction.OnConfirmClearCache) },
            onCancel = { onAction(SettingsAction.OnDismissClearCacheDialog) },
        )
    }
    if (state.showThemePicker) {
        // The radio rows commit the choice on tap (OnThemeSelected also closes the
        // picker), so the dialog needs only a single dismiss affordance. FoldioDialog
        // always renders both buttons, so we give confirm a distinct "Done" label and
        // keep a ghost "Cancel"; both just close (the selection already persisted).
        FoldioDialog(
            title = stringResource(Res.string.settings_theme_dialog_title),
            confirmText = stringResource(Res.string.settings_dialog_done),
            cancelText = stringResource(Res.string.settings_dialog_cancel),
            kind = FoldioDialogKind.INFO,
            layout = FoldioDialogLayout.STACKED,
            cancelButtonVariant = FoldioDialogCancelVariant.GHOST,
            onConfirm = { onAction(SettingsAction.OnDismissThemePicker) },
            onCancel = { onAction(SettingsAction.OnDismissThemePicker) },
            content = {
                FoldioRadioOptions(
                    options = themeOptions(),
                    selected = state.themeMode,
                    onSelect = { onAction(SettingsAction.OnThemeSelected(it)) },
                )
            },
        )
    }
    if (state.showAutoLockPicker) {
        FoldioDialog(
            title = stringResource(Res.string.settings_auto_lock_dialog_title),
            confirmText = stringResource(Res.string.settings_dialog_done),
            cancelText = stringResource(Res.string.settings_dialog_cancel),
            kind = FoldioDialogKind.INFO,
            layout = FoldioDialogLayout.STACKED,
            cancelButtonVariant = FoldioDialogCancelVariant.GHOST,
            onConfirm = { onAction(SettingsAction.OnDismissAutoLockPicker) },
            onCancel = { onAction(SettingsAction.OnDismissAutoLockPicker) },
            content = {
                FoldioRadioOptions(
                    options = autoLockOptions(),
                    selected = state.autoLockTimeout,
                    onSelect = { onAction(SettingsAction.OnAutoLockSelected(it)) },
                )
            },
        )
    }
}

@Composable
private fun SettingsBody(
    state: SettingsState,
    onAction: (SettingsAction) -> Unit,
    isWide: Boolean,
    modifier: Modifier = Modifier,
) {
    if (isWide) {
        // Landscape / wide (Figma 1658:10551): two columns, gap 24dp, outer px 24.
        // LEFT: Account, Security, Appearance · RIGHT: Sync, Storage.
        Row(
            modifier = modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = SECTION_PADDING_WIDE, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                AccountSection(state, onAction, isWide)
                SecuritySection(state, onAction, isWide)
                AppearanceSection(state, onAction, isWide)
            }
            Column(modifier = Modifier.weight(1f)) {
                SyncSection(state, onAction, isWide)
                StorageSection(state, onAction, isWide)
            }
        }
    } else {
        // Portrait (Figma 1658:10423): single column, section order Account → Security
        // → Sync → Appearance → Storage. Outer card inset px 24, section-header px 32
        // resolves to the card px 24 + the header's extra px 8 (see SECTION_PADDING).
        Column(
            modifier = modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = SECTION_PADDING),
        ) {
            AccountSection(state, onAction, isWide)
            SecuritySection(state, onAction, isWide)
            SyncSection(state, onAction, isWide)
            AppearanceSection(state, onAction, isWide)
            StorageSection(state, onAction, isWide)
        }
    }
}

// ----------------------------- Sections -----------------------------

@Composable
private fun SectionHeader(label: String, isWide: Boolean) {
    // Portrait headers sit 8dp inside the card inset (px 32 = card px 24 + 8);
    // landscape headers align flush with the column edge (px 4 — the column +
    // outer px 24 provide the inset). The card itself is full-width inside the
    // outer padding already applied by [SettingsBody].
    FoldioListSectionHeader(
        label = label,
        modifier = Modifier.padding(horizontal = if (isWide) 4.dp else 8.dp),
    )
}

@Composable
private fun SectionSpacer() = Box(modifier = Modifier.size(16.dp))

@Composable
private fun AccountSection(state: SettingsState, onAction: (SettingsAction) -> Unit, isWide: Boolean) {
    SectionHeader(stringResource(Res.string.settings_account_section), isWide)
    FoldioSettingsCard {
        when {
            state.isAccountLoading -> FoldioSkeletonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            )
            state.accountError -> SettingsActionRow(
                icon = null,
                label = stringResource(Res.string.settings_account_error),
                value = stringResource(Res.string.settings_account_retry),
                onClick = { onAction(SettingsAction.OnRetryAccount) },
                testTag = "settings-account-retry-row",
            )
            else -> AccountRow(
                email = state.accountEmail ?: stringResource(Res.string.settings_account_email_fallback),
                initial = state.accountInitial,
            )
        }
        SettingsActionRow(
            icon = Icons.Outlined.VpnKey,
            label = stringResource(Res.string.settings_change_master_password),
            onClick = { onAction(SettingsAction.OnChangeMasterPasswordClick) },
            testTag = "settings-change-password-row",
        )
        // Sign out lives INSIDE the Account card (Figma redesign) — NOT a pinned
        // destructive footer row. Keeps the confirm dialog + spinner behavior.
        SettingsActionRow(
            icon = Icons.AutoMirrored.Outlined.Logout,
            label = stringResource(Res.string.settings_sign_out),
            onClick = { onAction(SettingsAction.OnSignOutClick) },
            trailingLoading = state.signingOut,
            testTag = "settings-sign-out-row",
        )
    }
    SectionSpacer()
}

@Composable
private fun SecuritySection(state: SettingsState, onAction: (SettingsAction) -> Unit, isWide: Boolean) {
    SectionHeader(stringResource(Res.string.settings_security_section), isWide)
    FoldioSettingsCard {
        // Biometric toggle only shows when the device can actually do biometrics
        // (UPG-001-034) — no point offering an unusable switch.
        if (state.biometricAvailable) {
            SettingsToggleRow(
                icon = Icons.Outlined.VerifiedUser,
                label = stringResource(Res.string.settings_biometric_unlock),
                checked = state.biometricUnlockEnabled,
                onCheckedChange = { onAction(SettingsAction.OnBiometricUnlockChange(it)) },
                testTag = "settings-biometric-toggle",
            )
        }
        SettingsActionRow(
            icon = Icons.Outlined.Schedule,
            label = stringResource(Res.string.settings_auto_lock),
            value = autoLockLabel(state.autoLockTimeout),
            onClick = { onAction(SettingsAction.OnAutoLockClick) },
            testTag = "settings-auto-lock-row",
        )
    }
    SectionSpacer()
}

@Composable
private fun SyncSection(state: SettingsState, onAction: (SettingsAction) -> Unit, isWide: Boolean) {
    SectionHeader(stringResource(Res.string.settings_sync_section), isWide)
    FoldioSettingsCard {
        SettingsToggleRow(
            icon = Icons.Outlined.Wifi,
            label = stringResource(Res.string.settings_sync_wifi_only),
            checked = state.syncWifiOnly,
            onCheckedChange = { onAction(SettingsAction.OnSyncWifiOnlyChange(it)) },
            testTag = "settings-wifi-only-toggle",
        )
    }
    SectionSpacer()
}

@Composable
private fun AppearanceSection(state: SettingsState, onAction: (SettingsAction) -> Unit, isWide: Boolean) {
    SectionHeader(stringResource(Res.string.settings_appearance_section), isWide)
    FoldioSettingsCard {
        SettingsActionRow(
            icon = Icons.Outlined.Brush,
            label = stringResource(Res.string.settings_appearance_theme),
            value = themeLabel(state.themeMode),
            onClick = { onAction(SettingsAction.OnThemeClick) },
            testTag = "settings-theme-row",
        )
    }
    SectionSpacer()
}

@Composable
private fun StorageSection(state: SettingsState, onAction: (SettingsAction) -> Unit, isWide: Boolean) {
    SectionHeader(stringResource(Res.string.settings_storage_section), isWide)
    // Unit 2 (#162): the server-quota StorageIndicator is replaced here by the
    // physical device-storage breakdown card. StorageIndicator is preserved for
    // Home / the upload quota guard (U2-REG-001). Null report → skeleton (no zeros).
    val report = state.deviceStorageReport
    FoldioSettingsCard {
        DeviceStorageCard(
            report = report?.let {
                DeviceStorageCardData(
                    totalBytes = it.totalBytes,
                    freeBytes = it.freeBytes,
                    otherAppsBytes = it.otherAppsBytes,
                    foldioBytes = it.foldioBytes,
                    foldioCacheBytes = it.foldioCacheBytes,
                )
            },
        )
        SettingsActionRow(
            icon = Icons.Outlined.Folder,
            label = stringResource(Res.string.settings_manage_offline_files),
            // Trailing value = sum of COMPLETED offline-download sizes (U2-FUNC-006).
            value = report?.let { formatStorageBytes(it.manageOfflineBytes) },
            onClick = { onAction(SettingsAction.OnManageOfflineFilesClick) },
            testTag = "settings-offline-files-row",
        )
        // Clear cache is a terminal action — NO chevron (showChevron = false).
        SettingsActionRow(
            icon = Icons.Outlined.Delete,
            label = stringResource(Res.string.settings_clear_cache),
            value = formatStorageBytes(state.cacheSizeBytes),
            onClick = { onAction(SettingsAction.OnClearCacheClick) },
            trailingLoading = state.clearingCache,
            showChevron = false,
            testTag = "settings-clear-cache-row",
        )
    }
    SectionSpacer()
}

// ----------------------------- Row primitives -----------------------------

/** Account header row (h64): avatar + email (no chevron). Inside the Account card. */
@Composable
private fun AccountRow(email: String, initial: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FoldioAvatar(initial = initial, size = 36.dp)
        HorizontalSpacer(width = 12.dp)
        Text(
            text = email,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Leading-icon slot for settings rows: 24dp box, 22dp glyph tinted onSurfaceVariant
 * (Figma row icon #a8a8b3 has no exact token — onSurfaceVariant is the nearest neutral,
 * design cache FLAG-2). [icon] null leaves the slot empty (label aligns to the icon
 * gutter so a card's rows stay column-aligned regardless of which rows carry icons).
 */
@Composable
private fun RowLeadingIcon(icon: ImageVector?) {
    Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
    }
    HorizontalSpacer(width = 12.dp)
}

/**
 * Leading-icon + label (+ optional [subtitle]) + [FoldioSwitch] row. The whole row is
 * the tap target so a tap anywhere flips the toggle. Side-effect-free: the flip is
 * dispatched via [onCheckedChange], never mutated in place. A [subtitle] makes it a
 * two-line h64 row (Background sync); otherwise h56.
 */
@Composable
private fun SettingsToggleRow(
    icon: ImageVector?,
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = if (subtitle != null) 64.dp else 56.dp)
            .clickable { onCheckedChange(!checked) }
            .testTag(testTag)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowLeadingIcon(icon)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        HorizontalSpacer(width = 12.dp)
        FoldioSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/**
 * Leading-icon + label (+ optional [value]) + chevron action/picker row.
 * [trailingLoading] swaps the chevron for a spinner while an async action (sign-out,
 * clear-cache) runs. [showChevron] = false drops the chevron for terminal actions
 * (Clear cache).
 */
@Composable
private fun SettingsActionRow(
    icon: ImageVector?,
    label: String,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    value: String? = null,
    trailingLoading: Boolean = false,
    showChevron: Boolean = true,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(enabled = !trailingLoading, onClick = onClick)
            .testTag(testTag)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowLeadingIcon(icon)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (value != null) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            HorizontalSpacer(width = 8.dp)
        }
        when {
            trailingLoading -> CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary,
            )
            showChevron -> Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

// ----------------------------- Picker option/label helpers -----------------------------

@Composable
private fun themeOptions(): List<FoldioRadioOption<ThemeMode>> {
    // WARN-001: resolve the labels as composable reads (stable for a given locale),
    // then remember the list keyed on them so it isn't re-allocated every frame the
    // picker is open. A locale/config change re-resolves the strings and rebuilds it.
    val system = stringResource(Res.string.settings_theme_system)
    val light = stringResource(Res.string.settings_theme_light)
    val dark = stringResource(Res.string.settings_theme_dark)
    return remember(system, light, dark) {
        listOf(
            FoldioRadioOption(ThemeMode.SYSTEM, system),
            FoldioRadioOption(ThemeMode.LIGHT, light),
            FoldioRadioOption(ThemeMode.DARK, dark),
        )
    }
}

@Composable
private fun themeLabel(mode: ThemeMode): String = when (mode) {
    ThemeMode.SYSTEM -> stringResource(Res.string.settings_theme_system)
    ThemeMode.LIGHT -> stringResource(Res.string.settings_theme_light)
    ThemeMode.DARK -> stringResource(Res.string.settings_theme_dark)
}

@Composable
private fun autoLockOptions(): List<FoldioRadioOption<AutoLockTimeout>> {
    // WARN-001: same remember-keyed-on-resolved-labels pattern as themeOptions().
    val immediately = stringResource(Res.string.settings_auto_lock_immediately)
    val oneMinute = stringResource(Res.string.settings_auto_lock_1_minute)
    val fiveMinutes = stringResource(Res.string.settings_auto_lock_5_minutes)
    val fifteenMinutes = stringResource(Res.string.settings_auto_lock_15_minutes)
    val never = stringResource(Res.string.settings_auto_lock_never)
    return remember(immediately, oneMinute, fiveMinutes, fifteenMinutes, never) {
        listOf(
            FoldioRadioOption(AutoLockTimeout.IMMEDIATE, immediately),
            FoldioRadioOption(AutoLockTimeout.ONE_MINUTE, oneMinute),
            FoldioRadioOption(AutoLockTimeout.FIVE_MINUTES, fiveMinutes),
            FoldioRadioOption(AutoLockTimeout.FIFTEEN_MINUTES, fifteenMinutes),
            FoldioRadioOption(AutoLockTimeout.NEVER, never),
        )
    }
}

@Composable
private fun autoLockLabel(timeout: AutoLockTimeout): String = when (timeout) {
    AutoLockTimeout.IMMEDIATE -> stringResource(Res.string.settings_auto_lock_immediately)
    AutoLockTimeout.ONE_MINUTE -> stringResource(Res.string.settings_auto_lock_1_minute)
    AutoLockTimeout.FIVE_MINUTES -> stringResource(Res.string.settings_auto_lock_5_minutes)
    AutoLockTimeout.FIFTEEN_MINUTES -> stringResource(Res.string.settings_auto_lock_15_minutes)
    AutoLockTimeout.NEVER -> stringResource(Res.string.settings_auto_lock_never)
}

private val SECTION_PADDING = 24.dp
private val SECTION_PADDING_WIDE = 24.dp
