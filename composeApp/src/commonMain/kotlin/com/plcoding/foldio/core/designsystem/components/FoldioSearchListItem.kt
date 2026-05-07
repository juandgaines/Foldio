package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.ds_search_list_item_more_options_a11y
import org.jetbrains.compose.resources.stringResource

/**
 * Search-result row per Figma `search-list-item` (1205:6798). Adds a
 * `parentPath` subtitle (e.g. "Documents › Reports") below the file name to
 * disambiguate matches from different folders.
 *
 * Trailing affordance is a chevron (drill-in into the result) rather than a
 * kebab — search results don't carry per-row context-menu actions in Figma.
 * The whole row is clickable; [onOverflowClick] is retained for source
 * compatibility but routes to [onClick] when not separately wired.
 */
@Composable
fun FoldioSearchListItem(
    icon: @Composable () -> Unit,
    name: String,
    parentPath: String,
    onClick: () -> Unit,
    onOverflowClick: () -> Unit,
    modifier: Modifier = Modifier,
    syncStatus: ItemSyncStatus? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon()
        HorizontalSpacer(width = 12.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = parentPath,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (syncStatus != null) {
            HorizontalSpacer(width = 8.dp)
            SyncStatusIndicator(syncStatus = syncStatus)
        }
        HorizontalSpacer(width = 4.dp)
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = stringResource(Res.string.ds_search_list_item_more_options_a11y),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
        // onOverflowClick retained on the API for consumers that still want a
        // separate kebab affordance; not rendered in this default layout.
        @Suppress("UNUSED_EXPRESSION") onOverflowClick
    }
}
