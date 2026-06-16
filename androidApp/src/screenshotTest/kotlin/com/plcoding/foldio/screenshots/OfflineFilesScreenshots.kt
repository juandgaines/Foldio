package com.plcoding.foldio.screenshots

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.downloads.presentation.offline.OfflineFileRow
import com.plcoding.foldio.downloads.presentation.offline.OfflineFilesScreen
import com.plcoding.foldio.downloads.presentation.offline.OfflineFilesState

/**
 * Screenshot coverage for the W5b Offline Files screen (Settings → Manage offline
 * files; Figma 1650:10319). Captures the populated list (file-type icon + name +
 * "{size} · Available offline" + green cloud-check badge + the ADDED remove
 * affordance), the empty state, and the loading skeleton. All dark mode.
 */

@PreviewTest
@Preview(
    name = "Offline Files - Populated - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun OfflineFilesPopulatedDarkPreview() {
    FoldioTheme(darkTheme = true) {
        OfflineFilesScreen(
            state = OfflineFilesState(
                isLoading = false,
                files = listOf(
                    OfflineFileRow("f1", "v1", "quarterly_report.pdf", 6_291_456L, versionNumber = 3),
                    OfflineFileRow("f2", "v1", "team_photo.jpg", 2_202_009L, versionNumber = 1),
                    OfflineFileRow("f3", "v1", "design_assets.zip", 41_943_040L, versionNumber = 2),
                ),
            ),
            onAction = {},
        )
    }
}

@PreviewTest
@Preview(
    name = "Offline Files - Empty - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun OfflineFilesEmptyDarkPreview() {
    FoldioTheme(darkTheme = true) {
        OfflineFilesScreen(
            state = OfflineFilesState(isLoading = false, files = emptyList()),
            onAction = {},
        )
    }
}

@PreviewTest
@Preview(
    name = "Offline Files - Loading - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun OfflineFilesLoadingDarkPreview() {
    FoldioTheme(darkTheme = true) {
        OfflineFilesScreen(
            state = OfflineFilesState(isLoading = true),
            onAction = {},
        )
    }
}
