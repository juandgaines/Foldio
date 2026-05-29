package com.plcoding.foldio.screenshots

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Laptop
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Tablet
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import com.plcoding.foldio.core.designsystem.components.BrowseTopBarVariant
import com.plcoding.foldio.core.designsystem.components.FoldioBrowseTopBar
import com.plcoding.foldio.core.designsystem.components.FoldioDivider
import com.plcoding.foldio.core.designsystem.components.FoldioErrorState
import com.plcoding.foldio.core.designsystem.components.FoldioInlineCard
import com.plcoding.foldio.core.designsystem.components.FoldioPaginationFooter
import com.plcoding.foldio.core.designsystem.components.FoldioScaffold
import com.plcoding.foldio.core.designsystem.components.FoldioSkeletonRow
import com.plcoding.foldio.core.designsystem.components.FoldioVersionRow
import com.plcoding.foldio.core.designsystem.components.FoldioVersionState
import com.plcoding.foldio.core.designsystem.components.InlineCardKind
import com.plcoding.foldio.core.designsystem.components.PaginationFooterState
import com.plcoding.foldio.core.designsystem.components.VersionDeviceKind
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme

/**
 * Screenshot coverage for the AC-005 Version History feature.
 *
 * Two layers of goldens:
 *   1. The NEW DS atom that lacks an inline preview: [FoldioVersionActionsSheet]
 *      content (two variants — pinned non-current, current). The atom itself
 *      wraps `ModalBottomSheet` which layoutlib previews cannot host, so we
 *      mirror the inner action-list layout directly — same pattern used in
 *      `DesignSystemScreenshots.kt::FoldioSortFilterSheetContentPreview` /
 *      `DesignSystemScreenshotsPart2.kt::FoldioBottomSheetContentPreview`.
 *      (FoldioVersionRow / FoldioVersionCell already ship inline previews in
 *      DesignSystemScreenshotsPart2.kt covering all 4 row variants + both cell
 *      selection states; they are NOT re-covered here.)
 *   2. The composed Version History screen, per design-cache §13 goldens block:
 *      loading skeleton / empty / list / list + offline / list + revalidate-error
 *      banner / cleanup-confirm dialog overlay / full-screen error fallback.
 *      The screen-level composable in `FileVersionsScreen.kt` is `private`, so
 *      these previews mirror its body composition using the same public DS
 *      atoms (FoldioScaffold + FoldioBrowseTopBar + FoldioInlineCard +
 *      FoldioVersionRow + FoldioSkeletonRow + FoldioErrorState + FoldioDialog)
 *      with identical layout so visual regressions still surface.
 *
 * All previews are dark-only per `feedback_dark_only_this_iteration`.
 */

private const val PREVIEW_WIDTH_VERSIONS_PHONE = 411
private const val PREVIEW_HEIGHT_VERSIONS_PHONE = 760

@Composable
private fun DarkSurfaceVersions(content: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Box(modifier = Modifier.padding(16.dp)) {
            content()
        }
    }
}

// ---------------------------------------------------------------------------
// Actions sheet content (FoldioVersionActionsSheet) — content-only stand-in.
// Mirrors `FoldioBottomSheet`'s inner Column: optional header + action rows.
// ---------------------------------------------------------------------------

private data class VersionsSheetActionPreview(
    val icon: ImageVector,
    val label: String,
    val destructive: Boolean = false,
    val enabled: Boolean = true,
    val trailingHint: String? = null,
)

/**
 * Mirrors the inner Column of [com.plcoding.foldio.core.designsystem.components.FoldioBottomSheet]
 * including the [VersionsSheetHeader] (the same DeviceThumbPlate + title + meta
 * shape rendered by `FoldioVersionActionsSheet`). Each action row matches the
 * 48dp height + 16dp horizontal padding + 16dp icon-to-label gap layout used by
 * the live BottomSheet.
 */
@Composable
private fun VersionsSheetContent(
    versionLabel: String,
    timestamp: String,
    deviceName: String,
    sizeLabel: String,
    deviceKind: VersionDeviceKind,
    actions: List<VersionsSheetActionPreview>,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = FoldioTheme.shapes.contextMenuShape,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            VersionsSheetHeader(
                versionLabel = versionLabel,
                timestamp = timestamp,
                deviceName = deviceName,
                sizeLabel = sizeLabel,
                deviceKind = deviceKind,
            )
            FoldioDivider()
            actions.forEach { action ->
                val contentColor = when {
                    !action.enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                    action.destructive -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurface
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = action.icon,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(24.dp),
                    )
                    Box(modifier = Modifier.size(width = 16.dp, height = 1.dp))
                    Text(
                        text = action.label,
                        style = MaterialTheme.typography.bodyLarge,
                        color = contentColor,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (action.trailingHint != null) {
                        Box(modifier = Modifier.weight(1f))
                        Text(
                            text = action.trailingHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                alpha = if (action.enabled) 1f else 0.38f,
                            ),
                        )
                    }
                }
            }
            // Footer line mirrors FoldioVersionActionsSheet (Figma 1819:11261).
            FoldioDivider()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Text(
                    text = "$timestamp · $deviceName · $sizeLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box(modifier = Modifier.size(width = 1.dp, height = 8.dp))
        }
    }
}

@Composable
private fun VersionsSheetHeader(
    versionLabel: String,
    timestamp: String,
    deviceName: String,
    sizeLabel: String,
    deviceKind: VersionDeviceKind,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val glyph: ImageVector = when (deviceKind) {
            VersionDeviceKind.LAPTOP -> Icons.Filled.Laptop
            VersionDeviceKind.PHONE -> Icons.Filled.PhoneAndroid
            VersionDeviceKind.TABLET -> Icons.Filled.Tablet
            VersionDeviceKind.OTHER -> Icons.Filled.Devices
        }
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = glyph,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
        }
        Box(modifier = Modifier.size(width = 12.dp, height = 1.dp))
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "$versionLabel · $timestamp",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "$deviceName · $sizeLabel",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Pinned, non-current version sheet: View / Download / Restore (→ v6) /
 * Unpin (label swap from "Pin") / Delete visible but DISABLED with the
 * rationale copy per AC-005-024 + design cache §5.2 hint (a).
 */
@PreviewTest
@Preview(
    name = "Version actions sheet - pinned non-current",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_VERSIONS_PHONE,
)
@Composable
fun FoldioVersionActionsSheetPinnedPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfaceVersions {
            VersionsSheetContent(
                versionLabel = "v4",
                timestamp = "Tue, 5:42 PM",
                deviceName = "Pixel 7 Pro",
                sizeLabel = "4.4 MB",
                deviceKind = VersionDeviceKind.PHONE,
                actions = listOf(
                    VersionsSheetActionPreview(Icons.Filled.Visibility, "View this version"),
                    VersionsSheetActionPreview(Icons.Filled.Download, "Download v4"),
                    // Visual fix #10 — trailingHint slot, not inlined in label.
                    VersionsSheetActionPreview(
                        icon = Icons.Filled.History,
                        label = "Restore as current",
                        trailingHint = "→ v6",
                    ),
                    VersionsSheetActionPreview(Icons.Filled.PushPin, "Unpin this version"),
                    VersionsSheetActionPreview(
                        icon = Icons.Filled.Delete,
                        label = "Delete v4 · Unpin first to delete",
                        destructive = true,
                        enabled = false,
                    ),
                ),
            )
        }
    }
}

/**
 * Current version sheet: Restore and Delete are HIDDEN entirely
 * (pre-flight AC-005-023). Only View / Download / Pin (or Unpin) render.
 */
@PreviewTest
@Preview(
    name = "Version actions sheet - current",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_VERSIONS_PHONE,
)
@Composable
fun FoldioVersionActionsSheetCurrentPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfaceVersions {
            VersionsSheetContent(
                versionLabel = "v5",
                timestamp = "Tue, 6:08 PM",
                deviceName = "MacBook Pro",
                sizeLabel = "4.5 MB",
                deviceKind = VersionDeviceKind.LAPTOP,
                actions = listOf(
                    VersionsSheetActionPreview(Icons.Filled.Visibility, "View this version"),
                    VersionsSheetActionPreview(Icons.Filled.Download, "Download v5"),
                    VersionsSheetActionPreview(Icons.Filled.PushPin, "Pin this version"),
                ),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Composed FileVersionsScreen states — design-cache §13 goldens block.
// The screen composable is private; we mirror its body composition with the
// same public DS atoms so visual regressions in layout / spacing / token
// usage still surface.
// ---------------------------------------------------------------------------

private data class VersionsRowFixture(
    val id: String,
    val versionLabel: String,
    val timestamp: String,
    val deviceName: String,
    val sizeLabel: String,
    val deviceKind: VersionDeviceKind,
    val state: FoldioVersionState,
    val isPinned: Boolean,
)

private val mixedListFixtures = listOf(
    VersionsRowFixture(
        id = "v5",
        versionLabel = "v5",
        timestamp = "Tue, 6:08 PM",
        deviceName = "MacBook Pro",
        sizeLabel = "4.5 MB",
        deviceKind = VersionDeviceKind.LAPTOP,
        state = FoldioVersionState.CURRENT,
        isPinned = false,
    ),
    VersionsRowFixture(
        id = "v4",
        versionLabel = "v4",
        timestamp = "Tue, 5:42 PM",
        deviceName = "Pixel 7 Pro",
        sizeLabel = "4.4 MB",
        deviceKind = VersionDeviceKind.PHONE,
        state = FoldioVersionState.PINNED,
        isPinned = true,
    ),
    VersionsRowFixture(
        id = "v3",
        versionLabel = "v3",
        timestamp = "Tue, 4:18 PM",
        deviceName = "MacBook Pro",
        sizeLabel = "4.3 MB",
        deviceKind = VersionDeviceKind.LAPTOP,
        state = FoldioVersionState.DEFAULT,
        isPinned = false,
    ),
    VersionsRowFixture(
        id = "v2",
        versionLabel = "v2",
        timestamp = "Mon, 9:15 AM",
        deviceName = "iPad Pro",
        sizeLabel = "4.2 MB",
        deviceKind = VersionDeviceKind.TABLET,
        state = FoldioVersionState.DEFAULT,
        isPinned = false,
    ),
)

@Composable
private fun VersionsScreenShell(
    fileName: String,
    showOfflineBanner: Boolean = false,
    showErrorBanner: Boolean = false,
    body: @Composable (modifier: Modifier) -> Unit,
) {
    FoldioScaffold(
        topBar = {
            FoldioBrowseTopBar(
                title = "Versions · $fileName",
                variant = BrowseTopBarVariant.DEFAULT_LIST,
                onNavBack = {},
                actions = {
                    IconButton(onClick = {}) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = null,
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (showOfflineBanner) {
                FoldioInlineCard(
                    text = "You're offline. Version history is read-only.",
                    kind = InlineCardKind.WARNING,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            if (showErrorBanner) {
                FoldioInlineCard(
                    text = "Couldn't refresh. Showing the last known list.",
                    kind = InlineCardKind.ERROR,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    onDismiss = {},
                )
            }
            body(Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun VersionsList(rows: List<VersionsRowFixture>, enabled: Boolean = true) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            horizontal = 16.dp,
            vertical = 8.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(rows, key = { it.id }) { row ->
            FoldioVersionRow(
                versionLabel = row.versionLabel,
                timestamp = row.timestamp,
                deviceName = row.deviceName,
                sizeLabel = row.sizeLabel,
                deviceKind = row.deviceKind,
                state = row.state,
                isPinned = row.isPinned,
                enabled = enabled,
                onClick = {},
                onTogglePin = {},
                onOpenActions = {},
            )
        }
    }
}

@Composable
private fun VersionsSkeleton() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        repeat(3) { FoldioSkeletonRow() }
    }
}

/**
 * §13 golden: first-fetch skeleton — three FoldioSkeletonRow placeholders.
 */
@PreviewTest
@Preview(
    name = "Version history - loading skeleton",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_VERSIONS_PHONE,
    heightDp = PREVIEW_HEIGHT_VERSIONS_PHONE,
)
@Composable
fun VersionsScreenLoadingPreview() {
    FoldioTheme(darkTheme = true) {
        VersionsScreenShell(fileName = "Q1_Report.pdf") { _ ->
            VersionsSkeleton()
        }
    }
}

/**
 * §13 golden: empty state — practically unreachable in production (the history
 * count can never be 0 for an existing file) but documented so the empty path
 * is visually pinned.
 */
@PreviewTest
@Preview(
    name = "Version history - empty",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_VERSIONS_PHONE,
    heightDp = PREVIEW_HEIGHT_VERSIONS_PHONE,
)
@Composable
fun VersionsScreenEmptyPreview() {
    FoldioTheme(darkTheme = true) {
        VersionsScreenShell(fileName = "Q1_Report.pdf") { _ ->
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "No version history yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * §13 golden: mixed list — Current at top, a Pinned row, two ordinary
 * past versions.
 */
@PreviewTest
@Preview(
    name = "Version history - list",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_VERSIONS_PHONE,
    heightDp = PREVIEW_HEIGHT_VERSIONS_PHONE,
)
@Composable
fun VersionsScreenListPreview() {
    FoldioTheme(darkTheme = true) {
        VersionsScreenShell(fileName = "Q1_Report.pdf") { _ ->
            VersionsList(rows = mixedListFixtures)
        }
    }
}

/**
 * §13 golden: list + offline read-only banner. Row trailing buttons render
 * at 0.38α via the `enabled = false` path (OFF-002).
 */
@PreviewTest
@Preview(
    name = "Version history - list + offline",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_VERSIONS_PHONE,
    heightDp = PREVIEW_HEIGHT_VERSIONS_PHONE,
)
@Composable
fun VersionsScreenListOfflinePreview() {
    FoldioTheme(darkTheme = true) {
        VersionsScreenShell(
            fileName = "Q1_Report.pdf",
            showOfflineBanner = true,
        ) { _ ->
            VersionsList(rows = mixedListFixtures, enabled = false)
        }
    }
}

/**
 * §13 golden: list + revalidation-error banner (REL-003). Cache present,
 * background refresh failed — the inline ERROR card surfaces above the list
 * with the dismiss = retry affordance.
 */
@PreviewTest
@Preview(
    name = "Version history - list + error banner",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_VERSIONS_PHONE,
    heightDp = PREVIEW_HEIGHT_VERSIONS_PHONE,
)
@Composable
fun VersionsScreenListErrorBannerPreview() {
    FoldioTheme(darkTheme = true) {
        VersionsScreenShell(
            fileName = "Q1_Report.pdf",
            showErrorBanner = true,
        ) { _ ->
            VersionsList(rows = mixedListFixtures)
        }
    }
}

/**
 * §13 golden: full-screen error fallback — REL-003 path when no cache exists
 * AND the fetch failed. Rendered via [FoldioErrorState] (no list at all).
 */
@PreviewTest
@Preview(
    name = "Version history - error full",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_VERSIONS_PHONE,
    heightDp = PREVIEW_HEIGHT_VERSIONS_PHONE,
)
@Composable
fun VersionsScreenErrorFullPreview() {
    FoldioTheme(darkTheme = true) {
        VersionsScreenShell(fileName = "Q1_Report.pdf") { _ ->
            FoldioErrorState(
                message = "Couldn't load version history.",
                onRetry = {},
                primaryActionText = "Retry",
            )
        }
    }
}

/**
 * §13 golden: list + paginating footer spinner (AC-005-009). Rendered as the
 * list followed by [FoldioPaginationFooter] in LOADING state — the in-flight
 * "load more" affordance shown when an append page-fetch is active.
 */
@PreviewTest
@Preview(
    name = "Version history - paginating",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_VERSIONS_PHONE,
    heightDp = PREVIEW_HEIGHT_VERSIONS_PHONE,
)
@Composable
fun VersionsScreenPaginatingPreview() {
    FoldioTheme(darkTheme = true) {
        VersionsScreenShell(fileName = "Q1_Report.pdf") { _ ->
            Column(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.weight(1f)) {
                    VersionsList(rows = mixedListFixtures)
                }
                FoldioPaginationFooter(state = PaginationFooterState.LOADING)
            }
        }
    }
}

/**
 * §13 golden: cleanup-confirm dialog body (content stand-in). [FoldioDialog]
 * wraps `BasicAlertDialog` which layoutlib previews cannot window-host, so we
 * mirror the dialog Surface + Column shape directly. Same pattern other DS
 * goldens use for Dialog / ModalBottomSheet content. Focus is on the dialog
 * card itself; the underlying screen state is captured by the list golden
 * above.
 */
@PreviewTest
@Preview(
    name = "Version history - cleanup confirm",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_VERSIONS_PHONE,
)
@Composable
fun VersionsScreenCleanupConfirmPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfaceVersions {
            Surface(
                shape = FoldioTheme.shapes.dialogShape,
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.error.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Box(modifier = Modifier.size(width = 1.dp, height = 16.dp))
                    Text(
                        text = "Delete old versions?",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Box(modifier = Modifier.size(width = 1.dp, height = 8.dp))
                    Text(
                        text = "This removes every non-current, non-pinned version of " +
                            "Q1_Report.pdf. Pinned versions are kept.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Box(modifier = Modifier.size(width = 1.dp, height = 24.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        Text(
                            text = "Cancel",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                        Box(modifier = Modifier.size(width = 8.dp, height = 1.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(MaterialTheme.colorScheme.error)
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = "Delete",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onError,
                            )
                        }
                    }
                }
            }
        }
    }
}
