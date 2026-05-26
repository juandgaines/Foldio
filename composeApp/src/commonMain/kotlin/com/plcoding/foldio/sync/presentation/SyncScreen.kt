package com.plcoding.foldio.sync.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.components.BrowseTopBarVariant
import com.plcoding.foldio.core.designsystem.components.ConnectionPinState
import com.plcoding.foldio.core.designsystem.components.FileTypeIcon
import com.plcoding.foldio.core.designsystem.components.FoldioBrowseTopBar
import com.plcoding.foldio.core.designsystem.components.FoldioButtonSize
import com.plcoding.foldio.core.designsystem.components.FoldioConnectionPin
import com.plcoding.foldio.core.designsystem.components.FoldioEmptyState
import com.plcoding.foldio.core.designsystem.components.FoldioGhostButton
import com.plcoding.foldio.core.designsystem.components.FoldioInlineCard
import com.plcoding.foldio.core.designsystem.components.FoldioListSectionHeader
import com.plcoding.foldio.core.designsystem.components.FoldioOperationsPill
import com.plcoding.foldio.core.designsystem.components.FoldioProgressBarFullWidth
import com.plcoding.foldio.core.designsystem.components.FoldioScaffold
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbar
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarKind
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarVisuals
import com.plcoding.foldio.core.designsystem.components.FoldioSortChipsRow
import com.plcoding.foldio.core.designsystem.components.FoldioSyncErrorBanner
import com.plcoding.foldio.core.designsystem.components.HorizontalSpacer
import com.plcoding.foldio.core.designsystem.components.InlineCardKind
import com.plcoding.foldio.core.designsystem.components.ItemSyncStatus
import com.plcoding.foldio.core.designsystem.components.OperationsPillState
import com.plcoding.foldio.core.designsystem.components.SyncStatusIndicator
import com.plcoding.foldio.core.designsystem.components.VerticalSpacer
import com.plcoding.foldio.core.designsystem.theme.extended
import com.plcoding.foldio.sync.domain.SyncStatus
import com.plcoding.foldio.upload.presentation.toUploadUiText
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.sync_banner_offline
import foldio.composeapp.generated.resources.sync_banner_paused
import foldio.composeapp.generated.resources.sync_banner_wifi_only
import foldio.composeapp.generated.resources.sync_chip_all
import foldio.composeapp.generated.resources.sync_chip_conflicts
import foldio.composeapp.generated.resources.sync_chip_failed
import foldio.composeapp.generated.resources.sync_chip_queued
import foldio.composeapp.generated.resources.sync_chip_transferring
import foldio.composeapp.generated.resources.sync_chip_with_count
import foldio.composeapp.generated.resources.sync_failed_clear_all
import foldio.composeapp.generated.resources.sync_failed_generic_error
import foldio.composeapp.generated.resources.sync_failed_retry
import foldio.composeapp.generated.resources.sync_failed_retry_all
import foldio.composeapp.generated.resources.sync_failed_row_a11y
import foldio.composeapp.generated.resources.sync_failed_section
import foldio.composeapp.generated.resources.sync_failed_section_count
import foldio.composeapp.generated.resources.sync_empty_no_conflicts_subtitle
import foldio.composeapp.generated.resources.sync_empty_no_conflicts_title
import foldio.composeapp.generated.resources.sync_empty_nothing_subtitle
import foldio.composeapp.generated.resources.sync_empty_nothing_title
import foldio.composeapp.generated.resources.sync_empty_nothing_to_sync_subtitle
import foldio.composeapp.generated.resources.sync_empty_nothing_to_sync_title
import foldio.composeapp.generated.resources.sync_empty_synced_subtitle
import foldio.composeapp.generated.resources.sync_empty_synced_title
import foldio.composeapp.generated.resources.sync_header_connecting
import foldio.composeapp.generated.resources.sync_header_error
import foldio.composeapp.generated.resources.sync_header_offline
import foldio.composeapp.generated.resources.sync_header_paused
import foldio.composeapp.generated.resources.sync_header_paused_wifi
import foldio.composeapp.generated.resources.sync_header_synced
import foldio.composeapp.generated.resources.sync_scope_chips_a11y
import foldio.composeapp.generated.resources.sync_status_indicator_a11y
import foldio.composeapp.generated.resources.sync_tab_title
import foldio.composeapp.generated.resources.sync_transfer_row_a11y
import foldio.composeapp.generated.resources.sync_transfer_row_metadata
import foldio.composeapp.generated.resources.sync_transferring_section
import foldio.composeapp.generated.resources.sync_transferring_section_count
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
    // AC-W5a-2-024: the TRANSFERRING chip filters the body to the Transferring
    // section only. The ALL chip shows it alongside the Failed section. Any
    // other chip hides it.
    val showTransferring = state.transfers.isNotEmpty() &&
        (state.selectedChip == SyncScopeChip.ALL || state.selectedChip == SyncScopeChip.TRANSFERRING)
    // AC-W5a-3-023: the FAILED chip filters the body to the Failed section only.
    // ALL stacks it below Transferring. Any other chip hides it.
    val showFailed = state.failed.isNotEmpty() &&
        (state.selectedChip == SyncScopeChip.ALL || state.selectedChip == SyncScopeChip.FAILED)

    FoldioScaffold(
        modifier = modifier,
        snackbarHostState = snackbarHostState,
        // WARN-2: retry-enqueue failures surface via SyncEvent.ShowError →
        // showSnackbar(FoldioSnackbarVisuals(kind = ERROR)). Route through the DS
        // FoldioSnackbar so the error chrome matches the rest of the app.
        snackbarContent = { data ->
            val kind = (data.visuals as? FoldioSnackbarVisuals)?.kind ?: FoldioSnackbarKind.INFO
            FoldioSnackbar(
                message = data.visuals.message,
                kind = kind,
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

            if (showTransferring || showFailed) {
                // A single scrollable body so Transferring + Failed stack under
                // ALL (AC-W5a-3, body composition) without nested scroll
                // containers. Each section is keyed so a per-row change
                // recomposes only the affected row (PERF-W5a-3-001).
                SyncActivityBody(
                    transfers = if (showTransferring) state.transfers else emptyList(),
                    failed = if (showFailed) state.failed else emptyList(),
                    onAction = onAction,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
            } else {
                // The empty body's own title/subtitle Text nodes carry the
                // semantics — no extra anchor needed on the container.
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    SyncEmptyBody(state = state)
                }
            }

            // AC-W5a-2-021 + BUG-2: the pill summarizes ACTIVE work, so it shows
            // only while something is actually in progress — never "0 in progress".
            // (`transfers` can be briefly non-empty with a lingering 100% Done row,
            // but transferringCount counts only Queued/Uploading.)
            // onClick is a no-op placeholder this PR — tap-to-detail is W5a-5.
            if (state.transferringCount > 0) {
                SyncTransfersPill(
                    state = state,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }
}

/**
 * The activity body: a single [LazyColumn] stacking the "Transferring" section
 * (one [SyncTransferItem] per in-flight upload) above the "Failed" section (one
 * [SyncFailedItem] per terminally-failed upload). Either list may be empty —
 * the caller passes empty lists to apply the chip filter (TRANSFERRING → only
 * transfers; FAILED → only failed; ALL → both). Keyed on `uploadId` so a
 * per-row change recomposes only the affected row (PERF-W5a-3-001) and 10+ rows
 * scroll jank-free.
 */
@Composable
private fun SyncActivityBody(
    transfers: List<SyncTransferRow>,
    failed: List<SyncFailedRow>,
    onAction: (SyncAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier = modifier) {
        if (transfers.isNotEmpty()) {
            item(key = "transferring-header") {
                FoldioListSectionHeader(
                    label = stringResource(Res.string.sync_transferring_section),
                    trailing = {
                        Text(
                            text = stringResource(
                                Res.string.sync_transferring_section_count,
                                transfers.size,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                )
            }
            items(items = transfers, key = { "transfer-${it.uploadId}" }) { row ->
                SyncTransferItem(row = row)
            }
        }

        // AC-W5a-3-017: the entire Failed section (header + action chips + rows)
        // is present only when there is at least one failed row.
        if (failed.isNotEmpty()) {
            item(key = "failed-header") {
                FoldioListSectionHeader(
                    label = stringResource(Res.string.sync_failed_section),
                    trailing = {
                        Text(
                            text = stringResource(
                                Res.string.sync_failed_section_count,
                                failed.size,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                )
            }
            // AC-W5a-3-013: "Retry all" + "Clear all" action chips below the header.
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
                    // Designer polish: "Clear all" is destructive-intent — render
                    // its ghost label in colorScheme.error (red), not neutral.
                    FoldioGhostButton(
                        text = stringResource(Res.string.sync_failed_clear_all),
                        onClick = { onAction(SyncAction.OnClearAllFailed) },
                        size = FoldioButtonSize.XS,
                        contentColor = MaterialTheme.colorScheme.error,
                    )
                }
            }
            items(items = failed, key = { "failed-${it.uploadId}" }) { row ->
                SyncFailedItem(row = row, onAction = onAction)
            }
        }
    }
}

/**
 * A single Failed row: file-type icon, name, a clear error message (mapped from
 * [SyncFailedRow.error] via `UploadError.toUploadUiText()` — never crypto /
 * server-internal detail, SEC-W5a-3-002), an [ItemSyncStatus.ERROR] badge, and a
 * per-row "Retry" [FoldioGhostButton]. The "Clear" (×) affordance dispatches
 * [SyncAction.OnClearFailed]. Purpose-built (not [FileItemRow]) because failed
 * rows carry a secondary error line + a Retry button the file row does not
 * model. Every row is one of this device's failed uploads.
 */
@Composable
private fun SyncFailedItem(
    row: SyncFailedRow,
    onAction: (SyncAction) -> Unit,
) {
    // AC-W5a-3-003/008: map the optional error to a stable user-facing string;
    // null (or an unmappable variant) falls back to the generic "Upload failed".
    val errorMessage = row.error?.toUploadUiText()?.asString()
        ?: stringResource(Res.string.sync_failed_generic_error)
    val rowDescription =
        stringResource(Res.string.sync_failed_row_a11y, row.displayName, errorMessage)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics { contentDescription = rowDescription },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FileTypeIcon(
                isFolder = false,
                extension = row.displayName.substringAfterLast('.', missingDelimiterValue = ""),
            )
            HorizontalSpacer(width = 12.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = row.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            HorizontalSpacer(width = 8.dp)
            SyncStatusIndicator(syncStatus = ItemSyncStatus.ERROR)
            HorizontalSpacer(width = 4.dp)
            FoldioGhostButton(
                text = stringResource(Res.string.sync_failed_retry),
                onClick = { onAction(SyncAction.OnRetryFailed(row.uploadId)) },
                size = FoldioButtonSize.XS,
            )
        }
    }
}

/**
 * A single read-only transfer row: file-type icon, name, a percent metadata
 * line, and a determinate [FoldioProgressBarFullWidth] beneath. Built as a
 * purpose-made row (not [com.plcoding.foldio.core.designsystem.components.FileItemRow])
 * because transfer rows carry no overflow/long-press/cancel affordances in
 * W5a-2 (OOS-005) and add a progress bar the file row does not model. The
 * percent is folded into a single a11y description on the row. Every row is one
 * of this device's in-flight uploads (in-flight progress is local-only —
 * DEV-W5a-2-003), so there is no device-origin label.
 */
@Composable
private fun SyncTransferItem(row: SyncTransferRow) {
    val percent = (row.progressFraction * 100).roundToInt().coerceIn(0, 100)
    val metadata = stringResource(Res.string.sync_transfer_row_metadata, percent)
    val rowDescription = stringResource(Res.string.sync_transfer_row_a11y, row.displayName, percent)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics { contentDescription = rowDescription },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FileTypeIcon(
                isFolder = false,
                extension = row.displayName.substringAfterLast('.', missingDelimiterValue = ""),
            )
            HorizontalSpacer(width = 12.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = row.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = metadata,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        VerticalSpacer(height = 8.dp)
        FoldioProgressBarFullWidth(progress = row.progressFraction)
    }
}

/**
 * Docked footer pill summarising the batch (AC-W5a-2-017..021). State is
 * derived from the live counts: failures flip it to the failure / partial
 * variant, otherwise ACTIVE shows the in-progress count. The pill's own
 * `bodyMedium` label carries its semantics, so no contentDescription override.
 * `onClick` is a no-op placeholder (tap-to-detail is W5a-5 — OOS-004).
 *
 * DEVIATION (flag for Phase 6 audit): Figma Row 1.3 reads "Syncing N of M
 * items"; the shared [FoldioOperationsPill] ACTIVE variant renders "N in
 * progress" instead. `ongoing-operations-pill` is flagged drift `yes` in
 * `design-cache/sync.md`. We consume the DS component as-is rather than forking
 * its copy — reconciling the label belongs in a DS update, not this screen.
 * The done/total counts ARE passed through so the PARTIAL_FAILURE variant shows
 * "N of M done · K failed" once W5a-3 surfaces failures.
 */
@Composable
private fun SyncTransfersPill(
    state: SyncState,
    modifier: Modifier = Modifier,
) {
    val pillState = when {
        state.transfersFailedCount > 0 && state.transferringCount == 0 ->
            OperationsPillState.HAS_FAILURES
        state.transfersFailedCount > 0 -> OperationsPillState.PARTIAL_FAILURE
        else -> OperationsPillState.ACTIVE
    }
    FoldioOperationsPill(
        state = pillState,
        activeCount = state.transferringCount,
        onClick = {},
        doneCount = state.transfersDoneCount,
        totalCount = state.transfersTotalCount,
        failedCount = state.transfersFailedCount,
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
 * Scope chips with count badges. Labels are resolved here (composable context)
 * into a per-chip map, then handed to the non-composable `label` lambda of
 * [FoldioSortChipsRow]. The count badge is appended only when count > 0
 * (AC-W5a-1-008 — badge suppressed at zero per the resolved ambiguity). In
 * W5a-1 all counts are zero, so every chip renders its bare label this PR.
 */
@Composable
private fun SyncScopeChipsRow(
    state: SyncState,
    onChipSelected: (SyncScopeChip) -> Unit,
) {
    val labels: Map<SyncScopeChip, String> = mapOf(
        SyncScopeChip.ALL to stringResource(Res.string.sync_chip_all),
        SyncScopeChip.TRANSFERRING to chipLabelWithCount(
            base = stringResource(Res.string.sync_chip_transferring),
            count = state.transferringCount,
        ),
        SyncScopeChip.QUEUED to chipLabelWithCount(
            base = stringResource(Res.string.sync_chip_queued),
            count = state.queuedCount,
        ),
        SyncScopeChip.CONFLICTS to chipLabelWithCount(
            base = stringResource(Res.string.sync_chip_conflicts),
            count = state.conflictsCount,
        ),
        SyncScopeChip.FAILED to chipLabelWithCount(
            base = stringResource(Res.string.sync_chip_failed),
            count = state.failedCount,
        ),
    )

    val chipsDescription = stringResource(Res.string.sync_scope_chips_a11y)
    FoldioSortChipsRow(
        options = SyncScopeChip.entries,
        selected = state.selectedChip,
        onSelect = onChipSelected,
        label = { chip -> labels.getValue(chip) },
        modifier = Modifier
            .padding(vertical = 4.dp)
            .semantics { contentDescription = chipsDescription },
    )
}

@Composable
private fun chipLabelWithCount(base: String, count: Int): String =
    if (count > 0) {
        stringResource(Res.string.sync_chip_with_count, base, count)
    } else {
        base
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
    data class EmptyCopy(val title: String, val subtitle: String, val icon: ImageVector)

    val degraded = state.status == SyncStatus.OFFLINE ||
        state.status == SyncStatus.ERROR ||
        state.status == SyncStatus.PAUSED

    val copy = when {
        state.selectedChip == SyncScopeChip.CONFLICTS -> EmptyCopy(
            title = stringResource(Res.string.sync_empty_no_conflicts_title),
            subtitle = stringResource(Res.string.sync_empty_no_conflicts_subtitle),
            icon = Icons.Default.CheckCircle,
        )
        degraded -> EmptyCopy(
            title = stringResource(Res.string.sync_empty_nothing_to_sync_title),
            subtitle = stringResource(Res.string.sync_empty_nothing_to_sync_subtitle),
            icon = Icons.Default.CloudQueue,
        )
        state.hasSyncedAtLeastOnce -> EmptyCopy(
            title = stringResource(Res.string.sync_empty_synced_title),
            subtitle = stringResource(Res.string.sync_empty_synced_subtitle),
            icon = Icons.Default.CheckCircle,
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
    )
}
