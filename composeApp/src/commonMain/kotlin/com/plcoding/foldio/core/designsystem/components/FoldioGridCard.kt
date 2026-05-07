package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme

/**
 * 170x170 grid tile per Figma `grid-card` (1120:1608). Two kinds (file +
 * folder) shape the icon slot via the [icon] composable. Two states
 * (Default + Selected) drive container fill.
 *
 * Wave 2 ships list view only — defer consumer migration. Component lands
 * now so the grid step in the next wave doesn't churn DS.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FoldioGridCard(
    icon: @Composable () -> Unit,
    name: String,
    metadata: String,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
    syncStatus: ItemSyncStatus? = null,
) {
    val container = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val labelColor = if (isSelected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Box(
        modifier = modifier
            .size(170.dp)
            .clip(FoldioTheme.shapes.cardShape)
            .background(container)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outline,
                shape = FoldioTheme.shapes.cardShape,
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongPress,
            )
            .padding(12.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(modifier = Modifier.size(48.dp)) { icon() }
            VerticalSpacer(height = 8.dp)
            Text(
                text = name,
                style = MaterialTheme.typography.titleSmall,
                color = labelColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            VerticalSpacer(height = 4.dp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = metadata,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (syncStatus != null) {
                    SyncStatusIndicator(syncStatus = syncStatus)
                }
            }
        }
    }
}
