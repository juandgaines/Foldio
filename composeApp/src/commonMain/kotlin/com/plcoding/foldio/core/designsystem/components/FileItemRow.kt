package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.action_more_options
import org.jetbrains.compose.resources.stringResource

/**
 * Standard file/folder row used by FileBrowser, Recents, Search, MovePicker.
 *
 * v2 (DSM-003) adds two state axes from Figma `file-list-item · v2` (1375:8169):
 * - [selectionMode] — when true, render a leading checkbox so the user can
 *   visually distinguish "selection mode active" from "selection mode off".
 * - [isContextMenuOpen] — apply a `surfaceVariant` background tint while the
 *   long-press context menu is open.
 *
 * Drag-visual states (pickup / drop-valid / drop-invalid) are deferred until
 * the drag system lands in a later wave.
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
    isSelected: Boolean = false,
    selectionMode: Boolean = false,
    isContextMenuOpen: Boolean = false,
    onSelectionToggle: ((Boolean) -> Unit)? = null,
) {
    val backgroundColor = when {
        selectionMode && isSelected -> MaterialTheme.colorScheme.primaryContainer
        isSelected -> MaterialTheme.colorScheme.primaryContainer
        isContextMenuOpen -> MaterialTheme.colorScheme.surfaceVariant
        else -> MaterialTheme.colorScheme.surface
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(backgroundColor)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongPress,
            )
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selectionMode) {
            Checkbox(
                checked = isSelected,
                onCheckedChange = onSelectionToggle,
                modifier = Modifier.size(24.dp),
            )
            HorizontalSpacer(width = 12.dp)
        }

        icon()

        HorizontalSpacer(width = 12.dp)

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleSmall,
                color = if (isSelected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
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

        HorizontalSpacer(width = 8.dp)

        if (syncStatus != null) {
            SyncStatusIndicator(syncStatus = syncStatus)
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
