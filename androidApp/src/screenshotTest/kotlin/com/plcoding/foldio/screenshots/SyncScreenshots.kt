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
import com.plcoding.foldio.sync.presentation.SyncFailedRow
import com.plcoding.foldio.sync.presentation.SyncTransferRow
import com.plcoding.foldio.sync.presentation.SyncTransferStatus
import com.plcoding.foldio.upload.domain.UploadError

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
            sizeBytes = 2_202_009L,
            parentId = "p-design",
            folderName = "Design",
        ),
        SyncTransferRow(
            uploadId = "u2",
            displayName = "screen_recording.mp4",
            progressFraction = 0.22f,
            status = SyncTransferStatus.Uploading,
            sizeBytes = 88_080_384L,
            parentId = "p-rec",
            folderName = "Recordings",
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

/**
 * W5a-3 — Failed transfers section (phone-D "Failures · needs action"). A
 * "Failed" section header with the item count, "Retry all" / "Clear all" action
 * chips, and two failed rows each with an error message, an ERROR sync badge,
 * and a per-row "Retry" button. ALL chip so it stacks below Transferring.
 */
@PreviewTest
@Preview(
    name = "Sync - Failed - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun SyncFailedDarkPreview() {
    FoldioTheme(darkTheme = true) {
        SyncScreen(
            state = SyncState(
                status = SyncStatus.SYNCED,
                hasSyncedAtLeastOnce = true,
                selectedChip = SyncScopeChip.ALL,
                failed = listOf(
                    SyncFailedRow(
                        uploadId = "f1",
                        displayName = "quarterly_report.pdf",
                        error = UploadError.FileTooLarge,
                        failedAtMillis = 1_000L,
                        sizeBytes = 3_650_722_201L,
                        parentId = "p-videos",
                        folderName = "Videos",
                    ),
                    SyncFailedRow(
                        uploadId = "f2",
                        displayName = "demo_clip.mov",
                        error = UploadError.Network(
                            cause = com.plcoding.foldio.core.domain.util.DataError.Remote.NO_INTERNET,
                        ),
                        failedAtMillis = 2_000L,
                        sizeBytes = 12_582_912L,
                        parentId = "p-clips",
                        folderName = "Clips",
                    ),
                ),
            ),
            onAction = {},
        )
    }
}

/**
 * W5a-3 — chip attention dots (audit Finding 6 / sync-rows-spec §7c). Seeds
 * `conflictsCount = 1` and a non-empty `failed` list so the Conflicts chip shows
 * its amber 6dp dot and the Failed chip its red 6dp dot simultaneously. Uses the
 * CONFLICTS chip (no conflict row feed yet — W5a-4) so the body renders the
 * "No conflicts" empty copy while the chip badges + dots are still proven.
 */
@PreviewTest
@Preview(
    name = "Sync - Chip attention dots - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun SyncChipAttentionDotsDarkPreview() {
    FoldioTheme(darkTheme = true) {
        SyncScreen(
            state = SyncState(
                status = SyncStatus.SYNCED,
                hasSyncedAtLeastOnce = true,
                selectedChip = SyncScopeChip.CONFLICTS,
                conflictsCount = 1,
                failed = listOf(
                    SyncFailedRow(
                        uploadId = "f1",
                        displayName = "raw_footage_4k.mp4",
                        error = UploadError.FileTooLarge,
                        failedAtMillis = 1_000L,
                        sizeBytes = 3_650_722_201L,
                        parentId = "p-videos",
                        folderName = "Videos",
                    ),
                ),
            ),
            onAction = {},
        )
    }
}

/**
 * W5a-3 — combined Transferring + Failed under the ALL chip: an active upload
 * row above the retained Failed section. Proves the two sections stack in one
 * scrollable body.
 */
@PreviewTest
@Preview(
    name = "Sync - Transferring and Failed - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun SyncTransferringAndFailedDarkPreview() {
    val transfers = listOf(
        SyncTransferRow(
            uploadId = "u1",
            displayName = "vacation_album.zip",
            progressFraction = 0.63f,
            status = SyncTransferStatus.Uploading,
            sizeBytes = 524_288_000L,
            parentId = "p-archives",
            folderName = "Archives",
        ),
    )
    val activity = SyncActivityState.fromRows(transfers.associateBy { it.uploadId })
    FoldioTheme(darkTheme = true) {
        SyncScreen(
            state = SyncState(
                status = SyncStatus.CONNECTING,
                selectedChip = SyncScopeChip.ALL,
                transfers = activity.transfers,
                transferringCount = activity.activeCount,
                transfersTotalCount = activity.totalCount,
                failed = listOf(
                    SyncFailedRow(
                        uploadId = "f1",
                        displayName = "quarterly_report.pdf",
                        error = UploadError.ChecksumMismatch,
                        failedAtMillis = 1_000L,
                        // Seed folder + size so this fixture demonstrates the full
                        // `{folder} · {size} · {reason}` failed-metadata format
                        // (audit Finding 3) — matches the Failed-only golden.
                        sizeBytes = 18_874_368L,
                        parentId = "p-reports",
                        folderName = "Reports",
                    ),
                ),
            ),
            onAction = {},
        )
    }
}
