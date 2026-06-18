package com.plcoding.foldio.versioning.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plcoding.foldio.core.designsystem.components.BrowseTopBarVariant
import com.plcoding.foldio.core.designsystem.components.FoldioBrowseTopBar
import com.plcoding.foldio.core.designsystem.components.FoldioDialog
import com.plcoding.foldio.core.designsystem.components.FoldioDialogCancelVariant
import com.plcoding.foldio.core.designsystem.components.FoldioDialogKind
import com.plcoding.foldio.core.designsystem.components.FoldioDialogLayout
import com.plcoding.foldio.core.designsystem.components.FoldioInlineCard
import com.plcoding.foldio.core.designsystem.components.FoldioListSectionHeader
import com.plcoding.foldio.core.designsystem.components.FoldioScaffold
import com.plcoding.foldio.core.designsystem.components.FoldioSkeletonRow
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbar
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarKind
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarVisuals
import com.plcoding.foldio.core.designsystem.components.FoldioErrorState
import com.plcoding.foldio.core.designsystem.components.FoldioVersionActionsSheet
import com.plcoding.foldio.core.designsystem.components.FoldioVersionRow
import com.plcoding.foldio.core.designsystem.components.InlineCardKind
import com.plcoding.foldio.core.presentation.util.ObserveAsEvents
import com.plcoding.foldio.core.presentation.util.formatFileSize
import com.plcoding.foldio.versioning.domain.Version
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.external_edit_large_cancel
import foldio.composeapp.generated.resources.external_edit_large_download
import foldio.composeapp.generated.resources.external_edit_large_title
import foldio.composeapp.generated.resources.external_view_large_body
import foldio.composeapp.generated.resources.versions_all_versions_label
import foldio.composeapp.generated.resources.versions_cleanup_dialog_body
import foldio.composeapp.generated.resources.versions_cleanup_dialog_body_one
import foldio.composeapp.generated.resources.versions_cleanup_dialog_cancel
import foldio.composeapp.generated.resources.versions_cleanup_dialog_confirm
import foldio.composeapp.generated.resources.versions_cleanup_dialog_title
import foldio.composeapp.generated.resources.versions_delete_dialog_body
import foldio.composeapp.generated.resources.versions_delete_dialog_cancel
import foldio.composeapp.generated.resources.versions_delete_dialog_confirm
import foldio.composeapp.generated.resources.versions_delete_dialog_title
import foldio.composeapp.generated.resources.versions_error_load_failed
import foldio.composeapp.generated.resources.versions_error_load_failed_with_cache
import foldio.composeapp.generated.resources.versions_error_retry
import foldio.composeapp.generated.resources.versions_label
import foldio.composeapp.generated.resources.versions_offline_read_only_banner
import foldio.composeapp.generated.resources.versions_overflow_cleanup
import foldio.composeapp.generated.resources.versions_restore_dialog_body
import foldio.composeapp.generated.resources.versions_restore_dialog_cancel
import foldio.composeapp.generated.resources.versions_restore_dialog_confirm
import foldio.composeapp.generated.resources.versions_restore_dialog_title
import foldio.composeapp.generated.resources.versions_screen_title
import foldio.composeapp.generated.resources.versions_unknown_device
import org.jetbrains.compose.resources.stringResource

/**
 * Root composable for the per-file Version History screen (AC-005).
 *
 * Wires the ViewModel state to [FileVersionsScreen] and consumes the
 * one-time event stream via [ObserveAsEvents] so navigation / snackbar
 * dispatch doesn't replay across recompositions.
 *
 * @param onNavigateBack Pop the back stack. Wired in the host NavGraph.
 *
 * W5' preview pivot — the prior `onOpenPreview` callback was removed; View +
 * Download now delegate directly to `ExternalEditor.view/download` inside the
 * ViewModel (closes #165, #172).
 */
@Composable
internal fun FileVersionsScreenRoot(
    viewModel: FileVersionsViewModel,
    onNavigateBack: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    ObserveAsEvents(viewModel.events) { event ->
        when (event) {
            FileVersionsEvent.NavigateBack -> onNavigateBack()
            is FileVersionsEvent.ShowSnackbar -> {
                // Item Q ext-review fix: the previous bare-String
                // `showSnackbar(message = ...)` overload constructed an
                // internal `SnackbarVisualsImpl`, so the host content slot's
                // `data.visuals as? FoldioSnackbarVisuals` cast always failed
                // and every snackbar fell through to `FoldioSnackbarKind.INFO`
                // styling regardless of intent. Constructing the
                // [FoldioSnackbarVisuals] directly carries the [kind] into
                // the host so success / error / info read distinctly.
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(
                    FoldioSnackbarVisuals(
                        message = event.message.asStringAsync(),
                        kind = event.kind,
                    ),
                )
            }
        }
    }

    FileVersionsScreen(
        state = state,
        snackbarHostState = snackbarHostState,
        onAction = viewModel::onAction,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileVersionsScreen(
    state: FileVersionsState,
    snackbarHostState: SnackbarHostState,
    onAction: (FileVersionsAction) -> Unit,
) {
    FoldioScaffold(
        topBar = {
            FileVersionsTopBar(
                canBulkCleanup = state.canBulkCleanup,
                onBackClick = { onAction(FileVersionsAction.OnBackClick) },
                onBulkCleanupClick = { onAction(FileVersionsAction.OnBulkCleanupClick) },
            )
        },
        snackbarHostState = snackbarHostState,
        snackbarContent = { data ->
            val kind = (data.visuals as? FoldioSnackbarVisuals)?.kind ?: FoldioSnackbarKind.INFO
            FoldioSnackbar(message = data.visuals.message, kind = kind)
        },
    ) { innerPadding ->
        FileVersionsBody(
            state = state,
            innerPadding = innerPadding,
            onAction = onAction,
        )
    }

    // rememberModalBottomSheetState() MUST live in
    // an unconditional scope. Compose tracks `remember` slots by invocation
    // order; gating the call inside `if (selected != null)` desynchronises the
    // slot table when the sheet dismisses (selected transitions non-null → null)
    // and subsequent `remember` slots in this composable can crash with
    // `Slot table inconsistency` or silently corrupt state. Hoisted here.
    val sheetState = rememberModalBottomSheetState()
    val selected = state.selectedVersion
    if (selected != null) {
        // F-2: resolve the device-name fallback at the composable layer so the
        // ViewModel stays locale-agnostic.
        val unknownDeviceFallback = stringResource(Res.string.versions_unknown_device)
        val selectedRow = state.rows.firstOrNull { it.version.id == selected.id }
        val selectedVersionLabel = stringResource(
            Res.string.versions_label,
            selected.versionNumber,
        )
        val nextVersionLabel = stringResource(
            Res.string.versions_label,
            nextVersionNumber(state.rows.map { it.version }),
        )
        FoldioVersionActionsSheet(
            versionLabel = selectedVersionLabel,
            nextVersionLabel = nextVersionLabel,
            timestamp = selectedRow?.timestamp.orEmpty(),
            deviceName = selectedRow?.deviceName ?: unknownDeviceFallback,
            sizeLabel = selectedRow?.sizeLabel.orEmpty(),
            deviceKind = selectedRow?.deviceKind
                ?: com.plcoding.foldio.core.designsystem.components.VersionDeviceKind.OTHER,
            isPinned = selected.isPinned,
            isCurrent = selected.isCurrent,
            isOnline = !state.isOffline,
            canDelete = !selected.isPinned && !selected.isCurrent,
            // Device-test #2: gate mutating actions while a network call is
            // already in flight against the selected row.
            isOperating = state.isVersionOperating(selected.id),
            onView = { onAction(FileVersionsAction.OnViewVersion(selected)) },
            onDownload = { onAction(FileVersionsAction.OnDownloadVersion(selected)) },
            onRestore = { onAction(FileVersionsAction.OnRestoreVersion(selected)) },
            onTogglePin = { onAction(FileVersionsAction.OnTogglePin(selected)) },
            onDelete = { onAction(FileVersionsAction.OnDeleteVersion(selected)) },
            onDismiss = { onAction(FileVersionsAction.DismissSheet) },
            sheetState = sheetState,
        )
    }

    if (state.showCleanupConfirm) {
        // Issue 6: plural-aware body driven by the deletable count.
        val deletableCount = state.cleanupDeletableCount
        val cleanupBody = if (deletableCount == 1) {
            stringResource(Res.string.versions_cleanup_dialog_body_one)
        } else {
            stringResource(Res.string.versions_cleanup_dialog_body, deletableCount)
        }
        FoldioDialog(
            title = stringResource(Res.string.versions_cleanup_dialog_title),
            body = cleanupBody,
            confirmText = stringResource(Res.string.versions_cleanup_dialog_confirm),
            cancelText = stringResource(Res.string.versions_cleanup_dialog_cancel),
            kind = FoldioDialogKind.DESTRUCTIVE,
            isConfirmLoading = state.isCleanupInflight,
            onConfirm = { onAction(FileVersionsAction.ConfirmBulkCleanup) },
            onCancel = { onAction(FileVersionsAction.DismissCleanupConfirm) },
        )
    }

    // Issue 2: restore confirmation dialog (Figma 1870:12669) — RESTORE kind
    // (primary-blue plate + backup-restore glyph), STACKED layout, ghost Cancel.
    val restoreConfirm = state.restoreConfirmVersion
    if (restoreConfirm != null) {
        val selectedVN = stringResource(Res.string.versions_label, restoreConfirm.versionNumber)
        val nextVN = stringResource(
            Res.string.versions_label,
            nextVersionNumber(state.rows.map { it.version }),
        )
        FoldioDialog(
            title = stringResource(Res.string.versions_restore_dialog_title, selectedVN),
            body = stringResource(Res.string.versions_restore_dialog_body, nextVN, selectedVN),
            confirmText = stringResource(Res.string.versions_restore_dialog_confirm, nextVN),
            cancelText = stringResource(Res.string.versions_restore_dialog_cancel),
            kind = FoldioDialogKind.RESTORE,
            layout = FoldioDialogLayout.STACKED,
            cancelButtonVariant = FoldioDialogCancelVariant.GHOST,
            isConfirmLoading = restoreConfirm.id in state.pendingRestoreIds,
            onConfirm = { onAction(FileVersionsAction.ConfirmRestore) },
            onCancel = { onAction(FileVersionsAction.DismissRestoreConfirm) },
        )
    }

    // Issue 7: delete confirmation dialog (Figma 1870:12704) — DESTRUCTIVE kind,
    // HORIZONTAL layout, ghost Cancel. Looks up the row for its timestamp +
    // device name (with the unknown-device fallback).
    val deleteConfirm = state.deleteConfirmVersion
    if (deleteConfirm != null) {
        val unknownDeviceFallback = stringResource(Res.string.versions_unknown_device)
        val deleteRow = state.rows.firstOrNull { it.version.id == deleteConfirm.id }
        val selectedVN = stringResource(Res.string.versions_label, deleteConfirm.versionNumber)
        FoldioDialog(
            title = stringResource(Res.string.versions_delete_dialog_title, selectedVN),
            body = stringResource(
                Res.string.versions_delete_dialog_body,
                selectedVN,
                deleteRow?.timestamp.orEmpty(),
                deleteRow?.deviceName ?: unknownDeviceFallback,
            ),
            confirmText = stringResource(Res.string.versions_delete_dialog_confirm),
            cancelText = stringResource(Res.string.versions_delete_dialog_cancel),
            kind = FoldioDialogKind.DESTRUCTIVE,
            layout = FoldioDialogLayout.HORIZONTAL,
            cancelButtonVariant = FoldioDialogCancelVariant.GHOST,
            isConfirmLoading = deleteConfirm.id in state.pendingDeleteIds,
            onConfirm = { onAction(FileVersionsAction.ConfirmDelete) },
            onCancel = { onAction(FileVersionsAction.DismissDeleteConfirm) },
        )
    }

    // Large-version "download first" guard (parity with the Files large-edit
    // dialog) — viewing a big, not-yet-downloaded version would pull it whole
    // into the warm cache during the SAF open. Confirm downloads it first.
    state.pendingLargeViewVersion?.let { largeVersion ->
        FoldioDialog(
            title = stringResource(Res.string.external_edit_large_title),
            body = stringResource(
                Res.string.external_view_large_body,
                formatFileSize(largeVersion.plaintextSize),
            ),
            confirmText = stringResource(Res.string.external_edit_large_download),
            cancelText = stringResource(Res.string.external_edit_large_cancel),
            kind = FoldioDialogKind.INFO,
            onConfirm = { onAction(FileVersionsAction.OnConfirmLargeViewDownload) },
            onCancel = { onAction(FileVersionsAction.OnDismissLargeViewDialog) },
        )
    }
}

@Composable
private fun FileVersionsTopBar(
    canBulkCleanup: Boolean,
    onBackClick: () -> Unit,
    onBulkCleanupClick: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    FoldioBrowseTopBar(
        // Issue 4: static title (no file name / "· Versions" suffix).
        title = stringResource(Res.string.versions_screen_title),
        variant = BrowseTopBarVariant.DEFAULT_LIST,
        onNavBack = onBackClick,
        actions = {
            IconButton(
                onClick = { menuOpen = true },
                enabled = canBulkCleanup,
                modifier = Modifier.testTag(TAG_OVERFLOW),
            ) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = null,
                )
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.versions_overflow_cleanup)) },
                    onClick = {
                        menuOpen = false
                        onBulkCleanupClick()
                    },
                    leadingIcon = {
                        Icon(imageVector = Icons.Filled.History, contentDescription = null)
                    },
                    // Issue 8: destructive entry — tint text + icon with
                    // colorScheme.error (#F24D4D, dark-theme resolved).
                    colors = MenuDefaults.itemColors(
                        textColor = MaterialTheme.colorScheme.error,
                        leadingIconColor = MaterialTheme.colorScheme.error,
                    ),
                )
            }
        },
    )
}

@Composable
private fun FileVersionsBody(
    state: FileVersionsState,
    innerPadding: PaddingValues,
    onAction: (FileVersionsAction) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding),
    ) {
        if (state.isOffline) {
            FoldioInlineCard(
                text = stringResource(Res.string.versions_offline_read_only_banner),
                kind = InlineCardKind.WARNING,
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag(TAG_OFFLINE_BANNER),
            )
        }
        if (state.errorBanner != null) {
            FoldioInlineCard(
                text = stringResource(Res.string.versions_error_load_failed_with_cache),
                kind = InlineCardKind.ERROR,
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag(TAG_ERROR_BANNER),
                onDismiss = { onAction(FileVersionsAction.DismissErrorBanner) },
            )
        }
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                state.isLoading && state.rows.isEmpty() -> SkeletonList()
                state.errorFullScreen != null && state.rows.isEmpty() -> {
                    FoldioErrorState(
                        message = stringResource(Res.string.versions_error_load_failed),
                        onRetry = { onAction(FileVersionsAction.Refresh) },
                        primaryActionText = stringResource(Res.string.versions_error_retry),
                        modifier = Modifier.testTag(TAG_ERROR_FULL),
                    )
                }
                // Issue 5: "All versions" header renders above the list ONLY in
                // the rows-render branch — hidden during skeleton + full-screen
                // error.
                else -> Column(modifier = Modifier.fillMaxSize()) {
                    FoldioListSectionHeader(
                        label = stringResource(Res.string.versions_all_versions_label),
                        modifier = Modifier.testTag(TAG_ALL_VERSIONS_HEADER),
                    )
                    VersionsList(
                        rows = state.rows,
                        enabled = !state.isOffline,
                        operatingIds = state.pendingPinSwitchIds +
                            state.pendingRestoreIds +
                            state.pendingDeleteIds,
                        onAction = onAction,
                    )
                }
            }
        }
    }
}

@Composable
private fun SkeletonList() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag(TAG_LOADING),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        repeat(3) {
            FoldioSkeletonRow()
        }
    }
}

@Composable
private fun VersionsList(
    rows: List<VersionRowState>,
    enabled: Boolean,
    operatingIds: Set<String>,
    onAction: (FileVersionsAction) -> Unit,
) {
    // F-2: resolve the device-name fallback once for the list — applied per row
    // when the VM forwarded a `null` deviceName (ERR-001). The composable layer
    // owns the locale-aware string; the VM stays Compose-free.
    val unknownDeviceFallback = stringResource(Res.string.versions_unknown_device)
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag(TAG_VERSIONS_LIST),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(rows, key = { it.version.id }) { row ->
            FoldioVersionRow(
                // EXT-2: row.versionLabel is now UiText (resolved here at the
                // Composable boundary). The DS atom signature remains
                // String-typed.
                versionLabel = row.versionLabel.asString(),
                timestamp = row.timestamp,
                deviceName = row.deviceName ?: unknownDeviceFallback,
                sizeLabel = row.sizeLabel,
                deviceKind = row.deviceKind,
                state = row.state,
                isPinned = row.isPinned,
                enabled = enabled,
                isOperating = row.version.id in operatingIds,
                onClick = { onAction(FileVersionsAction.OnRowClick(row.version)) },
                onTogglePin = { onAction(FileVersionsAction.OnTogglePin(row.version)) },
                onOpenActions = { onAction(FileVersionsAction.OnOpenActions(row.version)) },
                modifier = Modifier.testTag("version-row-${row.version.id}"),
            )
        }
    }

    // LazyColumn keys force a stable identity; no LaunchedEffect needed here
    // for first-paint scroll restoration. AC-005-004 (current-at-top) is a
    // data contract — the repo returns DESC by versionNumber.
}

/**
 * Compute the next version number (n+1 where n is the max currentVersion in
 * the list). Used for the Restore action's trailing "→ v{N+1}" hint per
 * Figma `version-actions-sheet` row 3.
 */
private fun nextVersionNumber(versions: List<Version>): Int {
    val maxNumber = versions.maxOfOrNull { it.versionNumber } ?: 0
    return maxNumber + 1
}

// testTag constants kept in one place for the audit's structural-diff path
// (`feedback_visual_loop_three_way_gate`).
private const val TAG_OVERFLOW = "FileVersions-overflow"
private const val TAG_OFFLINE_BANNER = "FileVersions-offline-banner"
private const val TAG_ERROR_BANNER = "FileVersions-error-banner"
private const val TAG_ERROR_FULL = "FileVersions-error-full"
private const val TAG_LOADING = "FileVersions-loading"
private const val TAG_VERSIONS_LIST = "FileVersions-list"
private const val TAG_ALL_VERSIONS_HEADER = "versions_all_header"
