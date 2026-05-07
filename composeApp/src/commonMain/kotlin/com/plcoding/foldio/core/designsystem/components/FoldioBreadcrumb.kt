package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private const val MAX_INLINE_PATH_DEPTH = 4

/**
 * Breadcrumb path with optional collapsed + expanded overflow per Figma
 * `breadcrumb` (1110:1606).
 *
 * Default behaviour (no overflow params): renders the entire path inline with
 * horizontal scroll. This matches the legacy v1 contract used by FileBrowser.
 *
 * Overflow behaviour: pass [overflowExpanded] + [onOverflowExpandedChange] to
 * enable the collapsed renderer. When path depth > [MAX_INLINE_PATH_DEPTH],
 * the middle items collapse into a "…" chip; tapping it opens a dropdown
 * listing the hidden folders. State is hoisted (DS rule).
 */
@Composable
fun FoldioBreadcrumb(
    path: List<BreadcrumbItem>,
    onItemClick: (String?) -> Unit,
    modifier: Modifier = Modifier,
    overflowExpanded: Boolean? = null,
    onOverflowExpandedChange: ((Boolean) -> Unit)? = null,
) {
    if (path.size <= 1) return

    val collapseEnabled = overflowExpanded != null && onOverflowExpandedChange != null
    val needsCollapse = collapseEnabled && path.size > MAX_INLINE_PATH_DEPTH

    val visibleItems: List<BreadcrumbItem?> = if (needsCollapse) {
        // [root, OVERFLOW_PLACEHOLDER, tail-2, tail-1, current]
        listOf(path.first(), null) + path.takeLast(MAX_INLINE_PATH_DEPTH - 2)
    } else {
        path
    }
    val hiddenItems = if (needsCollapse) {
        path.subList(1, path.size - (MAX_INLINE_PATH_DEPTH - 2))
    } else {
        emptyList()
    }

    Row(
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        visibleItems.forEachIndexed { index, item ->
            val isLast = index == visibleItems.lastIndex
            if (item == null) {
                OverflowChip(
                    expanded = overflowExpanded == true,
                    onExpandedChange = { onOverflowExpandedChange?.invoke(it) },
                    hidden = hiddenItems,
                    onPick = { id ->
                        onItemClick(id)
                        onOverflowExpandedChange?.invoke(false)
                    },
                )
            } else {
                val isCurrent = isLast
                val color = if (isCurrent) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = color,
                    modifier = if (!isCurrent) {
                        Modifier.clickable { onItemClick(item.id) }
                    } else {
                        Modifier
                    },
                )
            }
            if (!isLast) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun OverflowChip(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    hidden: List<BreadcrumbItem>,
    onPick: (String?) -> Unit,
) {
    Box {
        Text(
            text = "…",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .clickable { onExpandedChange(true) }
                .padding(horizontal = 4.dp),
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
        ) {
            hidden.forEach { item ->
                DropdownMenuItem(
                    text = { Text(item.name) },
                    onClick = { onPick(item.id) },
                )
            }
        }
    }
}
