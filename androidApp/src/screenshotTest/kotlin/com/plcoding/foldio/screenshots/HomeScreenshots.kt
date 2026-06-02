package com.plcoding.foldio.screenshots

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.core.domain.storage.StorageUsage
import com.plcoding.foldio.filemanagement.domain.FileKind
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.home.presentation.HomeScreen
import com.plcoding.foldio.home.presentation.HomeState
import com.plcoding.foldio.sync.domain.SyncStatus
import kotlin.time.Instant

private val FIXED_NOW = Instant.fromEpochSeconds(1_700_000_000L)

private fun sampleStorage(
    used: Long = 4_600_000_000L,
    total: Long = 10_000_000_000L,
    versionHistory: Long = 220_000_000L,
    breakdown: Map<String, Long> = mapOf(
        FileKind.IMAGE.name to 1_800_000_000L,
        FileKind.VIDEO.name to 1_400_000_000L,
        FileKind.DOCUMENT.name to 900_000_000L,
        FileKind.AUDIO.name to 300_000_000L,
        FileKind.ARCHIVE.name to 150_000_000L,
        FileKind.OTHER.name to 50_000_000L,
    ),
): StorageUsage = StorageUsage(
    totalBytes = total,
    usedBytes = used,
    versionHistoryBytes = versionHistory,
    breakdown = breakdown,
)

private fun sampleRecents(): List<Item> = listOf(
    Item(
        id = "i1",
        name = "Q1_Report.pdf",
        type = FileType.REGULAR,
        parentId = "p1",
        mimeType = "application/pdf",
        sizeBytes = 1_800_000L,
        currentVersionId = "v1",
        createdAt = FIXED_NOW,
        updatedAt = FIXED_NOW,
    ),
    Item(
        id = "i2",
        name = "hero_banner.png",
        type = FileType.REGULAR,
        parentId = "p1",
        mimeType = "image/png",
        sizeBytes = 4_200_000L,
        currentVersionId = "v1",
        createdAt = FIXED_NOW,
        updatedAt = FIXED_NOW,
    ),
    Item(
        id = "i3",
        name = "Vacation",
        type = FileType.FOLDER,
        parentId = null,
        mimeType = null,
        sizeBytes = null,
        currentVersionId = null,
        createdAt = FIXED_NOW,
        updatedAt = FIXED_NOW,
    ),
    Item(
        id = "i4",
        name = "demo_walkthrough.mp4",
        type = FileType.REGULAR,
        parentId = "p1",
        mimeType = "video/mp4",
        sizeBytes = 128_000_000L,
        currentVersionId = "v1",
        createdAt = FIXED_NOW,
        updatedAt = FIXED_NOW,
    ),
    Item(
        id = "i5",
        name = "notes.docx",
        type = FileType.REGULAR,
        parentId = "p1",
        mimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        sizeBytes = 240_000L,
        currentVersionId = "v1",
        createdAt = FIXED_NOW,
        updatedAt = FIXED_NOW,
    ),
)

private val DefaultState = HomeState(
    isLoading = false,
    syncStatus = SyncStatus.SYNCED,
    storageSummary = sampleStorage(),
    recentFiles = sampleRecents(),
    userInitial = "J",
)

// ---- Phone portrait (360 × 800) ----

@PreviewTest
@Preview(
    name = "Home - Phone - Default - Dark",
    device = "spec:width=360dp,height=800dp",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun HomePhonePortraitDefaultDarkPreview() {
    FoldioTheme(darkTheme = true) {
        HomeScreen(state = DefaultState, onAction = {})
    }
}

@PreviewTest
@Preview(
    name = "Home - Phone - Empty - Dark",
    device = "spec:width=360dp,height=800dp",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun HomePhonePortraitEmptyDarkPreview() {
    FoldioTheme(darkTheme = true) {
        HomeScreen(
            state = HomeState(
                isLoading = false,
                syncStatus = SyncStatus.SYNCED,
                storageSummary = sampleStorage(
                    used = 0L,
                    total = 10_000_000_000L,
                    versionHistory = 0L,
                    breakdown = emptyMap(),
                ),
                recentFiles = emptyList(),
            ),
            onAction = {},
        )
    }
}

@PreviewTest
@Preview(
    name = "Home - Phone - SyncError - Dark",
    device = "spec:width=360dp,height=800dp",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun HomePhonePortraitSyncErrorDarkPreview() {
    FoldioTheme(darkTheme = true) {
        HomeScreen(
            state = DefaultState.copy(
                syncStatus = SyncStatus.ERROR,
                inlineError = UiText.DynamicString("Server unavailable"),
            ),
            onAction = {},
        )
    }
}

@PreviewTest
@Preview(
    name = "Home - Phone - StorageCritical - Dark",
    device = "spec:width=360dp,height=800dp",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun HomePhonePortraitStorageCriticalDarkPreview() {
    FoldioTheme(darkTheme = true) {
        HomeScreen(
            state = DefaultState.copy(
                storageSummary = sampleStorage(
                    used = 9_700_000_000L,
                    total = 10_000_000_000L,
                ),
            ),
            onAction = {},
        )
    }
}

@PreviewTest
@Preview(
    name = "Home - Phone - Offline - Dark",
    device = "spec:width=360dp,height=800dp",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun HomePhonePortraitOfflineDarkPreview() {
    FoldioTheme(darkTheme = true) {
        HomeScreen(
            state = DefaultState.copy(
                isOffline = true,
                syncStatus = SyncStatus.OFFLINE,
            ),
            onAction = {},
        )
    }
}

// ---- Phone landscape (900 × 360) — mobile-landscape split layout ----
// PR #63 fix-loop-2b — bumped from 800x360 to 900x360 so the spec lands in
// the `MOBILE_LANDSCAPE` bucket of `DeviceConfiguration.fromDp` (requires
// `w >= 840 && h < 480`). The previous 800-wide spec fell through to
// DESKTOP and bypassed the two-pane Row split this golden exists to
// exercise.

@PreviewTest
@Preview(
    name = "Home - Phone - Landscape - Default - Dark",
    device = "spec:width=900dp,height=360dp",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun HomePhoneLandscapeDefaultDarkPreview() {
    FoldioTheme(darkTheme = true) {
        HomeScreen(state = DefaultState, onAction = {})
    }
}

// ---- Phone initial-loading state (PR #63 fix-loop-4) ----

@PreviewTest
@Preview(
    name = "Home - Phone - InitialLoading - Dark",
    device = "spec:width=360dp,height=800dp",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun HomePhonePortraitInitialLoadingDarkPreview() {
    FoldioTheme(darkTheme = true) {
        // First-ever load: isLoading=true, no storage summary yet, no recents
        // yet, no full-error state. Drives the centered FoldioLoadingIndicator
        // skeleton so the empty Home body never paints during the initial
        // fetch (which previously caused a full-error flicker).
        HomeScreen(
            state = HomeState(
                isLoading = true,
                syncStatus = SyncStatus.CONNECTING,
                storageSummary = null,
                recentFiles = emptyList(),
                userInitial = "J",
            ),
            onAction = {},
        )
    }
}

// ---- Phone full-error state ----

@PreviewTest
@Preview(
    name = "Home - Phone - FullError - Dark",
    device = "spec:width=360dp,height=800dp",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun HomePhonePortraitFullErrorDarkPreview() {
    FoldioTheme(darkTheme = true) {
        HomeScreen(
            state = HomeState(
                isLoading = false,
                syncStatus = SyncStatus.ERROR,
                storageSummary = null,
                recentFiles = emptyList(),
                isFullErrorNoCache = true,
                userInitial = "J",
            ),
            onAction = {},
        )
    }
}

// ---- Tablet portrait (600 × 1024) ----

@PreviewTest
@Preview(
    name = "Home - TabletPortrait - Default - Dark",
    device = "spec:width=600dp,height=1024dp",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun HomeTabletPortraitDefaultDarkPreview() {
    FoldioTheme(darkTheme = true) {
        HomeScreen(state = DefaultState, onAction = {})
    }
}

// ---- Tablet landscape (1280 × 800) ----

@PreviewTest
@Preview(
    name = "Home - TabletLandscape - Default - Dark",
    device = "spec:width=1280dp,height=800dp",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun HomeTabletLandscapeDefaultDarkPreview() {
    FoldioTheme(darkTheme = true) {
        HomeScreen(state = DefaultState, onAction = {})
    }
}
