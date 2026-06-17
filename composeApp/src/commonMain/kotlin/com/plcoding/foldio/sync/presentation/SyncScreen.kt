package com.plcoding.foldio.sync.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.components.BrowseTopBarVariant
import com.plcoding.foldio.core.designsystem.components.ConnectionPinState
import com.plcoding.foldio.core.designsystem.components.FileTypeIcon
import com.plcoding.foldio.core.designsystem.components.FoldioBrowseTopBar
import com.plcoding.foldio.core.designsystem.components.FoldioButtonSize
import com.plcoding.foldio.core.designsystem.components.FoldioConnectionPin
import com.plcoding.foldio.core.designsystem.components.FoldioDialog
import com.plcoding.foldio.core.designsystem.components.FoldioDialogCancelVariant
import com.plcoding.foldio.core.designsystem.components.FoldioDialogKind
import com.plcoding.foldio.core.designsystem.components.FoldioDialogLayout
import com.plcoding.foldio.core.designsystem.components.FoldioEmptyState
import com.plcoding.foldio.core.designsystem.components.FoldioGhostButton
import com.plcoding.foldio.core.designsystem.components.FoldioInlineCard
import com.plcoding.foldio.core.designsystem.components.FoldioListSectionHeader
import com.plcoding.foldio.core.designsystem.components.FoldioOperationsPill
import com.plcoding.foldio.core.designsystem.components.FoldioScaffold
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbar
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarKind
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarVisuals
import com.plcoding.foldio.core.designsystem.components.FoldioSyncErrorBanner
import com.plcoding.foldio.core.designsystem.components.HorizontalSpacer
import com.plcoding.foldio.core.designsystem.components.InlineCardKind
import com.plcoding.foldio.core.designsystem.components.OperationsPillState
import com.plcoding.foldio.core.designsystem.util.currentDeviceConfiguration
import com.plcoding.foldio.core.presentation.util.formatFileSize
import com.plcoding.foldio.core.designsystem.theme.extended
import com.plcoding.foldio.sync.domain.SyncStatus
import com.plcoding.foldio.core.presentation.uploadErrorCodeToUiText
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.sync_banner_offline
import foldio.composeapp.generated.resources.sync_banner_paused
import foldio.composeapp.generated.resources.sync_banner_wifi_only
import foldio.composeapp.generated.resources.sync_chip_all
import foldio.composeapp.generated.resources.sync_conflict_discard_a11y
import foldio.composeapp.generated.resources.sync_conflict_row_a11y
import foldio.composeapp.generated.resources.sync_conflict_supporting
import foldio.composeapp.generated.resources.sync_conflict_unknown_file
import foldio.composeapp.generated.resources.sync_conflicts_banner_plural
import foldio.composeapp.generated.resources.sync_conflicts_banner_singular
import foldio.composeapp.generated.resources.sync_conflicts_section
import foldio.composeapp.generated.resources.sync_conflicts_section_count
import foldio.composeapp.generated.resources.sync_status_conflict
import foldio.composeapp.generated.resources.sync_chip_conflicts
import foldio.composeapp.generated.resources.sync_chip_failed
import foldio.composeapp.generated.resources.sync_chip_queued
import foldio.composeapp.generated.resources.sync_chip_transferring
import foldio.composeapp.generated.resources.sync_failed_clear_all
import foldio.composeapp.generated.resources.sync_failed_clear_row_a11y
import foldio.composeapp.generated.resources.sync_failed_retry_all
import foldio.composeapp.generated.resources.sync_failed_row_retry_a11y
import foldio.composeapp.generated.resources.sync_failed_tap_to_retry
import foldio.composeapp.generated.resources.sync_download_failed_row_retry_a11y
import foldio.composeapp.generated.resources.sync_failed_section
import foldio.composeapp.generated.resources.sync_failed_section_count
import foldio.composeapp.generated.resources.sync_empty_no_conflicts_subtitle
import foldio.composeapp.generated.resources.sync_empty_no_conflicts_title
import foldio.composeapp.generated.resources.sync_empty_nothing_subtitle
import foldio.composeapp.generated.resources.sync_empty_nothing_title
import foldio.composeapp.generated.resources.sync_empty_nothing_to_sync_subtitle
import foldio.composeapp.generated.resources.sync_empty_nothing_to_sync_title
import foldio.composeapp.generated.resources.sync_empty_offline_title
import foldio.composeapp.generated.resources.sync_empty_synced_subtitle
import foldio.composeapp.generated.resources.sync_empty_synced_title
import foldio.composeapp.generated.resources.sync_cancel_upload_confirm
import foldio.composeapp.generated.resources.sync_cancel_upload_dialog_body
import foldio.composeapp.generated.resources.sync_cancel_upload_dialog_title
import foldio.composeapp.generated.resources.sync_cancel_upload_dismiss
import foldio.composeapp.generated.resources.sync_retry_upload_confirm
import foldio.composeapp.generated.resources.sync_retry_upload_dialog_body
import foldio.composeapp.generated.resources.sync_retry_upload_dialog_title
import foldio.composeapp.generated.resources.sync_retry_upload_dismiss
import foldio.composeapp.generated.resources.sync_retry_download_confirm
import foldio.composeapp.generated.resources.sync_retry_download_dialog_body
import foldio.composeapp.generated.resources.sync_retry_download_dialog_title
import foldio.composeapp.generated.resources.sync_retry_download_dismiss
import foldio.composeapp.generated.resources.sync_header_connecting
import foldio.composeapp.generated.resources.sync_header_error
import foldio.composeapp.generated.resources.sync_header_offline
import foldio.composeapp.generated.resources.sync_header_paused
import foldio.composeapp.generated.resources.sync_header_paused_wifi
import foldio.composeapp.generated.resources.sync_header_synced
import foldio.composeapp.generated.resources.sync_scope_chips_a11y
import foldio.composeapp.generated.resources.sync_status_indicator_a11y
import foldio.composeapp.generated.resources.sync_tab_title
import foldio.composeapp.generated.resources.sync_row_metadata_separator
import foldio.composeapp.generated.resources.sync_transfer_cancel
import foldio.composeapp.generated.resources.sync_transfer_cancel_a11y
import foldio.composeapp.generated.resources.sync_transfer_row_a11y
import foldio.composeapp.generated.resources.sync_transfer_row_metadata
import foldio.composeapp.generated.resources.sync_transferring_section
import foldio.composeapp.generated.resources.sync_transferring_section_count
import foldio.composeapp.generated.resources.sync_queued_section
import foldio.composeapp.generated.resources.sync_queued_section_count
import foldio.composeapp.generated.resources.sync_status_uploading
import foldio.composeapp.generated.resources.sync_status_queued
import foldio.composeapp.generated.resources.sync_status_item_error
import foldio.composeapp.generated.resources.sync_queued_row_a11y
import foldio.composeapp.generated.resources.sync_download_row_metadata
import foldio.composeapp.generated.resources.sync_download_status_downloading
import foldio.composeapp.generated.resources.sync_download_status_queued
import foldio.composeapp.generated.resources.sync_download_status_paused
import foldio.composeapp.generated.resources.sync_download_status_failed
import foldio.composeapp.generated.resources.sync_download_row_a11y
import foldio.composeapp.generated.resources.sync_download_state_row_a11y
import foldio.composeapp.generated.resources.sync_download_cancel_a11y
import foldio.composeapp.generated.resources.sync_refresh_status_to_version
import foldio.composeapp.generated.resources.sync_refresh_status
import foldio.composeapp.generated.resources.sync_refresh_row_to_version_a11y
import foldio.composeapp.generated.resources.sync_refresh_row_a11y
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/**
 * Stateless Sync tab body (W5a-1). Fully previewable — receives [state] and
 * dispatches [SyncAction]s; no ViewModel, no Koin, no side effects in the
 * composition body.
 *
 * Layout (top → bottom), all in a non-scrolling header zone above the body so
 * the status header stays anchored when the future list scrolls (AC-006-107):
 *  1. [FoldioBrowseTopBar] titled "Sync" (Figma `app-bar / browse` 1123:1636),
 *     owned by this screen's [FoldioScaffold] per `feedback_root_column_not_scaffold`
 *     — no bottom bar slot; App.kt owns chrome. The connection-pin + status
 *     label live in the bar's trailing `actions` slot (AC-006-107).
 *  2. Connectivity banner: PAUSED → Warning, OFFLINE → Error, ERROR → error
 *     banner with Retry (mutually exclusive — OFF-W5a-002).
 *  3. Scope chips (All / Transferring / Queued / Conflicts) with count badges.
 *  4. Body: the "Transferring" section (W5a-2) when there are active transfers
 *     and the chip allows it; otherwise the connectivity-aware empty body.
 *  5. A docked [FoldioOperationsPill] footer above the nav whenever there are
 *     transfers (AC-W5a-2-017..022). The root `Column` in `App.kt` owns the
 *     bottom nav — this screen owns only its own [FoldioScaffold] (ADR-003).
 */
@Composable
fun SyncScreen(
    state: SyncState,
    onAction: (SyncAction) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState? = null,
) {
    // The adaptive decision (single- vs two-column body + pill placement) is read
    // here from the active window's WindowSizeClass (ADR-008) and passed as an
    // explicit boolean into the stateless [SyncScreenContent]. `isWideScreen` is
    // true for MOBILE_LANDSCAPE / TABLET_PORTRAIT / TABLET_LANDSCAPE / DESKTOP.
    // Threading it as a PARAMETER (rather than reading currentWindowAdaptiveInfo
    // inside the content) keeps the body deterministically previewable + testable
    // — a @Preview / golden can drive the two-column path without a window context
    // (AND-W5a-4-001/002).
    SyncScreenContent(
        state = state,
        onAction = onAction,
        isWideScreen = currentDeviceConfiguration().isWideScreen,
        modifier = modifier,
        snackbarHostState = snackbarHostState,
    )
}

/**
 * Stateless Sync tab content (W5a-4). Receives the adaptive [isWideScreen]
 * decision as a parameter so it is fully previewable without a window context.
 * Wide → two-column body (left Transferring + Queued, right Conflicts + Failed)
 * with the pill docked bottom-right; otherwise the single-column phone body with
 * the full-width footer pill. The banner + scope chips span the full width above
 * the body in BOTH layouts.
 */
@Composable
fun SyncScreenContent(
    state: SyncState,
    onAction: (SyncAction) -> Unit,
    isWideScreen: Boolean,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState? = null,
) {
    // The destructive cancel and the failed-row retry are gated behind confirm
    // dialogs at the UI layer (a pending-target holder) so the VM contract stays
    // unchanged — confirm just dispatches the existing action. The dialog body's
    // displayName is resolved from the row that triggered it.
    var pendingCancel by remember { mutableStateOf<SyncCancelTarget?>(null) }
    var pendingRetry by remember { mutableStateOf<SyncRetryTarget?>(null) }

    // Intercept the cancel + retry actions before they reach the VM and open the
    // matching confirm dialog instead; every other action passes straight through.
    val gatedAction: (SyncAction) -> Unit = { action ->
        when (action) {
            is SyncAction.OnCancelTransfer -> {
                val name = state.transfers.firstOrNull { it.uploadId == action.uploadId }?.displayName
                pendingCancel = SyncCancelTarget(displayName = name.orEmpty(), action = action)
            }
            is SyncAction.OnRetryFailed -> {
                val name = state.failed.firstOrNull { it.uploadId == action.uploadId }?.displayName
                pendingRetry = SyncRetryTarget(displayName = name.orEmpty(), action = action)
            }
            is SyncAction.OnRetryDownload ->
                pendingRetry = SyncRetryTarget(displayName = action.displayName, action = action)
            else -> onAction(action)
        }
    }

    pendingCancel?.let { target ->
        FoldioDialog(
            title = stringResource(Res.string.sync_cancel_upload_dialog_title),
            body = stringResource(Res.string.sync_cancel_upload_dialog_body, target.displayName),
            confirmText = stringResource(Res.string.sync_cancel_upload_confirm),
            cancelText = stringResource(Res.string.sync_cancel_upload_dismiss),
            kind = FoldioDialogKind.DESTRUCTIVE,
            cancelButtonVariant = FoldioDialogCancelVariant.GHOST,
            layout = FoldioDialogLayout.STACKED,
            onConfirm = {
                onAction(target.action)
                pendingCancel = null
            },
            onCancel = { pendingCancel = null },
        )
    }

    pendingRetry?.let { target ->
        // The secondary "Cancel" button must actually cancel/clear the transfer
        // (not just dismiss): uploads → OnClearFailed, downloads → OnCancelDownload.
        val isDownload = target.action is SyncAction.OnRetryDownload
        val cancelAction = when (val a = target.action) {
            is SyncAction.OnRetryDownload -> SyncAction.OnCancelDownload(a.fileId)
            is SyncAction.OnRetryFailed -> SyncAction.OnClearFailed(a.uploadId)
            else -> null
        }
        FoldioDialog(
            title = stringResource(
                if (isDownload) Res.string.sync_retry_download_dialog_title
                else Res.string.sync_retry_upload_dialog_title,
            ),
            body = stringResource(
                if (isDownload) Res.string.sync_retry_download_dialog_body
                else Res.string.sync_retry_upload_dialog_body,
                target.displayName,
            ),
            confirmText = stringResource(
                if (isDownload) Res.string.sync_retry_download_confirm
                else Res.string.sync_retry_upload_confirm,
            ),
            cancelText = stringResource(
                if (isDownload) Res.string.sync_retry_download_dismiss
                else Res.string.sync_retry_upload_dismiss,
            ),
            kind = FoldioDialogKind.INFO,
            cancelButtonVariant = FoldioDialogCancelVariant.GHOST,
            layout = FoldioDialogLayout.STACKED,
            onConfirm = {
                onAction(target.action)
                pendingRetry = null
            },
            onCancel = {
                cancelAction?.let(onAction)
                pendingRetry = null
            },
        )
    }

    // Per-bucket section grouping (designer Ruling 1): each section's header must
    // match the rows beneath it. Uploading rows sit under "Transferring", Queued
    // rows under "Queued", Failed rows under "Failed". Compute each bucket once
    // from the already-split state lists.
    //  - ALL → stack each non-empty section (Transferring, then Queued, then Failed).
    //  - TRANSFERRING → only the Uploading rows.
    //  - QUEUED → only the Queued rows.
    //  - FAILED → only the Failed rows.
    val uploadingRows = when (state.selectedChip) {
        SyncScopeChip.ALL, SyncScopeChip.TRANSFERRING ->
            state.transfers.filter { it.status == SyncTransferStatus.Uploading }
        else -> emptyList()
    }
    val queuedRows = when (state.selectedChip) {
        SyncScopeChip.ALL, SyncScopeChip.QUEUED ->
            state.transfers.filter { it.status == SyncTransferStatus.Queued }
        else -> emptyList()
    }
    // ADR-018 unified transfers: download rows join the same Transferring /
    // Queued / Failed buckets as uploads. DOWNLOADING → Transferring;
    // QUEUED + PAUSED → Queued; FAILED → Failed. The chip filter mirrors the
    // upload split above so a chip narrows BOTH directions identically.
    val downloadingRows = when (state.selectedChip) {
        SyncScopeChip.ALL, SyncScopeChip.TRANSFERRING ->
            state.downloads.filter { it.state == SyncDownloadState.Downloading }
        else -> emptyList()
    }
    val queuedDownloadRows = when (state.selectedChip) {
        SyncScopeChip.ALL, SyncScopeChip.QUEUED ->
            state.downloads.filter {
                it.state == SyncDownloadState.Queued || it.state == SyncDownloadState.Paused
            }
        else -> emptyList()
    }
    // #282: in-flight pinned refreshes are active transfers — they join the
    // Transferring section alongside DOWNLOADING rows under the same chip filter.
    val refreshingRows = when (state.selectedChip) {
        SyncScopeChip.ALL, SyncScopeChip.TRANSFERRING -> state.refreshing
        else -> emptyList()
    }
    // AC-W5a-3-023: the FAILED chip filters the body to the Failed section only.
    // ALL stacks it below the other sections. Any other chip hides it.
    val failedRows = if (
        state.selectedChip == SyncScopeChip.ALL || state.selectedChip == SyncScopeChip.FAILED
    ) {
        state.failed
    } else {
        emptyList()
    }
    val failedDownloadRows = if (
        state.selectedChip == SyncScopeChip.ALL || state.selectedChip == SyncScopeChip.FAILED
    ) {
        state.downloads.filter { it.state == SyncDownloadState.Failed }
    } else {
        emptyList()
    }
    // AC-W5a-4-012: the CONFLICTS chip filters the body to the Conflicts section
    // only. ALL stacks it LAST (Transferring → Queued → Failed → Conflicts). Any
    // other chip hides it.
    val conflictRows = if (
        state.selectedChip == SyncScopeChip.ALL || state.selectedChip == SyncScopeChip.CONFLICTS
    ) {
        state.conflicts
    } else {
        emptyList()
    }
    val showBody = uploadingRows.isNotEmpty() || queuedRows.isNotEmpty() ||
        failedRows.isNotEmpty() || conflictRows.isNotEmpty() ||
        downloadingRows.isNotEmpty() || queuedDownloadRows.isNotEmpty() ||
        failedDownloadRows.isNotEmpty() || refreshingRows.isNotEmpty()

    FoldioScaffold(
        modifier = modifier,
        snackbarHostState = snackbarHostState,
        // WARN-2: retry-enqueue failures surface via SyncEvent.ShowError →
        // showSnackbar(FoldioSnackbarVisuals(kind = ERROR)). Route through the DS
        // FoldioSnackbar so the error chrome matches the rest of the app.
        // AC-W5p-B-048: foreground conflict-detected snackbar carries an
        // actionLabel ("Resolve"); wire it into the DS atom's SnackbarAction
        // slot so the button renders. `performAction()` resumes the
        // showSnackbar() call with SnackbarResult.ActionPerformed which the
        // host (HomeNavGraph) translates into navigation.
        snackbarContent = { data ->
            val kind = (data.visuals as? FoldioSnackbarVisuals)?.kind ?: FoldioSnackbarKind.INFO
            val actionLabel = data.visuals.actionLabel
            FoldioSnackbar(
                message = data.visuals.message,
                kind = kind,
                action = actionLabel?.let { label ->
                    com.plcoding.foldio.core.designsystem.components.SnackbarAction(
                        label = label,
                        onClick = { data.performAction() },
                    )
                },
            )
        },
        topBar = {
            FoldioBrowseTopBar(
                title = stringResource(Res.string.sync_tab_title),
                variant = BrowseTopBarVariant.DEFAULT_LIST,
                actions = {
                    SyncStatusIndicator(
                        status = state.status,
                        wifiOnly = state.wifiOnly,
                    )
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            SyncConnectivityBanner(
                status = state.status,
                wifiOnly = state.wifiOnly,
                onRetry = { onAction(SyncAction.OnRetryClick) },
            )

            SyncScopeChipsRow(
                state = state,
                onChipSelected = { onAction(SyncAction.OnChipSelected(it)) },
            )

            // sync-rows-spec §9 + designer Ruling 2: the pill summarizes work that
            // is ACTIVELY in progress or has FAILED. Queued-but-not-started is NOT
            // "in progress" — an all-queued state (active=0) must hide the pill.
            val pillVisible = state.combinedTransferringCount > 0 ||
                state.combinedFailedCount > 0

            // The body region fills the remaining height below the full-width
            // banner + chips. On wide screens it splits into two columns; the pill
            // docks bottom-right INSIDE this Box. On phones it is a single column
            // with the pill as a full-width footer below the body.
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                if (isWideScreen) {
                    // AC-W5a-4-018..023: two-column body. LEFT = in-flight work
                    // (Transferring + Queued); RIGHT = needs-attention (Conflicts +
                    // Failed). Banner + chips stay full-width above (not in a column).
                    SyncTwoPaneBody(
                        uploading = uploadingRows,
                        queued = queuedRows,
                        failed = failedRows,
                        conflicts = conflictRows,
                        downloading = downloadingRows,
                        queuedDownloads = queuedDownloadRows,
                        failedDownloads = failedDownloadRows,
                        refreshing = refreshingRows,
                        emptyState = { SyncEmptyBody(state = state) },
                        onAction = gatedAction,
                        modifier = Modifier.fillMaxSize(),
                    )
                    // AC-W5a-4-020: docked bottom-right, wrap-content (max ~360dp),
                    // 16dp end + bottom inset — NOT full width.
                    if (pillVisible) {
                        SyncTransfersPill(
                            state = state,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 16.dp, bottom = 16.dp)
                                .widthIn(max = 360.dp),
                        )
                    }
                } else {
                    // Phone single column: body fills the Box; the full-width footer
                    // pill is anchored to the bottom (unchanged from W5a-2/3).
                    if (showBody) {
                        // A single scrollable body so Transferring + Queued + Failed +
                        // Conflicts stack under ALL without nested scroll containers.
                        // Each section is keyed so a per-row change recomposes only
                        // the affected row (PERF-W5a-3-001 / AC-W5a-4-011).
                        SyncActivityBody(
                            uploading = uploadingRows,
                            queued = queuedRows,
                            failed = failedRows,
                            conflicts = conflictRows,
                            downloading = downloadingRows,
                            queuedDownloads = queuedDownloadRows,
                            failedDownloads = failedDownloadRows,
                            refreshing = refreshingRows,
                            // Phone bottom padding leaves room for the docked pill so
                            // the last row isn't occluded when transfers are active.
                            contentBottomPadding = if (pillVisible) 72.dp else 8.dp,
                            onAction = gatedAction,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        // The empty body's own title/subtitle Text nodes carry the
                        // semantics — no extra anchor needed on the container.
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            SyncEmptyBody(state = state)
                        }
                    }
                    if (pillVisible) {
                        SyncTransfersPill(
                            state = state,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * The single-column activity body: one [LazyColumn] stacking up to FOUR sections,
 * each with its OWN header bound to the bucket beneath it (designer Ruling 1):
 * "Transferring" ([uploading]), "Queued" ([queued]), "Failed" ([failed]), then
 * "Conflicts" ([conflicts]). Any list may be empty — the caller passes empty lists
 * to apply the chip filter. Keyed per row so a per-row change recomposes only the
 * affected row (PERF-W5a-3-001 / AC-W5a-4-011) and 10+ rows scroll jank-free.
 *
 * [contentBottomPadding] reserves space below the last row so the docked footer
 * pill (when transfers are active) does not occlude it.
 */
@Composable
private fun SyncActivityBody(
    uploading: List<SyncTransferRow>,
    queued: List<SyncTransferRow>,
    failed: List<SyncFailedRow>,
    conflicts: List<SyncConflictRow>,
    downloading: List<SyncDownloadRow>,
    queuedDownloads: List<SyncDownloadRow>,
    failedDownloads: List<SyncDownloadRow>,
    refreshing: List<SyncRefreshRow>,
    onAction: (SyncAction) -> Unit,
    modifier: Modifier = Modifier,
    contentBottomPadding: Dp = 8.dp,
) {
    // sync-rows-spec §1: body has 8dp top padding; cards are siblings with an
    // 8dp inter-row gap (`flex flex-col gap-8`). ADR-018: download rows interleave
    // into the SAME Transferring / Queued / Failed sections as uploads, rendered
    // after the upload rows of each bucket (direction-aware chrome per row).
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(top = 8.dp, bottom = contentBottomPadding),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        transferringSection(uploading, downloading, refreshing, onAction)
        queuedSection(queued, queuedDownloads, onAction)
        failedSection(failed, failedDownloads, onAction)
        conflictsSection(conflicts, onAction)
    }
}

/**
 * Two-column body for wide screens (AC-W5a-4-018..023). LEFT pane = the in-flight
 * work the user watches but doesn't act on (Transferring + Queued); RIGHT pane =
 * the items needing a decision/action (Conflicts + Failed). A 1dp `outlineVariant`
 * divider separates the two equal-weight panes. Each pane is its own [LazyColumn]
 * so the two scroll independently (no shared nested scroll). When BOTH panes are
 * empty, the whole region falls back to a single centred [emptyState] spanning the
 * full width (the all-synced state).
 */
@Composable
private fun SyncTwoPaneBody(
    uploading: List<SyncTransferRow>,
    queued: List<SyncTransferRow>,
    failed: List<SyncFailedRow>,
    conflicts: List<SyncConflictRow>,
    downloading: List<SyncDownloadRow>,
    queuedDownloads: List<SyncDownloadRow>,
    failedDownloads: List<SyncDownloadRow>,
    refreshing: List<SyncRefreshRow>,
    emptyState: @Composable () -> Unit,
    onAction: (SyncAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val leftEmpty = uploading.isEmpty() && queued.isEmpty() &&
        downloading.isEmpty() && queuedDownloads.isEmpty() && refreshing.isEmpty()
    val rightEmpty = conflicts.isEmpty() && failed.isEmpty() && failedDownloads.isEmpty()
    if (leftEmpty && rightEmpty) {
        // AC-W5a-4-019 empty-pane behaviour: both panes empty → one centred
        // all-synced empty state spanning the full content width.
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            emptyState()
        }
        return
    }

    Row(modifier = modifier.testTag("sync-two-pane-container")) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .testTag("sync-left-pane"),
            contentPadding = PaddingValues(top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            transferringSection(uploading, downloading, refreshing, onAction)
            queuedSection(queued, queuedDownloads, onAction)
        }
        // 1dp outlineVariant vertical divider, full body height (matches the
        // file-browser two-pane divider).
        Box(
            modifier = Modifier
                .width(1.dp)
                .fillMaxHeight()
                .testTag("sync-pane-divider")
                .background(MaterialTheme.colorScheme.outlineVariant),
        )
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .testTag("sync-right-pane"),
            contentPadding = PaddingValues(top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            conflictsSection(conflicts, onAction)
            failedSection(failed, failedDownloads, onAction)
        }
    }
}

/**
 * Transferring section — header bound to the active (Uploading + Downloading)
 * bucket (ADR-018). Upload rows render first, then download rows, each with
 * direction-aware chrome. Present only when at least one row exists in either
 * direction.
 */
private fun LazyListScope.transferringSection(
    uploading: List<SyncTransferRow>,
    downloading: List<SyncDownloadRow>,
    refreshing: List<SyncRefreshRow>,
    onAction: (SyncAction) -> Unit,
) {
    if (uploading.isEmpty() && downloading.isEmpty() && refreshing.isEmpty()) return
    item(key = "transferring-header") {
        SyncSectionHeader(
            label = stringResource(Res.string.sync_transferring_section),
            count = stringResource(
                Res.string.sync_transferring_section_count,
                uploading.size + downloading.size + refreshing.size,
            ),
        )
    }
    items(items = uploading, key = { "transfer-${it.uploadId}" }) { row ->
        SyncTransferItem(row = row, onAction = onAction)
    }
    items(items = downloading, key = { "download-${it.fileId}" }) { row ->
        SyncDownloadItem(row = row, onAction = onAction)
    }
    // #282: pinned-refresh rows trail the download rows in the same section.
    items(items = refreshing, key = { "refresh-${it.fileId}" }) { row ->
        SyncRefreshItem(row = row)
    }
}

/**
 * Queued section — header bound to the Queued bucket (NOT "Transferring"; a
 * "Transferring" header over queued rows is a semantic lie — Ruling 1).
 */
private fun LazyListScope.queuedSection(
    queued: List<SyncTransferRow>,
    queuedDownloads: List<SyncDownloadRow>,
    onAction: (SyncAction) -> Unit,
) {
    if (queued.isEmpty() && queuedDownloads.isEmpty()) return
    item(key = "queued-header") {
        SyncSectionHeader(
            label = stringResource(Res.string.sync_queued_section),
            count = stringResource(
                Res.string.sync_queued_section_count,
                queued.size + queuedDownloads.size,
            ),
        )
    }
    items(items = queued, key = { "queued-${it.uploadId}" }) { row ->
        SyncTransferItem(row = row, onAction = onAction)
    }
    items(items = queuedDownloads, key = { "queued-download-${it.fileId}" }) { row ->
        SyncDownloadItem(row = row, onAction = onAction)
    }
}

/**
 * AC-W5a-3-017: the entire Failed section (header + action chips + rows) is present
 * only when there is at least one failed row.
 *
 * DEVIATION (flag for Phase 6 audit): sync-rows-spec §8b draws the section header
 * as [colored dot + title] on the left with "Retry all" / "Clear all" links inline
 * on the right. We keep the existing FoldioListSectionHeader (title + count) plus a
 * separate action-chips row below — same affordances, simpler composition.
 */
private fun LazyListScope.failedSection(
    failed: List<SyncFailedRow>,
    failedDownloads: List<SyncDownloadRow>,
    onAction: (SyncAction) -> Unit,
) {
    if (failed.isEmpty() && failedDownloads.isEmpty()) return
    item(key = "failed-header") {
        SyncSectionHeader(
            label = stringResource(Res.string.sync_failed_section),
            count = stringResource(
                Res.string.sync_failed_section_count,
                failed.size + failedDownloads.size,
            ),
        )
    }
    // AC-W5a-3-013: "Retry all" + "Clear all" action chips below the header.
    // These operate on the failed UPLOAD rows (the durable pending_uploads
    // records). Failed downloads retry per-row (re-queue) and have no bulk
    // "clear" — they evict naturally — so the section chips stay upload-scoped;
    // shown only when there is at least one failed upload to act on.
    if (failed.isNotEmpty()) {
        item(key = "failed-actions") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
            ) {
                FoldioGhostButton(
                    text = stringResource(Res.string.sync_failed_retry_all),
                    onClick = { onAction(SyncAction.OnRetryAllFailed) },
                    size = FoldioButtonSize.XS,
                )
                HorizontalSpacer(width = 8.dp)
                // Designer polish: "Clear all" is destructive-intent — render its ghost
                // label in colorScheme.error (red), not neutral.
                FoldioGhostButton(
                    text = stringResource(Res.string.sync_failed_clear_all),
                    onClick = { onAction(SyncAction.OnClearAllFailed) },
                    size = FoldioButtonSize.XS,
                    contentColor = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
    items(items = failed, key = { "failed-${it.uploadId}" }) { row ->
        SyncFailedItem(row = row, onAction = onAction)
    }
    items(items = failedDownloads, key = { "failed-download-${it.fileId}" }) { row ->
        SyncDownloadItem(row = row, onAction = onAction)
    }
}

/**
 * AC-W5a-4-007..013: the read-only Conflicts section — present only when there is
 * at least one open conflict. A "Conflicts (N)" header (amber attention dot via
 * [SyncSectionHeader]) followed by the conflict rows, each keyed by `fileId`
 * (AC-W5a-4-011). No action chips, no progress bar, no per-row clear — read-only.
 */
private fun LazyListScope.conflictsSection(
    conflicts: List<SyncConflictRow>,
    onAction: (SyncAction) -> Unit,
) {
    if (conflicts.isEmpty()) return
    // AC-W5p-B-047 / design cache §5: a Warning inline-card sits above the
    // section header whenever at least one conflict is open. Same DS atom the
    // PAUSED / OFFLINE connectivity banners use — kind=WARNING (amber), not
    // ERROR (red), per the conflict-vs-failed colour contract documented in
    // SyncConflictItem.
    item(key = "conflicts-banner") {
        val bannerText = if (conflicts.size == 1) {
            stringResource(Res.string.sync_conflicts_banner_singular)
        } else {
            stringResource(Res.string.sync_conflicts_banner_plural, conflicts.size)
        }
        FoldioInlineCard(
            text = bannerText,
            kind = InlineCardKind.WARNING,
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .testTag("sync-conflicts-banner")
                .semantics { contentDescription = bannerText },
        )
    }
    item(key = "conflicts-header") {
        SyncSectionHeader(
            label = stringResource(Res.string.sync_conflicts_section),
            count = stringResource(Res.string.sync_conflicts_section_count, conflicts.size),
        )
    }
    items(items = conflicts, key = { "conflict-${it.fileId}" }) { row ->
        SyncConflictItem(row = row, onAction = onAction)
    }
}

/** Shared "{label} ({count})" section header used by every sync section. */
@Composable
private fun SyncSectionHeader(label: String, count: String) {
    FoldioListSectionHeader(
        label = label,
        trailing = {
            Text(
                text = count,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    )
}

/**
 * A single read-only Conflict card (AC-W5a-4-008/013, design cache Row 1.4). The
 * whole card is `clickable` (it LOOKS tappable — a future W5' deep-link) but the
 * tap dispatches [SyncAction.OnConflictClick], a no-op stub this wave. Renders:
 * the 48dp file-type icon, the file name (falling back to a generic label when not
 * yet resolved), the hardcoded "2 versions · tap to resolve" supporting line tinted
 * AMBER (`extended.warning`, unlike transferring/failed which stay neutral), and an
 * AMBER conflict [SyncBadge]. No progress bar, no Retry chip, no × clear.
 *
 * AMBER (not red) is load-bearing: a conflict needs a DECISION, a failure needs a
 * RETRY — the red `colorScheme.error` badge is reserved for the Failed row.
 */
@Composable
private fun SyncConflictItem(
    row: SyncConflictRow,
    onAction: (SyncAction) -> Unit,
) {
    // ERR-W5a-4-001: an unresolved (or empty-fileId) row shows a generic title
    // rather than a blank label — never crashes.
    val displayName = row.displayName.ifBlank {
        stringResource(Res.string.sync_conflict_unknown_file)
    }
    val supporting = stringResource(Res.string.sync_conflict_supporting)
    val rowDescription = stringResource(Res.string.sync_conflict_row_a11y, displayName)

    SyncRowCard(
        modifier = Modifier
            .testTag("sync-conflict-row")
            .clickable { onAction(SyncAction.OnConflictClick(row.fileId)) }
            .semantics { contentDescription = rowDescription },
    ) {
        SyncFileTypeIcon(displayName = displayName)
        HorizontalSpacer(width = 12.dp)
        SyncRowTextColumn(
            name = displayName,
            metadata = supporting,
            // Design cache Row 1.4: conflict rows tint the supporting line AMBER.
            metadataColor = MaterialTheme.colorScheme.extended.warning,
            modifier = Modifier.weight(1f),
        )
        HorizontalSpacer(width = 8.dp)
        // AMBER conflict badge — STATUS indicator, no tap. A dark (scrim) glyph
        // reads clearly on the amber fill; onPrimary (near-white) would be low
        // contrast (no flat extended.onWarning token to lean on — see SyncBadge).
        SyncBadge(
            icon = Icons.Default.ErrorOutline,
            background = MaterialTheme.colorScheme.extended.warning,
            contentDescription = stringResource(Res.string.sync_status_conflict),
            contentTint = MaterialTheme.colorScheme.scrim,
        )
        // Trailing × — one-tap, local-only discard (accept server, drop local
        // edit). The IconButton consumes its own tap so the outer row clickable
        // (OnConflictClick → resolution dialog) does not also fire.
        IconButton(
            onClick = { onAction(SyncAction.OnDiscardConflict(row.fileId)) },
            modifier = Modifier
                .size(24.dp)
                .testTag("sync-conflict-discard"),
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = stringResource(Res.string.sync_conflict_discard_a11y, displayName),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/**
 * A single Failed card (sync-rows-spec §5b): a 12dp-radius `surfaceContainer`
 * card holding the 48dp file-type icon, the file name, a `{folder} · {size} ·
 * {reason}` metadata line (the reason mapped from the persisted
 * [SyncFailedRow.errorCode] via `uploadErrorCodeToUiText()` — never crypto /
 * server-internal detail, SEC-W5a-3-002), then an outlined `↻ Retry` chip, a
 * red [SyncBadge], and a per-row `×` clear (dismisses this one failed upload —
 * deletes its durable record, same path as "Clear all"). Rows are restored from
 * the durable feed, so a row that survived a restart shows its real persisted
 * reason (ADR-017).
 */
@Composable
private fun SyncFailedItem(
    row: SyncFailedRow,
    onAction: (SyncAction) -> Unit,
) {
    // AC-W5a-3-003/008: map the persisted error CODE to a stable user-facing
    // string; null (or an unrecognized code) falls back to the generic
    // "Upload failed" copy inside uploadErrorCodeToUiText.
    val errorMessage = uploadErrorCodeToUiText(row.errorCode).asString()
    // The whole row is the retry target (no inline chip), so the subtitle carries
    // the canonical "Upload failed · tap to retry" prompt; the mapped error still
    // feeds the a11y description so screen-reader users hear the reason.
    val metadata = stringResource(Res.string.sync_failed_tap_to_retry)
    val rowDescription =
        stringResource(Res.string.sync_failed_row_retry_a11y, row.displayName)

    SyncRowCard(
        modifier = Modifier
            .testTag("sync-failed-row")
            // Whole-row tap → retry-confirm dialog → existing OnRetryFailed. The
            // × clear stays a separate affordance.
            .clickable { onAction(SyncAction.OnRetryFailed(row.uploadId)) }
            .semantics { contentDescription = rowDescription },
    ) {
        SyncFileTypeIcon(displayName = row.displayName)
        HorizontalSpacer(width = 12.dp)
        SyncRowTextColumn(
            name = row.displayName,
            // Subtitle is the error/red "Upload failed · tap to retry" prompt.
            metadata = metadata,
            metadataColor = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f),
        )
        HorizontalSpacer(width = 8.dp)
        SyncBadge(
            icon = Icons.Default.ErrorOutline,
            background = MaterialTheme.colorScheme.error,
            contentDescription = stringResource(Res.string.sync_status_item_error),
        )
        // Per-row × clear: dismiss a single failed upload (deletes its durable
        // pending_uploads record + temp cipher file, same path as Clear all).
        IconButton(
            onClick = { onAction(SyncAction.OnClearFailed(row.uploadId)) },
            modifier = Modifier.size(24.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = stringResource(Res.string.sync_failed_clear_row_a11y),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/**
 * A single Transferring card. Two variants by [SyncTransferRow.status] (ADR-017):
 *
 *  - **Uploading** (sync-rows-spec §4): a `{folder} · {size} · {percent}%`
 *    metadata line, a blue upload [SyncBadge] (STATUS, not an action), the ×
 *    cancel [IconButton], and a 3dp determinate progress bar flush to the card's
 *    bottom edge.
 *  - **Queued** (ENQUEUED/BLOCKED Worker — the durable state the live-only feed
 *    could never surface): a `{folder} · {size} · Queued` metadata line, a
 *    neutral cloud-queue badge, the × cancel, and NO progress bar (no active
 *    fraction). sync-rows-spec does not draw a dedicated Queued card, so per the
 *    lead's instruction we reuse the file-list-item card with a "Queued" tail and
 *    no progress treatment.
 *
 * `Failed` never reaches here — it is split into the Failed section.
 */
@Composable
private fun SyncTransferItem(
    row: SyncTransferRow,
    onAction: (SyncAction) -> Unit,
) {
    val isQueued = row.status == SyncTransferStatus.Queued
    val percent = (row.progressFraction * 100).roundToInt().coerceIn(0, 100)
    val tail = if (isQueued) {
        stringResource(Res.string.sync_status_queued)
    } else {
        stringResource(Res.string.sync_transfer_row_metadata, percent)
    }
    val metadata = syncRowMetadata(
        folderName = row.folderName,
        sizeBytes = row.sizeBytes,
        tail = tail,
    )
    val rowDescription = if (isQueued) {
        stringResource(Res.string.sync_queued_row_a11y, row.displayName)
    } else {
        stringResource(Res.string.sync_transfer_row_a11y, row.displayName, percent)
    }
    val cancelDescription = stringResource(Res.string.sync_transfer_cancel_a11y, row.displayName)

    SyncRowCard(
        // sync-rows-spec §6: the progress bar is pinned flush to the card's bottom
        // edge. A Queued row has no active fraction, so it gets no progress bar.
        bottomBar = if (isQueued) {
            null
        } else {
            { SyncRowProgressBar(fraction = row.progressFraction) }
        },
        modifier = Modifier.semantics { contentDescription = rowDescription },
    ) {
        SyncFileTypeIcon(displayName = row.displayName)
        HorizontalSpacer(width = 12.dp)
        SyncRowTextColumn(
            name = row.displayName,
            metadata = metadata,
            metadataColor = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        HorizontalSpacer(width = 8.dp)
        if (isQueued) {
            // Neutral queued badge — waiting, not actively uploading.
            SyncBadge(
                icon = Icons.Default.CloudQueue,
                background = MaterialTheme.colorScheme.onSurfaceVariant,
                contentDescription = stringResource(Res.string.sync_status_queued),
            )
        } else {
            // sync-rows-spec §4a: blue uploading badge — STATUS, no tap handler.
            SyncBadge(
                icon = Icons.Default.Upload,
                background = MaterialTheme.colorScheme.primary,
                contentDescription = stringResource(Res.string.sync_status_uploading),
            )
        }
        // sync-rows-spec §4b: × cancel action (cancels a queued OR uploading row).
        IconButton(
            onClick = { onAction(SyncAction.OnCancelTransfer(row.uploadId)) },
            modifier = Modifier.size(24.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = cancelDescription,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/**
 * A single Download card (ADR-018 unified transfers — the ⬇ mirror of
 * [SyncTransferItem]). Same card chrome; the only direction-aware differences are
 * the badge glyph (a download arrow), the status tail, and the per-state
 * affordances:
 *
 *  - **Downloading** — `{size} · {percent}%` tail, blue download badge, × cancel,
 *    and a 3dp determinate progress bar flush to the card bottom.
 *  - **Queued / Paused** — `{size} · Queued|Paused` tail, neutral badge, × cancel,
 *    no progress bar (no active fraction).
 *  - **Failed** — `{size} · Download failed` tail, red error badge, an outlined
 *    `↻ Retry` chip (re-queues the same version), and a × clear.
 *
 * Downloads have no folder context in [SyncDownloadRow] (they originate from a
 * file id, not a destination folder), so the metadata line drops the folder
 * segment. `COMPLETED` never reaches here — the VM filters it out (it surfaces on
 * the Offline Files screen instead).
 */
@Composable
private fun SyncDownloadItem(
    row: SyncDownloadRow,
    onAction: (SyncAction) -> Unit,
) {
    val isDownloading = row.state == SyncDownloadState.Downloading
    val isFailed = row.state == SyncDownloadState.Failed
    val percent = (row.progressFraction * 100).roundToInt().coerceIn(0, 100)
    val tail = when (row.state) {
        SyncDownloadState.Downloading ->
            stringResource(Res.string.sync_download_row_metadata, percent)
        SyncDownloadState.Queued -> stringResource(Res.string.sync_download_status_queued)
        SyncDownloadState.Paused -> stringResource(Res.string.sync_download_status_paused)
        SyncDownloadState.Failed -> stringResource(Res.string.sync_download_status_failed)
    }
    val metadata = syncRowMetadata(
        folderName = null,
        sizeBytes = row.sizeBytes,
        tail = tail,
    )
    val rowDescription = if (isFailed) {
        stringResource(Res.string.sync_download_failed_row_retry_a11y, row.displayName)
    } else if (isDownloading) {
        stringResource(Res.string.sync_download_row_a11y, row.displayName, percent)
    } else {
        stringResource(Res.string.sync_download_state_row_a11y, row.displayName, tail)
    }
    val cancelDescription =
        stringResource(Res.string.sync_download_cancel_a11y, row.displayName)

    SyncRowCard(
        // Downloading rows pin the progress bar to the bottom edge; every other
        // state has no active fraction and gets no bar.
        bottomBar = if (isDownloading) {
            { SyncRowProgressBar(fraction = row.progressFraction) }
        } else {
            null
        },
        modifier = Modifier
            .testTag("sync-download-row")
            // A FAILED download row is whole-row tap-to-retry (no inline chip) →
            // existing OnRetryDownload. Other states are not row-tappable.
            .then(
                if (isFailed) {
                    Modifier.clickable {
                        onAction(
                            SyncAction.OnRetryDownload(row.fileId, row.versionId, row.displayName),
                        )
                    }
                } else {
                    Modifier
                },
            )
            .semantics { contentDescription = rowDescription },
    ) {
        SyncFileTypeIcon(displayName = row.displayName)
        HorizontalSpacer(width = 12.dp)
        SyncRowTextColumn(
            name = row.displayName,
            metadata = metadata,
            metadataColor = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        HorizontalSpacer(width = 8.dp)
        if (isFailed) {
            // Retry is the whole-row tap (no inline chip); the badge is STATUS only.
            SyncBadge(
                icon = Icons.Default.ErrorOutline,
                background = MaterialTheme.colorScheme.error,
                contentDescription = stringResource(Res.string.sync_download_status_failed),
            )
        } else if (isDownloading) {
            // Blue download badge — STATUS, no tap (mirrors the upload badge).
            SyncBadge(
                icon = Icons.Default.Download,
                background = MaterialTheme.colorScheme.primary,
                contentDescription = stringResource(Res.string.sync_download_status_downloading),
            )
        } else {
            // Queued / Paused — neutral waiting badge.
            SyncBadge(
                icon = Icons.Default.CloudQueue,
                background = MaterialTheme.colorScheme.onSurfaceVariant,
                contentDescription = tail,
            )
        }
        // × cancel (Downloading / Queued / Paused) or × clear (Failed) — both route
        // to cancelDownload, which aborts + drops partial bytes. The row leaves on
        // the next observeDownloads() emission.
        IconButton(
            onClick = { onAction(SyncAction.OnCancelDownload(row.fileId)) },
            modifier = Modifier.size(24.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = cancelDescription,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/**
 * A single in-flight pinned-refresh row (#282). Indeterminate bar (refresh is
 * atomic, no fraction) + STATUS-only badge — not user-cancellable since the old
 * version stays readable throughout.
 */
@Composable
private fun SyncRefreshItem(row: SyncRefreshRow) {
    val tail = if (row.versionNumber != null) {
        stringResource(Res.string.sync_refresh_status_to_version, row.versionNumber)
    } else {
        stringResource(Res.string.sync_refresh_status)
    }
    val metadata = syncRowMetadata(
        folderName = null,
        sizeBytes = null,
        tail = tail,
    )
    val rowDescription = if (row.versionNumber != null) {
        stringResource(Res.string.sync_refresh_row_to_version_a11y, row.displayName, row.versionNumber)
    } else {
        stringResource(Res.string.sync_refresh_row_a11y, row.displayName)
    }

    SyncRowCard(
        // Indeterminate bar — a refresh streams no bytes, so there is no fraction.
        bottomBar = { SyncRowIndeterminateBar() },
        modifier = Modifier
            .testTag("sync-refresh-row")
            .semantics { contentDescription = rowDescription },
    ) {
        SyncFileTypeIcon(displayName = row.displayName)
        HorizontalSpacer(width = 12.dp)
        SyncRowTextColumn(
            name = row.displayName,
            metadata = metadata,
            metadataColor = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        HorizontalSpacer(width = 8.dp)
        // Blue refresh badge — STATUS only, no tap (mirrors the download badge).
        SyncBadge(
            icon = Icons.Default.Refresh,
            background = MaterialTheme.colorScheme.primary,
            contentDescription = tail,
        )
    }
}

/** Indeterminate variant of [SyncRowProgressBar] — a refresh has no fraction to fill (#282). */
@Composable
private fun SyncRowIndeterminateBar() {
    LinearProgressIndicator(
        modifier = Modifier
            .fillMaxWidth()
            .height(3.dp),
        color = MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.surfaceVariant,
    )
}

/**
 * Shared sync-row card chrome (sync-rows-spec §1): a 12dp-radius
 * `surfaceContainer` card, 72dp tall, with 16dp horizontal / 12dp vertical inner
 * padding. [content] is laid out in a center-aligned `Row` (the icon + text +
 * trailing affordances). [bottomBar], when supplied, is drawn flush to the card's
 * bottom edge inside the clip region (the transfer progress bar). The card clips
 * its children so the bottom bar reads as a filling bottom border.
 */
@Composable
private fun SyncRowCard(
    modifier: Modifier = Modifier,
    bottomBar: (@Composable () -> Unit)? = null,
    content: @Composable RowScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .heightIn(min = 72.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            content()
        }
        if (bottomBar != null) {
            Box(modifier = Modifier.align(Alignment.BottomStart)) {
                bottomBar()
            }
        }
    }
}

/** The 48dp / 22dp / 10dp-radius file-type square used by every sync row (§2). */
@Composable
private fun SyncFileTypeIcon(displayName: String) {
    FileTypeIcon(
        isFolder = false,
        extension = displayName.substringAfterLast('.', missingDelimiterValue = ""),
        containerSize = 48.dp,
        glyphSize = 22.dp,
        shape = RoundedCornerShape(10.dp),
    )
}

/** Title (onSurface) + metadata line, both single-line ellipsis (§3). */
@Composable
private fun SyncRowTextColumn(
    name: String,
    metadata: String,
    metadataColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = metadata,
            style = MaterialTheme.typography.bodyMedium,
            color = metadataColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * The sync-row "sync-badge": a 20dp filled circle with a 12dp glyph
 * (sync-rows-spec §4a / §5b). Blue (`primary`) = uploading STATUS; red (`error`)
 * = failed; amber (`extended.warning`) = conflict. Purely a status indicator —
 * the caller wires no tap.
 *
 * [contentTint] colours the glyph and defaults to `onPrimary` (a near-white that
 * reads on the blue/red fills). The amber conflict fill needs a DARK glyph for
 * legible contrast on `#F5A623` — `FoldioExtendedColors` is intentionally FLAT
 * (no `extended.onWarning` token exists), so the conflict call-site passes
 * `colorScheme.scrim` (near-black) explicitly rather than inventing a token.
 */
@Composable
private fun SyncBadge(
    icon: ImageVector,
    background: Color,
    contentDescription: String,
    contentTint: Color = MaterialTheme.colorScheme.onPrimary,
) {
    Box(
        modifier = Modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = contentTint,
            modifier = Modifier.size(12.dp),
        )
    }
}

/**
 * The 3dp determinate progress bar pinned to a transfer card's bottom edge
 * (sync-rows-spec §6): full card width, square ends, `surfaceVariant` track with
 * a `primary` fill proportional to [fraction].
 */
@Composable
private fun SyncRowProgressBar(fraction: Float) {
    val clamped = fraction.coerceIn(0f, 1f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(3.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(clamped)
                .height(3.dp)
                .background(MaterialTheme.colorScheme.primary),
        )
    }
}

/**
 * Build the `{folder} · {size} · {tail}` metadata line (sync-rows-spec §3),
 * omitting any segment whose data is absent so the row never renders "null" or a
 * stray "·". [folderName] is dropped when null (root upload / unresolved);
 * [sizeBytes] is dropped when null. The [tail] (percent / reason) is always
 * present. Segments are joined with " · " (U+00B7).
 */
@Composable
private fun syncRowMetadata(
    folderName: String?,
    sizeBytes: Long?,
    tail: String,
): String {
    val separator = stringResource(Res.string.sync_row_metadata_separator)
    val segments = buildList {
        folderName?.takeIf { it.isNotBlank() }?.let(::add)
        sizeBytes?.let { add(formatFileSize(it)) }
        add(tail)
    }
    return segments.joinToString(separator)
}

/**
 * Docked footer pill summarising the batch (AC-W5a-2-017..021). State is
 * derived from the live counts: failures flip it to the failure / partial
 * variant, otherwise ACTIVE shows the sync progress. The pill's own
 * `bodyMedium` label carries its semantics, so no contentDescription override.
 * `onClick` is a no-op placeholder (tap-to-detail is W5a-5 — OOS-004).
 *
 * Closes DEV-W5a-2-001: the [FoldioOperationsPill] ACTIVE variant now renders
 * sync-rows-spec §9 copy "Syncing {active} of {total} items" — the first number
 * is the in-progress/transferring count (because we pass a non-zero `totalCount`)
 * — and the failure variant renders "{done} of {total} done · {failed} failed".
 */
@Composable
private fun SyncTransfersPill(
    state: SyncState,
    modifier: Modifier = Modifier,
) {
    // ADR-018: the pill summarises BOTH directions (uploads + downloads) via the
    // combined counts, so "Syncing N items" / the failure copy reflects all
    // in-flight transfers, not just uploads.
    val pillState = when {
        state.combinedFailedCount > 0 && state.combinedTransferringCount == 0 ->
            OperationsPillState.HAS_FAILURES
        state.combinedFailedCount > 0 -> OperationsPillState.PARTIAL_FAILURE
        else -> OperationsPillState.ACTIVE
    }
    // The pill's total counts every surviving in-flight transfer row in both
    // directions (uploads' total + the download rows). Conflicts are NOT a
    // transfer, so they stay out of the pill's denominator.
    val pillTotal = state.transfersTotalCount + state.downloads.size
    FoldioOperationsPill(
        state = pillState,
        activeCount = state.combinedTransferringCount,
        onClick = {},
        // ADR-017 retired the Done state: a completed upload deletes its durable
        // row and leaves the feed, so there is no surviving "done" count to show.
        // The failure-variant copy "{done} of {total} done · {failed} failed"
        // therefore reads "0 of N done" — only the surviving (active + failed)
        // rows are counted. (FLAG for team-lead: the §9 failure copy assumed a
        // done count that the durable model no longer tracks.)
        doneCount = 0,
        totalCount = pillTotal,
        failedCount = state.combinedFailedCount,
        modifier = modifier,
    )
}

/**
 * Connection-pin + status label rendered in the browse top bar's trailing
 * `actions` slot (AC-006-107). The pin only renders for non-healthy states
 * (RECONNECTING / OFFLINE per [ConnectionPinState]); for SYNCED the label
 * colour (green) carries the "up to date" cue.
 *
 * Confined to this composable so a status-only change doesn't recompose the
 * chip row or the empty body (PERF-W5a-002).
 */
@Composable
private fun SyncStatusIndicator(
    status: SyncStatus,
    wifiOnly: Boolean,
) {
    val label = when (status) {
        SyncStatus.CONNECTING -> stringResource(Res.string.sync_header_connecting)
        SyncStatus.SYNCED -> stringResource(Res.string.sync_header_synced)
        SyncStatus.PAUSED -> if (wifiOnly) {
            stringResource(Res.string.sync_header_paused_wifi)
        } else {
            stringResource(Res.string.sync_header_paused)
        }
        SyncStatus.ERROR -> stringResource(Res.string.sync_header_error)
        SyncStatus.OFFLINE -> stringResource(Res.string.sync_header_offline)
    }
    val pinState = when (status) {
        SyncStatus.CONNECTING -> ConnectionPinState.RECONNECTING
        SyncStatus.OFFLINE -> ConnectionPinState.OFFLINE
        SyncStatus.ERROR -> ConnectionPinState.OFFLINE
        SyncStatus.PAUSED -> ConnectionPinState.RECONNECTING
        SyncStatus.SYNCED -> ConnectionPinState.HIDDEN
    }
    val labelColor = when (status) {
        SyncStatus.SYNCED -> MaterialTheme.colorScheme.extended.success
        SyncStatus.ERROR, SyncStatus.OFFLINE -> MaterialTheme.colorScheme.error
        SyncStatus.PAUSED -> MaterialTheme.colorScheme.extended.warning
        SyncStatus.CONNECTING -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val indicatorDescription = stringResource(Res.string.sync_status_indicator_a11y, label)

    Row(
        modifier = Modifier
            .padding(end = 12.dp)
            .semantics { contentDescription = indicatorDescription },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FoldioConnectionPin(state = pinState)
        if (pinState != ConnectionPinState.HIDDEN) {
            HorizontalSpacer(width = 8.dp)
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = labelColor,
        )
    }
}

/**
 * The single connectivity banner for the current status (mutually exclusive —
 * OFF-W5a-002). PAUSED → Warning inline-card (Wi-Fi-only vs generic copy),
 * OFFLINE → Error inline-card, ERROR → [FoldioSyncErrorBanner] with Retry.
 * All other states render nothing.
 */
@Composable
private fun SyncConnectivityBanner(
    status: SyncStatus,
    wifiOnly: Boolean,
    onRetry: () -> Unit,
) {
    when (status) {
        SyncStatus.PAUSED -> {
            val pausedText = if (wifiOnly) {
                stringResource(Res.string.sync_banner_wifi_only)
            } else {
                stringResource(Res.string.sync_banner_paused)
            }
            FoldioInlineCard(
                text = pausedText,
                kind = InlineCardKind.WARNING,
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .semantics { contentDescription = pausedText },
            )
        }
        SyncStatus.OFFLINE -> {
            val offlineText = stringResource(Res.string.sync_banner_offline)
            FoldioInlineCard(
                text = offlineText,
                kind = InlineCardKind.ERROR,
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .semantics { contentDescription = offlineText },
            )
        }
        // FoldioSyncErrorBanner carries its own body text + a labelled Retry
        // button (both read by screen readers), so no container anchor needed.
        SyncStatus.ERROR -> FoldioSyncErrorBanner(onRetry = onRetry)
        SyncStatus.CONNECTING, SyncStatus.SYNCED -> Unit
    }
}

/**
 * Status filter chips (sync-rows-spec §7). Every chip shows a count badge
 * INCLUDING zero ("All 5", "Transferring 2", "Queued 0", "Conflicts 1",
 * "Failed 0"); the Conflicts chip carries an amber attention dot and the Failed
 * chip a red one when their count > 0. Selected chip = `primary` fill with
 * `onPrimary` text; unselected = transparent + subtle outline + `onSurfaceVariant`.
 *
 * Built inline (not via the generic [com.plcoding.foldio.core.designsystem.components.FoldioSortChipsRow])
 * because the per-chip count badge + attention dot are sync-specific and don't
 * belong in the shared sort/filter chip.
 */
@Composable
private fun SyncScopeChipsRow(
    state: SyncState,
    onChipSelected: (SyncScopeChip) -> Unit,
) {
    val chipsDescription = stringResource(Res.string.sync_scope_chips_a11y)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .semantics { contentDescription = chipsDescription },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SyncScopeChip.entries.forEach { chip ->
            SyncScopeChipItem(
                label = chipLabel(chip),
                count = chipCount(chip, state),
                selected = chip == state.selectedChip,
                attentionDot = when (chip) {
                    SyncScopeChip.CONFLICTS ->
                        if (state.conflictsCount > 0) MaterialTheme.colorScheme.extended.warning else null
                    SyncScopeChip.FAILED ->
                        if (state.combinedFailedCount > 0) MaterialTheme.colorScheme.error else null
                    else -> null
                },
                onClick = { onChipSelected(chip) },
            )
        }
    }
}

/** A single status chip: blue fill when selected, label + always-on count badge,
 *  optional 6dp attention dot. */
@Composable
private fun SyncScopeChipItem(
    label: String,
    count: Int,
    selected: Boolean,
    attentionDot: Color?,
    onClick: () -> Unit,
) {
    val containerModifier = if (selected) {
        Modifier.background(MaterialTheme.colorScheme.primary)
    } else {
        Modifier.border(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f),
            shape = RoundedCornerShape(16.dp),
        )
    }
    val labelColor =
        if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant

    Row(
        modifier = Modifier
            .height(32.dp)
            .clip(RoundedCornerShape(16.dp))
            .then(containerModifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = labelColor,
        )
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = labelColor.copy(alpha = 0.75f),
        )
        if (attentionDot != null) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(attentionDot),
            )
        }
    }
}

@Composable
private fun chipLabel(chip: SyncScopeChip): String = when (chip) {
    SyncScopeChip.ALL -> stringResource(Res.string.sync_chip_all)
    SyncScopeChip.TRANSFERRING -> stringResource(Res.string.sync_chip_transferring)
    SyncScopeChip.QUEUED -> stringResource(Res.string.sync_chip_queued)
    SyncScopeChip.CONFLICTS -> stringResource(Res.string.sync_chip_conflicts)
    SyncScopeChip.FAILED -> stringResource(Res.string.sync_chip_failed)
}

private fun chipCount(chip: SyncScopeChip, state: SyncState): Int = when (chip) {
    // "All" = every tracked item across the live feeds: the durable upload feed
    // (uploading + queued + failed, covered by transfersTotalCount), the download
    // feed (ADR-018), and the open conflicts (W5a-4). All three feeds are disjoint
    // sets, so summing never double-counts. The badge renders the zero when all
    // are empty (spec §7c).
    SyncScopeChip.ALL -> state.combinedTotalCount
    SyncScopeChip.TRANSFERRING -> state.combinedTransferringCount
    SyncScopeChip.QUEUED -> state.combinedQueuedCount
    SyncScopeChip.CONFLICTS -> state.conflictsCount
    SyncScopeChip.FAILED -> state.combinedFailedCount
}

/**
 * The empty body shown while the Transferring section is empty. Selection +
 * connectivity pick the copy:
 *  - CONFLICTS chip → "No conflicts · All edits resolved." (AC-W5a-1-010)
 *  - OFFLINE / ERROR / PAUSED (any non-conflicts chip) → neutral "Nothing to
 *    sync right now" (AC-W5a-2-026..028) — we cannot claim "Everything's
 *    synced" while the connection is degraded.
 *  - SYNCED/CONNECTING, after at least one SYNCED → "Everything's synced" (AC-W5a-1-011)
 *  - SYNCED/CONNECTING, before the first SYNCED → "No syncs yet" (AC-W5a-1-012)
 *
 * Always renders content — never a blank surface (AC-W5a-1-013 / REL-W5a-001).
 */
@Composable
private fun SyncEmptyBody(state: SyncState) {
    data class EmptyCopy(
        val title: String,
        val subtitle: String?,
        val icon: ImageVector,
        val iconTint: Color? = null,
    )

    // OFFLINE gets its OWN empty body (grey tray glyph + "No files saved for
    // offline", no subtitle) — distinct from the generic ERROR/PAUSED degraded
    // "Nothing to sync" copy.
    val degraded = state.status == SyncStatus.ERROR || state.status == SyncStatus.PAUSED

    val copy = when {
        state.selectedChip == SyncScopeChip.CONFLICTS -> EmptyCopy(
            title = stringResource(Res.string.sync_empty_no_conflicts_title),
            subtitle = stringResource(Res.string.sync_empty_no_conflicts_subtitle),
            icon = Icons.Default.CheckCircle,
        )
        state.status == SyncStatus.OFFLINE -> EmptyCopy(
            title = stringResource(Res.string.sync_empty_offline_title),
            subtitle = null,
            icon = Icons.Default.Download,
            iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        degraded -> EmptyCopy(
            title = stringResource(Res.string.sync_empty_nothing_to_sync_title),
            subtitle = stringResource(Res.string.sync_empty_nothing_to_sync_subtitle),
            icon = Icons.Default.CloudQueue,
        )
        state.hasSyncedAtLeastOnce -> EmptyCopy(
            title = stringResource(Res.string.sync_empty_synced_title),
            subtitle = stringResource(Res.string.sync_empty_synced_subtitle),
            // Green cloud-with-check — "everything is up to date" cue.
            icon = Icons.Default.CloudDone,
            iconTint = MaterialTheme.colorScheme.extended.success,
        )
        else -> EmptyCopy(
            title = stringResource(Res.string.sync_empty_nothing_title),
            subtitle = stringResource(Res.string.sync_empty_nothing_subtitle),
            icon = Icons.Default.CloudQueue,
        )
    }

    FoldioEmptyState(
        message = copy.title,
        subtitle = copy.subtitle,
        icon = copy.icon,
        iconTint = copy.iconTint,
    )
}

/** UI-only holder for a pending cancel-upload confirm dialog. */
private data class SyncCancelTarget(
    val displayName: String,
    val action: SyncAction.OnCancelTransfer,
)

/** UI-only holder for a pending retry confirm dialog (upload or download [action]). */
private data class SyncRetryTarget(
    val displayName: String,
    val action: SyncAction,
)
