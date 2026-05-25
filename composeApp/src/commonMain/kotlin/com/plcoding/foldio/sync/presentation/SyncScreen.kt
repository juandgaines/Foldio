package com.plcoding.foldio.sync.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.components.BrowseTopBarVariant
import com.plcoding.foldio.core.designsystem.components.ConnectionPinState
import com.plcoding.foldio.core.designsystem.components.FoldioBrowseTopBar
import com.plcoding.foldio.core.designsystem.components.FoldioConnectionPin
import com.plcoding.foldio.core.designsystem.components.FoldioEmptyState
import com.plcoding.foldio.core.designsystem.components.FoldioInlineCard
import com.plcoding.foldio.core.designsystem.components.FoldioScaffold
import com.plcoding.foldio.core.designsystem.components.FoldioSortChipsRow
import com.plcoding.foldio.core.designsystem.components.FoldioSyncErrorBanner
import com.plcoding.foldio.core.designsystem.components.HorizontalSpacer
import com.plcoding.foldio.core.designsystem.components.InlineCardKind
import com.plcoding.foldio.core.designsystem.theme.extended
import com.plcoding.foldio.sync.domain.SyncStatus
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.sync_banner_offline
import foldio.composeapp.generated.resources.sync_banner_paused
import foldio.composeapp.generated.resources.sync_banner_wifi_only
import foldio.composeapp.generated.resources.sync_chip_all
import foldio.composeapp.generated.resources.sync_chip_conflicts
import foldio.composeapp.generated.resources.sync_chip_queued
import foldio.composeapp.generated.resources.sync_chip_transferring
import foldio.composeapp.generated.resources.sync_chip_with_count
import foldio.composeapp.generated.resources.sync_empty_no_conflicts_subtitle
import foldio.composeapp.generated.resources.sync_empty_no_conflicts_title
import foldio.composeapp.generated.resources.sync_empty_nothing_subtitle
import foldio.composeapp.generated.resources.sync_empty_nothing_title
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
import org.jetbrains.compose.resources.stringResource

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
 *  4. Body: empty-state (sections are empty in W5a-1).
 */
@Composable
fun SyncScreen(
    state: SyncState,
    onAction: (SyncAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    FoldioScaffold(
        modifier = modifier,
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

            // The empty body's own title/subtitle Text nodes carry the
            // semantics — no extra anchor needed on the container.
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                SyncEmptyBody(state = state)
            }
        }
    }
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
 * The empty body shown while every section feed is empty (W5a-1). Selection
 * picks the copy:
 *  - CONFLICTS chip → "No conflicts · All edits resolved." (AC-W5a-1-010)
 *  - any other chip, after at least one SYNCED → "Everything's synced" (AC-W5a-1-011)
 *  - any other chip, before the first SYNCED → "No syncs yet" (AC-W5a-1-012)
 *
 * Always renders content — never a blank surface (AC-W5a-1-013 / REL-W5a-001).
 */
@Composable
private fun SyncEmptyBody(state: SyncState) {
    data class EmptyCopy(val title: String, val subtitle: String, val icon: ImageVector)

    val copy = when {
        state.selectedChip == SyncScopeChip.CONFLICTS -> EmptyCopy(
            title = stringResource(Res.string.sync_empty_no_conflicts_title),
            subtitle = stringResource(Res.string.sync_empty_no_conflicts_subtitle),
            icon = Icons.Default.CheckCircle,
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
