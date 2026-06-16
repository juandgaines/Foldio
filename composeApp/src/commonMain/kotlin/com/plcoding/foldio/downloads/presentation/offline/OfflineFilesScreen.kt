package com.plcoding.foldio.downloads.presentation.offline

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.components.BottomSheetAction
import com.plcoding.foldio.core.designsystem.components.BrowseTopBarVariant
import com.plcoding.foldio.core.designsystem.components.FileTypeIcon
import com.plcoding.foldio.core.designsystem.components.FoldioBottomSheet
import com.plcoding.foldio.core.designsystem.components.FoldioBrowseTopBar
import com.plcoding.foldio.core.designsystem.components.FoldioEmptyState
import com.plcoding.foldio.core.designsystem.components.FoldioScaffold
import com.plcoding.foldio.core.designsystem.components.FoldioSkeletonRow
import com.plcoding.foldio.core.designsystem.components.FoldioVersionChip
import com.plcoding.foldio.core.designsystem.components.HorizontalSpacer
import com.plcoding.foldio.core.designsystem.theme.extended
import com.plcoding.foldio.core.presentation.util.formatFileSize
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.file_action_edit
import foldio.composeapp.generated.resources.offline_files_actions_a11y
import foldio.composeapp.generated.resources.offline_files_available
import foldio.composeapp.generated.resources.offline_files_older_version
import foldio.composeapp.generated.resources.offline_files_badge_a11y
import foldio.composeapp.generated.resources.offline_files_empty_subtitle
import foldio.composeapp.generated.resources.offline_files_empty_title
import foldio.composeapp.generated.resources.offline_files_remove_action
import foldio.composeapp.generated.resources.offline_files_row_a11y
import foldio.composeapp.generated.resources.offline_files_title
import foldio.composeapp.generated.resources.offline_files_version_short
import org.jetbrains.compose.resources.stringResource

/**
 * Stateless Offline Files screen (W5b / ADR-018). Lists every COMPLETED download
 * — files cached at rest and openable offline (ADR-019) — reached from Settings →
 * "Manage offline files" (Figma `1650:10319`). Receives [state] + dispatches
 * [OfflineFilesAction]; no ViewModel, no Koin, no side effects in composition.
 *
 * Layout:
 *  - [FoldioBrowseTopBar] titled "Offline files" with a back affordance (the only
 *    Scaffold on screen — ADR-003; the root `Column` in `App.kt` owns the bottom
 *    bar, and this is a pushed sub-screen so there is no bottom nav here anyway).
 *  - Body: a skeleton list while loading, the empty state when there are no
 *    offline files, otherwise the list of file rows.
 *
 * Each row renders the Figma `1650:10319` spec (file-type icon + name + "{size} ·
 * Available offline" + green cloud-check badge) PLUS an ADDED trailing remove
 * affordance the Figma frame is missing (`docs/pending/figma-impl-gaps.md`).
 */
@Composable
fun OfflineFilesScreen(
    state: OfflineFilesState,
    onAction: (OfflineFilesAction) -> Unit,
    modifier: Modifier = Modifier,
    // Phase 6c (PR #126-4): caller-provided snackbar host so the route can
    // surface OfflineFilesEvent.ShowError snackbars in this screen's scaffold.
    snackbarHostState: SnackbarHostState? = null,
) {
    FoldioScaffold(
        modifier = modifier,
        snackbarHostState = snackbarHostState,
        topBar = {
            FoldioBrowseTopBar(
                title = stringResource(Res.string.offline_files_title),
                variant = BrowseTopBarVariant.DEFAULT_LIST,
                onNavBack = { onAction(OfflineFilesAction.OnBackClick) },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            when {
                state.isLoading -> OfflineFilesSkeleton()
                state.files.isEmpty() -> FoldioEmptyState(
                    message = stringResource(Res.string.offline_files_empty_title),
                    subtitle = stringResource(Res.string.offline_files_empty_subtitle),
                    icon = Icons.Default.CloudOff,
                )
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(items = state.files, key = { it.fileId }) { row ->
                        OfflineFileItem(row = row, onAction = onAction)
                    }
                }
            }
        }

        state.selectedRowForActions?.let { row ->
            OfflineFileActionsSheet(row = row, onAction = onAction)
        }
    }
}

/** #146/#290: kebab actions sheet — Edit (external editor) + Remove from offline. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OfflineFileActionsSheet(
    row: OfflineFileRow,
    onAction: (OfflineFilesAction) -> Unit,
) {
    // Only Edit + Remove apply to a local cached copy (#290) — no remote-only
    // Rename/Move/Delete, no Share.
    val actions = listOf(
        BottomSheetAction(
            icon = Icons.Default.Edit,
            label = stringResource(Res.string.file_action_edit),
            onClick = { onAction(OfflineFilesAction.OnEditClick(row.fileId)) },
        ),
        BottomSheetAction(
            icon = Icons.Default.CloudOff,
            label = stringResource(Res.string.offline_files_remove_action),
            onClick = { onAction(OfflineFilesAction.OnRemoveClick(row.fileId)) },
        ),
    )
    FoldioBottomSheet(
        onDismiss = { onAction(OfflineFilesAction.DismissActionsSheet) },
        actions = actions,
        header = {
            Text(
                text = row.displayName,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        },
    )
}

/** Three placeholder rows while the first feed emission lands (no layout shift). */
@Composable
private fun OfflineFilesSkeleton() {
    Column(modifier = Modifier.fillMaxSize().padding(top = 8.dp)) {
        repeat(3) {
            FoldioSkeletonRow(modifier = Modifier.padding(horizontal = 16.dp))
        }
    }
}

/**
 * A single offline-file card: the 48dp file-type icon, the file name, the
 * "{size} · Available offline" metadata line, a green cloud-check status badge,
 * and the ADDED trailing remove (evict) affordance.
 */
@Composable
private fun OfflineFileItem(
    row: OfflineFileRow,
    onAction: (OfflineFilesAction) -> Unit,
) {
    val available = stringResource(Res.string.offline_files_available)
    val olderVersion = stringResource(Res.string.offline_files_older_version)
    // "{size} · v{N} · Available offline" (Figma 1650:10329). Each segment is
    // optional: a null size or null version drops just its own "· …" part, so the
    // line degrades to "v{N} · Available offline" / "{size} · Available offline" /
    // "Available offline".
    val versionLabel = row.versionNumber
        ?.let { stringResource(Res.string.offline_files_version_short, it) }
    val metadata = listOfNotNull(
        row.sizeBytes?.let { formatFileSize(it) },
        versionLabel,
        available,
    ).joinToString(" · ")
    // #163: fold the stale flag into the a11y line — the Row sets one
    // contentDescription, so the chip's own text isn't read separately.
    val a11yMetadata = if (row.isStale) "$metadata · $olderVersion" else metadata
    val rowDescription = stringResource(
        Res.string.offline_files_row_a11y,
        row.displayName,
        a11yMetadata,
    )
    val actionsDescription =
        stringResource(Res.string.offline_files_actions_a11y, row.displayName)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .heightIn(min = 72.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("offline-file-row")
            .semantics { contentDescription = rowDescription },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FileTypeIcon(
            isFolder = false,
            extension = row.displayName.substringAfterLast('.', missingDelimiterValue = ""),
            containerSize = 48.dp,
            glyphSize = 22.dp,
            shape = RoundedCornerShape(10.dp),
        )
        HorizontalSpacer(width = 12.dp)
        OfflineFileTextColumn(
            name = row.displayName,
            metadata = metadata,
            modifier = Modifier.weight(1f),
        )
        HorizontalSpacer(width = 8.dp)
        // #163: trailing "Older version" chip when the pinned copy is stale.
        if (row.isStale) {
            FoldioVersionChip(label = olderVersion)
            HorizontalSpacer(width = 8.dp)
        }
        // Green cloud-check badge (Figma 1650:10319) — STATUS only, no tap.
        OfflineBadge()
        // #146: row kebab → actions sheet.
        IconButton(
            onClick = { onAction(OfflineFilesAction.OnOverflowClick(row.fileId)) },
            modifier = Modifier.size(24.dp),
        ) {
            Icon(
                imageVector = Icons.Default.MoreVert,
                contentDescription = actionsDescription,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun RowScope.OfflineFileTextColumn(
    name: String,
    metadata: String,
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
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 20dp green-filled circle with a cloud-check glyph — "downloaded & offline". */
@Composable
private fun OfflineBadge() {
    Box(
        modifier = Modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.extended.success),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Default.CloudDone,
            contentDescription = stringResource(Res.string.offline_files_badge_a11y),
            // Dark glyph reads clearly on the green fill (no flat onSuccess token).
            tint = MaterialTheme.colorScheme.scrim,
            modifier = Modifier.size(12.dp),
        )
    }
}
