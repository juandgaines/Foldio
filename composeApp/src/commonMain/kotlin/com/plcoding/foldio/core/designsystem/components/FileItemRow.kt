package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.action_more_options
import foldio.composeapp.generated.resources.drag_state_being_moved
import foldio.composeapp.generated.resources.drag_state_drop_invalid
import foldio.composeapp.generated.resources.drag_state_drop_valid
import org.jetbrains.compose.resources.stringResource

/**
 * Selection-mode visibility for [FileItemRow]. The legacy `isSelected: Boolean`
 * still works for callers that haven't migrated; new callers pass [selection]
 * to express the three-state selection axis from Figma `file-list-item · v2`
 * (1375:8169):
 *  - [None] — no checkbox, no highlight (default browsing).
 *  - [Checked] — checkbox rendered + checked + row in primary-tint highlight.
 *  - [Unchecked] — checkbox rendered + unchecked + row in default surface
 *    (the screen is in selection mode but the user hasn't picked this row).
 */
enum class FileItemRowSelection { None, Checked, Unchecked }

/**
 * Drag visual state for [FileItemRow]. Matches the Drag axis declared in
 * Figma `file-list-item · v2` (1375:8169) and the Files browsing states:
 *  - [None] — default; row participates in drag-and-drop but isn't currently
 *    being dragged or hovered.
 *  - [Pickup] — this row IS the one being dragged; slight scale-up via
 *    transparency + elevated outline (state 35 `1167:4549`).
 *  - [DropValid] — this row is a valid drop target while another row is being
 *    dragged; primary-tinted border (state 36 `1167:4648`).
 *  - [DropInvalid] — this row is NOT a valid drop target; error-tinted border
 *    + reduced alpha (state 37 `1167:4740`).
 *
 * Sealed (not enum) because future variants (e.g. `DropValid(reason: String)`)
 * may want payload; today the four objects are sufficient.
 */
sealed interface FileItemRowDragState {
    data object None : FileItemRowDragState
    data object Pickup : FileItemRowDragState
    data object DropValid : FileItemRowDragState
    data object DropInvalid : FileItemRowDragState
}

/**
 * Standard file/folder row used by FileBrowser, Recents, Search, MovePicker.
 *
 * v2 (DSM-003 + Phase E PR-3) covers the Kind × Selection × ContextMenu × Drag
 * subset of Figma `file-list-item · v2` (1375:8169). The Sync axis is owned
 * by [syncStatus] / [SyncStatusIndicator] and is independent of this row's
 * other state axes.
 *
 * State precedence for the background tint:
 *  1. [dragState] `DropValid` / `DropInvalid` paint a coloured border that
 *     overlays whatever surface tint the selection / context-menu state set.
 *  2. [dragState] `Pickup` reduces overall alpha so the row reads as "being
 *     moved" while a drag is in flight.
 *  3. Selection=Checked (or legacy [isSelected]=true) → primary-container fill.
 *  4. Selection=Unchecked → default surface (just like None) BUT the leading
 *     checkbox renders so the user sees the row is selectable.
 *  5. [isContextMenuOpen] → `surfaceVariant` tint (subtle row highlight while
 *     the kebab popup is open).
 *  6. Otherwise → `surface`.
 *
 * The legacy `isSelected: Boolean` + `selectionMode: Boolean` pair is kept
 * for unmigrated call sites (HomeScreen, RecentsScreen, FileBrowserScreen do
 * not pass selection state today). When [selection] != [FileItemRowSelection.None],
 * it overrides the legacy flags.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileItemRow(
    icon: @Composable () -> Unit,
    name: String,
    metadata: String,
    onClick: () -> Unit,
    onOverflowClick: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
    syncStatus: ItemSyncStatus? = null,
    // When false the trailing sync badge plate is suppressed but the
    // sync-derived offline dim is preserved. Files section sets this false
    // (device feedback: the per-row badge clutters the browser) while keeping
    // [syncStatus] so UNAVAILABLE rows still dim.
    showSyncBadge: Boolean = true,
    isFolder: Boolean = false,
    isSelected: Boolean = false,
    selectionMode: Boolean = false,
    isContextMenuOpen: Boolean = false,
    onSelectionToggle: ((Boolean) -> Unit)? = null,
    selection: FileItemRowSelection = FileItemRowSelection.None,
    dragState: FileItemRowDragState = FileItemRowDragState.None,
    dragOverrideMetadata: String? = null,
) {
    // Reconcile the sealed selection axis with the legacy boolean params so
    // unmigrated callers (HomeScreen etc.) keep working unchanged.
    val effectiveSelection: FileItemRowSelection = when {
        selection != FileItemRowSelection.None -> selection
        selectionMode && isSelected -> FileItemRowSelection.Checked
        selectionMode -> FileItemRowSelection.Unchecked
        isSelected -> FileItemRowSelection.Checked
        else -> FileItemRowSelection.None
    }
    val checkboxVisible = effectiveSelection != FileItemRowSelection.None
    val isChecked = effectiveSelection == FileItemRowSelection.Checked

    // #197 offline contrast: an Unavailable item (pinned for offline but bytes
    // not yet here) renders its primary text — and, for folders, its glyph —
    // at onSurfaceVariant instead of onSurface, distinguishing "pinned but not
    // yet readable here" from everything that is locally available. This is a
    // token swap (onSurface → onSurfaceVariant), not a whole-row alpha.
    val isOfflineDimmed = syncStatus == ItemSyncStatus.UNAVAILABLE

    // #197: folders never show a sync badge (product decision 2026-06-12) — a
    // folder is a container, its sync state is ambiguous, so the badge is
    // file-only. Files render the badge for every state.
    val effectiveSyncStatus: ItemSyncStatus? = when {
        syncStatus == null -> null
        !showSyncBadge -> null
        isFolder -> null
        else -> syncStatus
    }

    val backgroundColor = when {
        isChecked -> MaterialTheme.colorScheme.primaryContainer
        isContextMenuOpen -> MaterialTheme.colorScheme.surfaceVariant
        else -> MaterialTheme.colorScheme.surface
    }

    val borderColor: Color? = when (dragState) {
        FileItemRowDragState.DropValid -> MaterialTheme.colorScheme.primary
        FileItemRowDragState.DropInvalid -> MaterialTheme.colorScheme.error
        FileItemRowDragState.Pickup -> MaterialTheme.colorScheme.outline
        FileItemRowDragState.None -> null
    }

    // Pickup state lowers the row alpha; DropInvalid also reduces alpha a bit
    // so the row reads "you can't put it here". DropValid stays full alpha.
    val rowAlpha = when (dragState) {
        FileItemRowDragState.Pickup -> 0.6f
        FileItemRowDragState.DropInvalid -> 0.85f
        else -> 1f
    }

    val dragStateDescription: String? = when (dragState) {
        FileItemRowDragState.Pickup -> stringResource(Res.string.drag_state_being_moved)
        FileItemRowDragState.DropValid -> stringResource(Res.string.drag_state_drop_valid)
        FileItemRowDragState.DropInvalid -> stringResource(Res.string.drag_state_drop_invalid)
        FileItemRowDragState.None -> null
    }

    val semanticsModifier = if (dragStateDescription != null) {
        Modifier.semantics { stateDescription = dragStateDescription }
    } else {
        Modifier
    }

    val borderModifier = if (borderColor != null) {
        Modifier.border(
            width = 2.dp,
            color = borderColor,
            shape = RoundedCornerShape(12.dp),
        )
    } else {
        Modifier
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .alpha(rowAlpha)
            .clip(RoundedCornerShape(12.dp))
            .background(backgroundColor)
            .then(borderModifier)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongPress,
            )
            .then(semanticsModifier)
            .testTag("FileItemRow:$name")
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (checkboxVisible) {
            Checkbox(
                checked = isChecked,
                onCheckedChange = onSelectionToggle,
                modifier = Modifier
                    .size(24.dp)
                    .testTag("FileItemRow:checkbox"),
            )
            HorizontalSpacer(width = 12.dp)
        }

        // Offline-dimmed folder glyph: the icon is a caller-provided slot, so we
        // dim it via alpha rather than recolouring (FileTypeIcon owns its own
        // tint). Only applied for UNAVAILABLE, matching the row-name token swap.
        if (isOfflineDimmed) {
            Box(modifier = Modifier.alpha(0.5f)) { icon() }
        } else {
            icon()
        }

        HorizontalSpacer(width = 12.dp)

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleSmall,
                color = when {
                    isChecked -> MaterialTheme.colorScheme.onPrimaryContainer
                    // #197 offline contrast: Unavailable rows dim the name.
                    isOfflineDimmed -> MaterialTheme.colorScheme.onSurfaceVariant
                    else -> MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // When a drag is hovering this row, the consumer can override the
            // metadata line with "Drop to move here" / "Can't move here" per
            // Figma states 36 / 37. The metadata colour shifts to match.
            val metadataColor = when (dragState) {
                FileItemRowDragState.DropValid -> MaterialTheme.colorScheme.primary
                FileItemRowDragState.DropInvalid -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Text(
                text = dragOverrideMetadata ?: metadata,
                style = MaterialTheme.typography.bodyMedium,
                color = metadataColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        HorizontalSpacer(width = 8.dp)

        if (effectiveSyncStatus != null) {
            SyncStatusIndicator(syncStatus = effectiveSyncStatus)
            HorizontalSpacer(width = 8.dp)
        }

        IconButton(onClick = onOverflowClick) {
            Icon(
                imageVector = Icons.Default.MoreVert,
                contentDescription = stringResource(Res.string.action_more_options),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}
