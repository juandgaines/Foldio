package com.plcoding.foldio.screenshots

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.sync.domain.SyncStatus
import com.plcoding.foldio.sync.presentation.SyncScopeChip
import com.plcoding.foldio.sync.presentation.SyncScreen
import com.plcoding.foldio.sync.presentation.SyncState
import com.plcoding.foldio.sync.presentation.SyncActivityState
import com.plcoding.foldio.sync.presentation.SyncTransferRow
import com.plcoding.foldio.sync.presentation.SyncTransferStatus

/**
 * Screenshot coverage for the W5a-1 Sync tab shell. Captures the key
 * status-driven states: idle/synced empty, connecting, Wi-Fi-only paused,
 * offline, error, and the conflicts-filter empty body. All dark mode
 * (dark-only iteration).
 */

@PreviewTest
@Preview(
    name = "Sync - Synced empty - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun SyncSyncedEmptyDarkPreview() {
    FoldioTheme(darkTheme = true) {
        SyncScreen(
            state = SyncState(
                status = SyncStatus.SYNCED,
                hasSyncedAtLeastOnce = true,
            ),
            onAction = {},
        )
    }
}

@PreviewTest
@Preview(
    name = "Sync - Nothing yet - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun SyncNothingYetDarkPreview() {
    FoldioTheme(darkTheme = true) {
        SyncScreen(
            state = SyncState(status = SyncStatus.CONNECTING),
            onAction = {},
        )
    }
}

@PreviewTest
@Preview(
    name = "Sync - Paused Wi-Fi only - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun SyncPausedWifiOnlyDarkPreview() {
    FoldioTheme(darkTheme = true) {
        SyncScreen(
            state = SyncState(
                status = SyncStatus.PAUSED,
                wifiOnly = true,
                hasSyncedAtLeastOnce = true,
            ),
            onAction = {},
        )
    }
}

@PreviewTest
@Preview(
    name = "Sync - Offline - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun SyncOfflineDarkPreview() {
    FoldioTheme(darkTheme = true) {
        SyncScreen(
            state = SyncState(
                status = SyncStatus.OFFLINE,
                hasSyncedAtLeastOnce = true,
            ),
            onAction = {},
        )
    }
}

@PreviewTest
@Preview(
    name = "Sync - Error - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun SyncErrorDarkPreview() {
    FoldioTheme(darkTheme = true) {
        SyncScreen(
            state = SyncState(
                status = SyncStatus.ERROR,
                hasSyncedAtLeastOnce = true,
            ),
            onAction = {},
        )
    }
}

@PreviewTest
@Preview(
    name = "Sync - Conflicts filter empty - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun SyncConflictsEmptyDarkPreview() {
    FoldioTheme(darkTheme = true) {
        SyncScreen(
            state = SyncState(
                status = SyncStatus.SYNCED,
                hasSyncedAtLeastOnce = true,
                selectedChip = SyncScopeChip.CONFLICTS,
            ),
            onAction = {},
        )
    }
}

/**
 * W5a-2 — active transfers feed (Row 1.3): "Transferring" section header with
 * the item count, two in-flight rows with determinate progress bars, and the
 * docked operations pill summarising "N of M done". Counts are derived via
 * [SyncActivityState.fromRows] so the preview can never drift from the row map.
 */
@PreviewTest
@Preview(
    name = "Sync - Active transfers - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun SyncActiveTransfersDarkPreview() {
    val rows = listOf(
        SyncTransferRow(
            uploadId = "u1",
            displayName = "banner_final.png",
            progressFraction = 0.49f,
            status = SyncTransferStatus.Uploading,
        ),
        SyncTransferRow(
            uploadId = "u2",
            displayName = "screen_recording.mp4",
            progressFraction = 0.22f,
            status = SyncTransferStatus.Uploading,
        ),
    )
    val activity = SyncActivityState.fromRows(rows.associateBy { it.uploadId })
    FoldioTheme(darkTheme = true) {
        SyncScreen(
            state = SyncState(
                status = SyncStatus.CONNECTING,
                selectedChip = SyncScopeChip.ALL,
                transfers = activity.transfers,
                transferringCount = activity.activeCount,
                transfersDoneCount = activity.doneCount,
                transfersFailedCount = activity.failedCount,
                transfersTotalCount = activity.totalCount,
            ),
            onAction = {},
        )
    }
}
