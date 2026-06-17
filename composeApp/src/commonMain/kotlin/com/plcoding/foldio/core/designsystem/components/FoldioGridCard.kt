package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme

/**
 * 170x170 grid tile per Figma `grid-card` (1120:1608).
 *
 * Layout per Figma — grid **item** `2587:15136` / grid **folder** `2565:14418`:
 *  - icon (top-left, 48dp tile)
 *  - sync badge (top-right corner) when [syncStatus] != null
 *  - kebab affordance (bottom-right corner) — only rendered when
 *    [onOverflowClick] != null
 *  - 2-line name + metadata sit between the icon and the kebab
 *
 * Selected state: blue ring around the card + filled check pill at the
 * top-left (overlapping the icon). The container background does NOT change
 * to a solid fill — that masked Selected state in the prior visual audit.
 *
 * #277-A: the sync badge + kebab mirror [FileItemRow]'s API so the grid view
 * reaches badge/overflow parity with the list view. As in the list row, a
 * **Synced folder draws NO badge** ([isFolder] && [syncStatus] == SYNCED) —
 * Synced is the clean folder default — while a Synced file still shows the
 * green check.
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
    // Files section suppresses the corner sync badge (device feedback) by
    // passing false; mirrors FileItemRow.showSyncBadge.
    showSyncBadge: Boolean = true,
    isFolder: Boolean = false,
    onOverflowClick: (() -> Unit)? = null,
) {
    // #277-A: folders never show a sync badge (product decision 2026-06-12) —
    // mirror FileItemRow; the badge is file-only.
    val effectiveSyncStatus: ItemSyncStatus? = when {
        syncStatus == null -> null
        !showSyncBadge -> null
        isFolder -> null
        else -> syncStatus
    }
    Box(
        modifier = modifier
            .size(170.dp)
            .clip(FoldioTheme.shapes.cardShape)
            .background(MaterialTheme.colorScheme.surface)
            .then(
                if (isSelected) {
                    Modifier.border(
                        width = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                        shape = FoldioTheme.shapes.cardShape,
                    )
                } else {
                    Modifier.border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outline,
                        shape = FoldioTheme.shapes.cardShape,
                    )
                },
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongPress,
            )
            .testTag("FoldioGridCard:$name")
            .padding(12.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(modifier = Modifier.size(48.dp)) { icon() }
            VerticalSpacer(height = 8.dp)
            Text(
                text = name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            VerticalSpacer(height = 4.dp)
            Text(
                text = metadata,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }

        // Sync badge anchored top-right.
        if (effectiveSyncStatus != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(2.dp),
            ) {
                SyncStatusIndicator(syncStatus = effectiveSyncStatus)
            }
        }

        // Selection check pill anchored top-left.
        if (isSelected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(14.dp),
                )
            }
        }

        // Kebab anchored bottom-right.
        if (onOverflowClick != null) {
            IconButton(
                onClick = onOverflowClick,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(28.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
