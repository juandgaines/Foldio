package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

// UPG-016 F1 — inline-pill overflow budget. The pill shows at most
// MAX_VISIBLE_ELEMENTS visible elements (counting the ellipsis marker as one).
// When the path has more crumbs than that, the head collapses to
// `[Root, …, current]` — Root stays visible as a stable anchor, current is
// always the trailing crumb, and the ellipsis represents every intermediate.
// The expanded popover always shows the FULL path regardless.
private const val MAX_VISIBLE_ELEMENTS = 3

private sealed interface BreadcrumbElement {
    data object Ellipsis : BreadcrumbElement
    data class Item(val item: BreadcrumbItem) : BreadcrumbElement
}

private fun buildVisibleElements(path: List<BreadcrumbItem>): List<BreadcrumbElement> {
    return if (path.size <= MAX_VISIBLE_ELEMENTS) {
        path.map { BreadcrumbElement.Item(it) }
    } else {
        listOf(
            BreadcrumbElement.Item(path.first()),
            BreadcrumbElement.Ellipsis,
            BreadcrumbElement.Item(path.last()),
        )
    }
}

/**
 * Breadcrumb path matching Figma `breadcrumb` (1110:1606) — `Default` + `Expanded`
 * variants.
 *
 * Default state (everywhere, including tablet rail + dialog header): pill-shaped
 * surface with horizontally-scrollable crumbs. The current (last) crumb is
 * rendered in `onSurface`; ancestors in `onSurfaceVariant`. Ancestor crumbs are
 * tappable (calls `onItemClick(id)`); the current crumb is non-interactive.
 *
 * Expanded state (mobile file-browser only — gated via [expandable]): when
 * `expandable && path.size > 1`, a `KeyboardArrowDown` 14dp hint icon renders
 * BELOW the pill as the affordance, and the current crumb becomes tappable to
 * toggle [expanded] via [onExpandedChange]. When [expanded] is true a popover
 * anchored below the pill enumerates the entire path (Root + ancestors +
 * current); the selected row is the current folder, marked with a trailing
 * `Check` glyph and primary tint.
 *
 * State is hoisted (DS rule [[feedback_no_remember_in_ds_components]]). The
 * dialog header / tablet rail must pass `expandable = false` (the default) so
 * they never expand.
 *
 * @param path Crumb chain from root to current. `id == null` denotes the Root.
 * @param onItemClick Invoked when a non-current crumb is tapped (or when an
 *   ancestor row in the expanded popover is tapped). The popover also calls
 *   `onItemClick(item.id)` for the current row, but the caller is free to
 *   ignore taps where `id == path.last().id`.
 * @param modifier First optional param per DS convention.
 * @param expandable When true AND `path.size > 1`, enables the popover
 *   affordance + tap-to-toggle on the current crumb. Default false preserves
 *   every existing caller (tablet rail, dialog header).
 * @param expanded Hoisted popover-visible state. Ignored when
 *   `expandable == false`.
 * @param onExpandedChange Callback to flip [expanded]. Required when
 *   `expandable == true`.
 */
@Composable
fun FoldioBreadcrumb(
    path: List<BreadcrumbItem>,
    onItemClick: (String?) -> Unit,
    modifier: Modifier = Modifier,
    expandable: Boolean = false,
    expanded: Boolean = false,
    onExpandedChange: ((Boolean) -> Unit)? = null,
) {
    if (path.size <= 1) return

    // Smart-cast across composable closures doesn't survive — capture the
    // non-null callback into a local val so the popover render path doesn't
    // need a safe call on every recomposition.
    val expandCallback: ((Boolean) -> Unit) = (if (expandable) onExpandedChange else null) ?: { /* no-op */ }
    val expansionEnabled = expandable && onExpandedChange != null

    val visibleElements = buildVisibleElements(path)

    Column(modifier = modifier) {
        // UPG-015 + UPG-016 — pill chrome per Figma `824:253`:
        //  - 1dp border via `outlineVariant`
        //  - 10dp corner radius
        //  - 4dp gap between items, 15dp leading / 1dp trailing padding
        //  - 13sp Inter Medium text (current crumb in onSurface, ancestors
        //    in onSurfaceVariant)
        //  - chevron_right separator at 14sp tint **outline** (UPG-016 A9 fix
        //    — was onSurfaceVariant which is too light)
        //  - UPG-016 F1: when the path exceeds [MAX_INLINE_CRUMBS] logical
        //    elements, an ellipsis marker `…` replaces the head and only the
        //    tail crumbs render inline. The expanded popover shows the full
        //    chain regardless.
        // UPG-016 pinned-trailing layout — splits the pill body into three
        // logical regions so the CURRENT crumb is always visible on the right,
        // regardless of how wide the ancestor chain is:
        //   1. Leading scrollable region — all elements EXCEPT the last
        //      `BreadcrumbElement.Item`. `Modifier.weight(1f, fill = false)`
        //      lets the region shrink when the trailing crumb claims space
        //      and expand into available room when there's any. A
        //      `LaunchedEffect(visibleElements)` auto-scrolls this region to
        //      its END so the most-recent ancestor sits adjacent to the
        //      pinned current crumb when the chain overflows.
        //   2. Implicit separator chevron — drawn after each leading element
        //      (the same chevron that previously rendered via `if (!isLast)`).
        //      That means there's always a chevron between the last ancestor
        //      and the pinned current.
        //   3. Trailing pinned region — the current crumb. Bounded by
        //      `widthIn(max = 180.dp)` + `TextOverflow.Ellipsis` so a
        //      pathologically long current name ellipsizes inside its bounds
        //      instead of clipping off the right edge.
        val lastItemIndex = visibleElements.indexOfLast { it is BreadcrumbElement.Item }
        val leadingElements = if (lastItemIndex >= 0) {
            visibleElements.subList(0, lastItemIndex)
        } else {
            visibleElements
        }
        val trailingItem: BreadcrumbItem? = (visibleElements.getOrNull(lastItemIndex) as? BreadcrumbElement.Item)?.item
        val leadingScrollState = rememberScrollState()
        LaunchedEffect(visibleElements) {
            leadingScrollState.animateScrollTo(leadingScrollState.maxValue)
        }
        Row(
            modifier = Modifier
                .height(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                    shape = RoundedCornerShape(10.dp),
                )
                .padding(start = 15.dp, end = 12.dp, top = 1.dp, bottom = 1.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (leadingElements.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .horizontalScroll(leadingScrollState),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    leadingElements.forEach { element ->
                        when (element) {
                            BreadcrumbElement.Ellipsis -> {
                                val ellipsisModifier = if (expansionEnabled) {
                                    Modifier.clickable { expandCallback.invoke(true) }
                                } else {
                                    Modifier
                                }
                                Text(
                                    text = "…",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    modifier = ellipsisModifier.width(12.dp),
                                )
                            }
                            is BreadcrumbElement.Item -> {
                                val item = element.item
                                Text(
                                    text = item.name,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.clickable { onItemClick(item.id) },
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
            if (trailingItem != null) {
                val trailingModifier = if (expansionEnabled) {
                    Modifier.clickable { expandCallback.invoke(!expanded) }
                } else {
                    Modifier
                }
                Text(
                    text = trailingItem.name,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = trailingModifier.widthIn(max = 180.dp),
                )
            }
        }

        // UPG-016 B3/F2 — chevron-down hint belongs to the Expanded variant
        // only. Render when the popover is open (`expansionEnabled && expanded`)
        // so the Default state stays chrome-clean per Figma `1110:1606` left
        // crop. (Earlier impl rendered whenever `expansionEnabled`; designer
        // audit 2026-05-15 confirmed that was a drift.)
        if (expansionEnabled && expanded) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
            }
        }

        // UPG-016 B4/B5 — expanded popover. We use a Compose `Popup` (NOT
        // Material3 `DropdownMenu`) so the Surface color is fully controllable:
        // M3 paints a tonal-elevation-tinted near-white surface that does not
        // honor a custom background modifier.
        if (expansionEnabled && expanded) {
            Popup(
                onDismissRequest = { expandCallback.invoke(false) },
                properties = PopupProperties(focusable = true),
                offset = IntOffset(x = 0, y = with(androidx.compose.ui.platform.LocalDensity.current) { 4.dp.roundToPx() }),
            ) {
                BreadcrumbExpandedPanel(
                    path = path,
                    onPick = { id ->
                        onItemClick(id)
                        expandCallback.invoke(false)
                    },
                )
            }
        }
    }
}

/**
 * Internal: the popover panel content of [FoldioBreadcrumb] when expanded.
 *
 * Exposed for screenshot test infrastructure that needs to render the panel
 * directly — Compose `Popup` does not paint into layoutlib previews (same
 * limitation as `Dialog` / `ModalBottomSheet`). Production callers MUST use
 * [FoldioBreadcrumb] with `expandable=true`; this panel is not part of the
 * stable public surface.
 */
@Composable
fun BreadcrumbExpandedPanel(
    path: List<BreadcrumbItem>,
    onPick: (String?) -> Unit,
) {
    val selectedId = path.last().id
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 0.dp,
        shadowElevation = 8.dp,
    ) {
        Column(
            modifier = Modifier
                .width(280.dp)
                .padding(6.dp),
        ) {
            path.forEachIndexed { index, item ->
                BreadcrumbExpandedRow(
                    item = item,
                    isRoot = item.id == null,
                    isSelected = item.id == selectedId,
                    onClick = { onPick(item.id) },
                )
            }
        }
    }
}

@Composable
private fun BreadcrumbExpandedRow(
    item: BreadcrumbItem,
    isRoot: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val rowBackground = if (isSelected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    } else {
        androidx.compose.ui.graphics.Color.Transparent
    }
    val accent = if (isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val labelColor = if (isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(rowBackground)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = if (isRoot) Icons.Default.Home else Icons.Default.Folder,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = item.name,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = labelColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (isSelected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
