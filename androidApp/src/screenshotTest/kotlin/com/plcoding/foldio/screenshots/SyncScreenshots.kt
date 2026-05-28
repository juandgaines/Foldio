package com.plcoding.foldio.screenshots

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.sync.domain.SyncStatus
import com.plcoding.foldio.sync.presentation.SyncConflictRow
import com.plcoding.foldio.sync.presentation.SyncDownloadRow
import com.plcoding.foldio.sync.presentation.SyncDownloadState
import com.plcoding.foldio.sync.presentation.SyncScopeChip
import com.plcoding.foldio.sync.presentation.SyncScreenContent
import com.plcoding.foldio.sync.presentation.SyncState
import com.plcoding.foldio.sync.presentation.SyncActivityState
import com.plcoding.foldio.upload.domain.UploadActivity
import com.plcoding.foldio.upload.domain.UploadActivityStatus

/**
 * Screenshot coverage for the W5a Sync tab. Captures the key status-driven
 * states (synced empty, connecting, Wi-Fi-only paused, offline, error,
 * conflicts-filter empty) plus the durable activity feed (ADR-017):
 * Transferring, Queued, Failed (incl. a restart-restored Failed row), and the
 * combined Transferring + Failed body. All dark mode (dark-only iteration).
 *
 * Feed previews build [UploadActivity] fixtures and project them via
 * [SyncActivityState.fromActivities] — the same path the durable feed takes — so
 * a preview can never drift from the real derivation. A folder-name overlay is
 * stamped onto the fixtures directly (the VM does it at runtime) so the
 * `{folder} · {size} · {tail}` metadata line renders fully.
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
        SyncScreenContent(
            state = SyncState(
                status = SyncStatus.SYNCED,
                hasSyncedAtLeastOnce = true,
            ),
            isWideScreen = false,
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
        SyncScreenContent(
            state = SyncState(status = SyncStatus.CONNECTING),
            isWideScreen = false,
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
        SyncScreenContent(
            state = SyncState(
                status = SyncStatus.PAUSED,
                wifiOnly = true,
                hasSyncedAtLeastOnce = true,
            ),
            isWideScreen = false,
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
        SyncScreenContent(
            state = SyncState(
                status = SyncStatus.OFFLINE,
                hasSyncedAtLeastOnce = true,
            ),
            isWideScreen = false,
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
        SyncScreenContent(
            state = SyncState(
                status = SyncStatus.ERROR,
                hasSyncedAtLeastOnce = true,
            ),
            isWideScreen = false,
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
        SyncScreenContent(
            state = SyncState(
                status = SyncStatus.SYNCED,
                hasSyncedAtLeastOnce = true,
                selectedChip = SyncScopeChip.CONFLICTS,
            ),
            isWideScreen = false,
            onAction = {},
        )
    }
}

/**
 * W5a — active transfers feed: a "Transferring" section header with the item
 * count, two Uploading rows with determinate progress bars, and the docked
 * operations pill. Counts are derived via [SyncActivityState.fromActivities] so
 * the preview can never drift from the row map.
 */
@PreviewTest
@Preview(
    name = "Sync - Active transfers - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun SyncActiveTransfersDarkPreview() {
    val activity = SyncActivityState.fromActivities(
        listOf(
            UploadActivity(
                uploadId = "u1",
                displayName = "banner_final.png",
                sizeBytes = 2_202_009L,
                parentId = "p-design",
                status = UploadActivityStatus.Uploading,
                fraction = 0.49f,
            ),
            UploadActivity(
                uploadId = "u2",
                displayName = "screen_recording.mp4",
                sizeBytes = 88_080_384L,
                parentId = "p-rec",
                status = UploadActivityStatus.Uploading,
                fraction = 0.22f,
            ),
        ),
    )
    FoldioTheme(darkTheme = true) {
        SyncScreenContent(
            state = syncFeedState(
                activity = activity,
                folderNames = mapOf("p-design" to "Design", "p-rec" to "Recordings"),
            ),
            isWideScreen = false,
            onAction = {},
        )
    }
}

/**
 * W5a (ADR-017) — Queued rows: ENQUEUED/BLOCKED uploads the live-only feed could
 * never surface (closing bug 3). Each renders the file-list-item card with a
 * "{folder} · {size} · Queued" tail, a neutral queued badge, the × cancel, and
 * NO progress bar. The Queued chip is selected so the body filters to just them.
 */
@PreviewTest
@Preview(
    name = "Sync - Queued - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun SyncQueuedDarkPreview() {
    val activity = SyncActivityState.fromActivities(
        listOf(
            UploadActivity(
                uploadId = "q1",
                displayName = "tax_documents.pdf",
                sizeBytes = 4_718_592L,
                parentId = "p-docs",
                status = UploadActivityStatus.Queued,
            ),
            UploadActivity(
                uploadId = "q2",
                displayName = "site_backup.zip",
                sizeBytes = 268_435_456L,
                parentId = "p-archives",
                status = UploadActivityStatus.Queued,
            ),
        ),
    )
    FoldioTheme(darkTheme = true) {
        SyncScreenContent(
            state = syncFeedState(
                activity = activity,
                folderNames = mapOf("p-docs" to "Documents", "p-archives" to "Archives"),
                selectedChip = SyncScopeChip.QUEUED,
            ),
            isWideScreen = false,
            onAction = {},
        )
    }
}

/**
 * W5a (ADR-017) — restored Failed rows after an app restart: the durable feed
 * repopulates failed `pending_uploads` rows on cold start, each showing its real
 * persisted reason (mapped from the stored `errorCode`), an ERROR badge, and a
 * per-row "Retry" button. "Retry all" / "Clear all" section actions are present;
 * Clear now DELETES the durable record.
 */
@PreviewTest
@Preview(
    name = "Sync - Restored Failed - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun SyncRestoredFailedDarkPreview() {
    val activity = SyncActivityState.fromActivities(
        listOf(
            UploadActivity(
                uploadId = "f1",
                displayName = "quarterly_report.pdf",
                sizeBytes = 3_650_722_201L,
                parentId = "p-videos",
                status = UploadActivityStatus.Failed,
                errorCode = "FILE_TOO_LARGE",
            ),
            UploadActivity(
                uploadId = "f2",
                displayName = "demo_clip.mov",
                sizeBytes = 12_582_912L,
                parentId = "p-clips",
                status = UploadActivityStatus.Failed,
                errorCode = "NETWORK_NO_INTERNET",
            ),
        ),
    )
    FoldioTheme(darkTheme = true) {
        SyncScreenContent(
            state = syncFeedState(
                activity = activity,
                folderNames = mapOf("p-videos" to "Videos", "p-clips" to "Clips"),
                status = SyncStatus.SYNCED,
                hasSyncedAtLeastOnce = true,
            ),
            isWideScreen = false,
            onAction = {},
        )
    }
}

/**
 * W5a — chip attention dots (sync-rows-spec §7c). Seeds `conflictsCount = 1` and
 * a Failed row so the Conflicts chip shows its amber dot and the Failed chip its
 * red dot simultaneously. Uses the CONFLICTS chip so the body renders the "No
 * conflicts" empty copy while the chip badges + dots are still proven.
 */
@PreviewTest
@Preview(
    name = "Sync - Chip attention dots - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun SyncChipAttentionDotsDarkPreview() {
    val activity = SyncActivityState.fromActivities(
        listOf(
            UploadActivity(
                uploadId = "f1",
                displayName = "raw_footage_4k.mp4",
                sizeBytes = 3_650_722_201L,
                parentId = "p-videos",
                status = UploadActivityStatus.Failed,
                errorCode = "FILE_TOO_LARGE",
            ),
        ),
    )
    FoldioTheme(darkTheme = true) {
        SyncScreenContent(
            state = syncFeedState(
                activity = activity,
                folderNames = mapOf("p-videos" to "Videos"),
                status = SyncStatus.SYNCED,
                hasSyncedAtLeastOnce = true,
                selectedChip = SyncScopeChip.CONFLICTS,
                // conflictsCount is now derived from `conflicts.size`; seed one
                // conflict so the Conflicts chip shows its amber dot.
                conflicts = listOf(SyncConflictRow(fileId = "c1", displayName = "proposal_v2.docx")),
            ),
            isWideScreen = false,
            onAction = {},
        )
    }
}

/**
 * W5a (ADR-017) — combined Transferring + Failed under the ALL chip: an active
 * upload row above the retained Failed section. Proves the two sections stack in
 * one scrollable body.
 */
@PreviewTest
@Preview(
    name = "Sync - Transferring and Failed - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun SyncTransferringAndFailedDarkPreview() {
    val activity = SyncActivityState.fromActivities(
        listOf(
            UploadActivity(
                uploadId = "u1",
                displayName = "vacation_album.zip",
                sizeBytes = 524_288_000L,
                parentId = "p-archives",
                status = UploadActivityStatus.Uploading,
                fraction = 0.63f,
            ),
            UploadActivity(
                uploadId = "f1",
                displayName = "quarterly_report.pdf",
                sizeBytes = 18_874_368L,
                parentId = "p-reports",
                status = UploadActivityStatus.Failed,
                errorCode = "CHECKSUM_MISMATCH",
            ),
        ),
    )
    FoldioTheme(darkTheme = true) {
        SyncScreenContent(
            state = syncFeedState(
                activity = activity,
                folderNames = mapOf("p-archives" to "Archives", "p-reports" to "Reports"),
            ),
            isWideScreen = false,
            onAction = {},
        )
    }
}

/**
 * W5b / ADR-018 — unified transfers: an uploading row above a downloading row
 * (with its determinate bar) plus a queued download, all under the ALL chip.
 * Proves upload + download rows interleave in the same Transferring / Queued
 * sections with direction-aware chrome (⬆ upload badge vs ⬇ download badge).
 */
@PreviewTest
@Preview(
    name = "Sync - Unified upload and download - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun SyncUnifiedTransfersDarkPreview() {
    val activity = SyncActivityState.fromActivities(
        listOf(
            UploadActivity(
                uploadId = "u1",
                displayName = "banner_final.png",
                sizeBytes = 2_202_009L,
                parentId = "p-design",
                status = UploadActivityStatus.Uploading,
                fraction = 0.49f,
            ),
        ),
    )
    FoldioTheme(darkTheme = true) {
        SyncScreenContent(
            state = syncFeedState(
                activity = activity,
                folderNames = mapOf("p-design" to "Design"),
                downloads = listOf(
                    SyncDownloadRow(
                        fileId = "d1",
                        versionId = "v1",
                        displayName = "annual_review.pdf",
                        state = SyncDownloadState.Downloading,
                        progressFraction = 0.71f,
                        sizeBytes = 6_291_456L,
                    ),
                    SyncDownloadRow(
                        fileId = "d2",
                        versionId = "v2",
                        displayName = "design_assets.zip",
                        state = SyncDownloadState.Queued,
                        progressFraction = 0f,
                        sizeBytes = 41_943_040L,
                    ),
                ),
            ),
            isWideScreen = false,
            onAction = {},
        )
    }
}

/**
 * W5b / ADR-018 — a FAILED download under the FAILED chip: red error badge, an
 * outlined ↻ Retry chip (re-queues the same version), and a × clear. Proves the
 * download direction lands in the Failed section alongside failed uploads.
 */
@PreviewTest
@Preview(
    name = "Sync - Failed download - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun SyncFailedDownloadDarkPreview() {
    FoldioTheme(darkTheme = true) {
        SyncScreenContent(
            state = SyncState(
                status = SyncStatus.SYNCED,
                hasSyncedAtLeastOnce = true,
                selectedChip = SyncScopeChip.FAILED,
                downloads = listOf(
                    SyncDownloadRow(
                        fileId = "d1",
                        versionId = "v1",
                        displayName = "training_video.mp4",
                        state = SyncDownloadState.Failed,
                        progressFraction = 0f,
                        sizeBytes = 524_288_000L,
                    ),
                ),
            ),
            isWideScreen = false,
            onAction = {},
        )
    }
}

/**
 * Build a [SyncState] from a projected [SyncActivityState], stamping resolved
 * folder names onto the rows (the VM's `withResolvedFolders` overlay) so the
 * `{folder} · {size} · {tail}` metadata line renders fully in the preview.
 */
private fun syncFeedState(
    activity: SyncActivityState,
    folderNames: Map<String, String>,
    status: SyncStatus = SyncStatus.CONNECTING,
    hasSyncedAtLeastOnce: Boolean = false,
    selectedChip: SyncScopeChip = SyncScopeChip.ALL,
    conflicts: List<SyncConflictRow> = emptyList(),
    downloads: List<SyncDownloadRow> = emptyList(),
): SyncState = SyncState(
    status = status,
    hasSyncedAtLeastOnce = hasSyncedAtLeastOnce,
    selectedChip = selectedChip,
    transfers = activity.transfers.map { row ->
        row.parentId?.let { folderNames[it] }?.let { row.copy(folderName = it) } ?: row
    },
    failed = activity.failed.map { row ->
        row.parentId?.let { folderNames[it] }?.let { row.copy(folderName = it) } ?: row
    },
    conflicts = conflicts,
    downloads = downloads,
    transferringCount = activity.activeCount,
    queuedCount = activity.queuedCount,
    transfersFailedCount = activity.failedCount,
    transfersTotalCount = activity.totalCount,
    transfersAggregateFraction = activity.aggregateFraction,
)

/** Two open-conflict fixtures used by the conflict + tablet previews. */
private val conflictFixtures = listOf(
    SyncConflictRow(fileId = "c1", displayName = "proposal_v2.docx"),
    SyncConflictRow(fileId = "c2", displayName = "budget_2026.xlsx"),
)

/**
 * W5a-4 — phone Conflicts section under the CONFLICTS chip: a "Conflicts (2)"
 * header (amber attention dot) with two read-only conflict rows. Each row shows
 * the file-type icon, the file name, the amber "2 versions · tap to resolve"
 * supporting line, and the amber conflict badge.
 */
@PreviewTest
@Preview(
    name = "Sync - Conflicts populated - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun SyncConflictsPopulatedDarkPreview() {
    FoldioTheme(darkTheme = true) {
        SyncScreenContent(
            state = SyncState(
                status = SyncStatus.SYNCED,
                hasSyncedAtLeastOnce = true,
                selectedChip = SyncScopeChip.CONFLICTS,
                conflicts = conflictFixtures,
            ),
            isWideScreen = false,
            onAction = {},
        )
    }
}

/**
 * W5a-4 — TABLET two-column body (TAB-001, `isWideScreen = true`). LEFT pane =
 * Transferring + Queued; RIGHT pane = Conflicts + Failed, split 50/50 by an
 * outlineVariant divider. The footer pill docks bottom-right (wrap-content), NOT
 * full width. Banner + chips span the full width above the two columns. Sized to a
 * landscape-tablet canvas so the two-column Row has room.
 */
@PreviewTest
@Preview(
    name = "Sync - Tablet two-column - Dark",
    showBackground = true,
    widthDp = 1280,
    heightDp = 800,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun SyncTabletTwoColumnDarkPreview() {
    val activity = SyncActivityState.fromActivities(
        listOf(
            UploadActivity(
                uploadId = "u1",
                displayName = "banner_final.png",
                sizeBytes = 2_202_009L,
                parentId = "p-design",
                status = UploadActivityStatus.Uploading,
                fraction = 0.49f,
            ),
            UploadActivity(
                uploadId = "q1",
                displayName = "tax_documents.pdf",
                sizeBytes = 4_718_592L,
                parentId = "p-docs",
                status = UploadActivityStatus.Queued,
            ),
            UploadActivity(
                uploadId = "f1",
                displayName = "quarterly_report.pdf",
                sizeBytes = 18_874_368L,
                parentId = "p-reports",
                status = UploadActivityStatus.Failed,
                errorCode = "CHECKSUM_MISMATCH",
            ),
        ),
    )
    FoldioTheme(darkTheme = true) {
        SyncScreenContent(
            state = syncFeedState(
                activity = activity,
                folderNames = mapOf(
                    "p-design" to "Design",
                    "p-docs" to "Documents",
                    "p-reports" to "Reports",
                ),
                conflicts = conflictFixtures,
            ),
            isWideScreen = true,
            onAction = {},
        )
    }
}

/**
 * W5a-4 — TABLET both panes empty (all-synced): the two-column body falls back to
 * a single centred empty state spanning the full content width (AC-W5a-4-019).
 */
@PreviewTest
@Preview(
    name = "Sync - Tablet all-synced - Dark",
    showBackground = true,
    widthDp = 1280,
    heightDp = 800,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun SyncTabletAllSyncedDarkPreview() {
    FoldioTheme(darkTheme = true) {
        SyncScreenContent(
            state = SyncState(
                status = SyncStatus.SYNCED,
                hasSyncedAtLeastOnce = true,
            ),
            isWideScreen = true,
            onAction = {},
        )
    }
}
