package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private const val MAX_INLINE_PATH_DEPTH = 4

/**
 * Breadcrumb path with optional collapsed + expanded overflow per Figma
 * `breadcrumb` (1110:1606).
 *
 * Default behaviour (no overflow params): renders the entire path inline with
 * horizontal scroll, wrapped in a pill-shaped surfaceVariant container per
 * Figma. This matches the legacy v1 contract used by FileBrowser.
 *
 * Overflow behaviour: pass [overflowExpanded] + [onOverflowExpandedChange] to
 * enable the collapsed renderer. When path depth > [MAX_INLINE_PwewATH_DEPTH],
 * the middle items collapse into a "…" chip; tapping it opens an anchored
 * popover listing the hidden folders styled to match the dark theme. State
 * is hoisted (DS rule).
 */
@Composable
fun FoldioBreadcrumb(
    path: List<BreadcrumbItem>,
    onItemClick: (String?) -> Unit,
    modifier: Modifier = Modifier,
    overflowExpanded: Boolean? = null,
    onOverflowExpandedChange: ((Boolean) -> Unit)? = null,
) {
    // Single-segment paths render nothing — wrap the whole body in if/else
    // rather than early-return so the composable always emits a deterministic
    // node shape from the composition tree's perspective.
    if (path.size > 1) {
        val collapseEnabled = overflowExpanded != null && onOverflowExpandedChange != null
        val needsCollapse = collapseEnabled && path.size > MAX_INLINE_PATH_DEPTH

        // remember keyed on path + needsCollapse so visible/hidden lists are not
        // recomputed on every recomposition (e.g. when overflowExpanded toggles).
        val visibleItems: List<BreadcrumbItem?> = remember(path, needsCollapse) {
            if (needsCollapse) {
                // [root, OVERFLOW_PLACEHOLDER, tail-2, tail-1, current]
                listOf(path.first(), null) + path.takeLast(MAX_INLINE_PATH_DEPTH - 2)
            } else {
                path
            }
        }
        val hiddenItems = remember(path, needsCollapse) {
            if (needsCollapse) {
                path.subList(1, path.size - (MAX_INLINE_PATH_DEPTH - 2))
            } else {
                emptyList()
            }
        }

        Column(modifier = modifier) {
            // UPG-015 (issue #90) — pill chrome rebuilt to match Figma `824:253`:
            //  - 1dp border via `outlineVariant`
            //  - 10dp corner radius (was 20dp)
            //  - 4dp gap between items, 15dp leading / 1dp trailing padding
            //  - 13sp Inter Medium text (current crumb in onSurface, ancestors
            //    in onSurfaceVariant — last-crumb emphasis is now textual, not
            //    color-coded with primary)
            //  - chevron_right separator at 14sp tint onSurfaceVariant
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                        shape = RoundedCornerShape(10.dp),
                    )
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 15.dp, end = 1.dp, top = 1.dp, bottom = 1.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                visibleItems.forEachIndexed { index, item ->
                    val isLast = index == visibleItems.lastIndex
                    if (item == null) {
                        Text(
                            text = "…",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .clickable { onOverflowExpandedChange?.invoke(true) }
                                .padding(horizontal = 4.dp),
                        )
                    } else {
                        val isCurrent = isLast
                        val color = if (isCurrent) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Text(
                            text = item.name,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = color,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = if (!isCurrent) {
                                Modifier.clickable { onItemClick(item.id) }
                            } else {
                                Modifier
                            },
                        )
                    }
                    if (!isLast) {
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
            // Overflow popover renders below the pill, outside the Row's clip so the
            // dark surfaceVariant tokens apply (Material3 DropdownMenu defaults paint
            // a tonal-elevation-tinted near-white surface that isn't overridable via
            // Modifier.background — we render inline instead).
            if (overflowExpanded == true && hiddenItems.isNotEmpty()) {
                OverflowPopover(
                    hidden = hiddenItems,
                    currentId = path.lastOrNull()?.id,
                    onPick = { id ->
                        onItemClick(id)
                        onOverflowExpandedChange?.invoke(false)
                    },
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun OverflowPopover(
    hidden: List<BreadcrumbItem>,
    currentId: String?,
    onPick: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        tonalElevation = 0.dp,
        shadowElevation = 8.dp,
    ) {
        Column(modifier = Modifier.widthIn(min = 200.dp)) {
            hidden.forEach { item ->
                val isCurrent = item.id == currentId
                OverflowMenuRow(
                    label = item.name,
                    isCurrent = isCurrent,
                    onClick = { onPick(item.id) },
                )
            }
        }
    }
}

@Composable
private fun OverflowMenuRow(
    label: String,
    isCurrent: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        color = if (isCurrent) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
    ) {
        Row(
            modifier = Modifier
                .width(280.dp)
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isCurrent) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
