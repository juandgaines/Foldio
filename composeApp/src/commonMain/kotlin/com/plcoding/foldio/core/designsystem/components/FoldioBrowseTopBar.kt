package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import foldio.composeapp.generated.resources.ds_browse_top_bar_back_a11y
import org.jetbrains.compose.resources.stringResource

/**
 * Top bar for browse-style screens per Figma `app-bar / browse` (1123:1636).
 *
 * Four variants govern the action-row layout:
 * - DEFAULT_GRID / DEFAULT_LIST -> regular title + actions (e.g. grid/list
 *   toggle + overflow).
 * - SELECTION -> selection-mode count instead of title (e.g. "3 selected"),
 *   bulk-action icons in the row.
 * - SEARCH -> search field replaces the title (caller provides via the
 *   [actions] slot or wraps with their own search bar).
 *
 * Title vs count is provided via [title]; the variant just signals layout
 * intent so callers can adjust their action set.
 *
 * Consumes the top system-bar inset via [statusBarsPadding] (like Material3
 * `TopAppBar` does), so when placed in a `FoldioScaffold` `topBar` slot the bar
 * sits below the status bar rather than under it. Intended as a top-of-screen
 * bar; do not nest it under another inset-consuming bar (padding would double).
 */
enum class BrowseTopBarVariant {
    DEFAULT_GRID,
    DEFAULT_LIST,
    SELECTION,
    SEARCH,
}

@Composable
fun FoldioBrowseTopBar(
    title: String,
    variant: BrowseTopBarVariant,
    modifier: Modifier = Modifier,
    onNavBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .height(56.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onNavBack != null) {
            IconButton(onClick = onNavBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(Res.string.ds_browse_top_bar_back_a11y),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(24.dp),
                )
            }
        } else {
            Box(modifier = Modifier.size(48.dp)) // visual symmetry slot
        }
        Text(
            text = title,
            style = when (variant) {
                BrowseTopBarVariant.SELECTION -> MaterialTheme.typography.titleMedium
                BrowseTopBarVariant.SEARCH -> MaterialTheme.typography.titleMedium
                else -> MaterialTheme.typography.titleLarge
            },
            color = if (variant == BrowseTopBarVariant.SELECTION) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 4.dp),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            actions()
        }
    }
}
