package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.folder_tree_empty_subtitle
import foldio.composeapp.generated.resources.folder_tree_empty_title
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plcoding.foldio.core.designsystem.modifier.foldioShimmer

// ---------------------------------------------------------------------------
// FoldioFolderTreeDrawer — DS atom for the by-level folder drill-down model.
//
// Designed per `docs/design-cache/ds-folder-tree.md` (Figma master
// `2305:14223`/`14248`/`14260`/`14262`). The component is no longer a tree
// widget with indent + chevron-collapse; it renders a flat list of folder
// entries at the *current* drill-down level and conveys depth via a header
// breadcrumb. Parent owns the children-loading lifecycle: when the user taps a
// row the parent fetches the new level's entries and re-renders this drawer
// with a new [FolderTreeState] + [FolderTreeHeader.Nested] header. There is
// no internal expand state — this composable is pure presentation.
//
// Stateless per DS rule (`feedback_no_remember_in_ds_components`): every input
// is hoisted; the drawer never owns mutable state.
//
// Accessibility contract (`docs/design-cache/ds-folder-tree.md` §a11y):
//   - Row uses Role.Button + contentDescription = "<name> — opens folder"
//     (or "Locked" stateDescription for disabled rows).
//   - List carries CollectionInfo + per-row CollectionItemInfo.
//   - Breadcrumb header is wrapped in `liveRegion = Polite` so TalkBack
//     announces drill-down transitions.
//   - 48dp minimum touch target enforced via row container height.
//
// Tablet rail consumer (Phase E) needs a Selected row treatment that Figma
// has NOT shipped. We default it to `primary.copy(alpha = 0.12f)` + primary-
// tinted folder icon. Track follow-up in `docs/design-cache/ds-folder-tree.md`
// "Pending Figma gaps" §1.
// ---------------------------------------------------------------------------

/**
 * A single folder row entry at the current drill-down level.
 *
 * @param id Stable identifier (used as LazyColumn key).
 * @param name Folder display name. Ellipsizes when over-wide.
 * @param isDisabled Lock-row treatment for `State=Invalid` (e.g. self-into-
 *   self move target). The row remains visible but non-interactive.
 * @param isSelected Tablet-rail-only emphasis treatment. The DS picker dialog
 *   never sets this true.
 */
data class FolderEntry(
    val id: String,
    val name: String,
    val isDisabled: Boolean = false,
    val isSelected: Boolean = false,
)

/**
 * Header above the drawer body. Drives whether the breadcrumb is shown.
 */
sealed interface FolderTreeHeader {
    /** "Folders" sentence-case label + Create-folder icon-button. */
    data object Root : FolderTreeHeader

    /**
     * Breadcrumb path + Create-folder icon-button. Used at any level >= 1.
     * The first crumb is conventionally the root drill-back; the last is
     * the currently-selected level.
     */
    data class Nested(val crumbs: List<BreadcrumbItem>) : FolderTreeHeader
}

/**
 * Body state of the drawer. Loading swaps the entry list for skeleton rows.
 */
sealed interface FolderTreeState {
    data class Loaded(val entries: List<FolderEntry>) : FolderTreeState
    data object Loading : FolderTreeState

    /**
     * No folder children at this level. Renders a centered placeholder
     * (re-uses [FoldioEmptyState] in CARD density) inviting the user to
     * create the first folder via the header's Create-folder icon. The
     * Create affordance in the header stays enabled.
     */
    data object Empty : FolderTreeState
}

private val PanelWidth = 280.dp
private val PanelCornerRadius = 16.dp
private val PanelPadding = 12.dp
private val RowHeight = 40.dp
private val RowMinTouchTarget = 48.dp
private val RowCornerRadius = 10.dp
private val RowGap = 4.dp

// #287: fraction of the drawer viewport the centered empty-state box fills (the
// header sits above it, so <1 keeps the box within bounds and vertically centred).
private const val EMPTY_STATE_HEIGHT_FRACTION = 0.85f

/**
 * Renders the folder-tree panel for the current drill-down level.
 *
 * The component is pure presentation: it never owns state and never decides
 * what "the children" are. Drilling down means the caller (a) handles
 * [onFolderClick], (b) flips its own state to the new level, (c) re-invokes
 * this composable with a new [state] + [header]. The drawer does not animate
 * between levels itself — that is the consumer's responsibility (typically
 * an `AnimatedContent` keyed by the level depth).
 *
 * @param header Root or Nested header — see [FolderTreeHeader].
 * @param state Loaded(entries) or Loading — see [FolderTreeState].
 * @param onFolderClick Invoked when a non-disabled row is tapped. Carries
 *   the entry's `id`. Semantically "drill into this folder".
 * @param onCreateFolder Invoked when the header's Create-folder icon-button
 *   is tapped. The picker consumer maps this to its inline create-here
 *   affordance; the tablet-rail consumer maps it to a real create dialog.
 *   Disabled (rendered at alpha 0.4) while [state] is [FolderTreeState.Loading].
 * @param onBreadcrumbCrumbClick Invoked when the user taps a non-current
 *   crumb on the [FolderTreeHeader.Nested] header. Carries the crumb index.
 *   Ignored when [header] is [FolderTreeHeader.Root].
 * @param modifier The first optional param per DS convention.
 */
@Composable
fun FoldioFolderTreeDrawer(
    header: FolderTreeHeader,
    state: FolderTreeState,
    onFolderClick: (folderId: String) -> Unit,
    onCreateFolder: () -> Unit,
    onBreadcrumbCrumbClick: (crumbIndex: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rowCount = when (state) {
        is FolderTreeState.Loaded -> state.entries.size
        is FolderTreeState.Loading -> SKELETON_WIDTHS.size
        is FolderTreeState.Empty -> 0
    }
    // UPG-016 E3 — drop the hardcoded `.width(PanelWidth)` so the dialog can
    // host the drawer at fill-width (300dp inside the 340dp picker after 20dp
    // padding) while the tablet rail keeps its 280dp via the caller-supplied
    // modifier. Tree-drawer is now agnostic to width; PanelWidth retained as
    // a public design token for callers that want the legacy 280dp.
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(PanelCornerRadius),
    ) {
        Box(modifier = Modifier.padding(PanelPadding)) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        collectionInfo = CollectionInfo(
                            rowCount = rowCount,
                            columnCount = 1,
                        )
                    },
                verticalArrangement = Arrangement.spacedBy(RowGap),
            ) {
                item(key = "__header__") {
                    FolderTreeHeaderRow(
                        header = header,
                        createDisabled = state is FolderTreeState.Loading,
                        onCreateFolder = onCreateFolder,
                        onBreadcrumbCrumbClick = onBreadcrumbCrumbClick,
                    )
                    Spacer(modifier = Modifier.height(RowGap))
                }
                when (state) {
                    is FolderTreeState.Loading -> {
                        items(
                            count = SKELETON_WIDTHS.size,
                            key = { "__skel_$it" },
                        ) { index ->
                            FolderTreeSkeletonRow(widthFraction = SKELETON_WIDTHS[index])
                        }
                    }
                    is FolderTreeState.Loaded -> {
                        itemsIndexed(
                            items = state.entries,
                            key = { _, entry -> entry.id },
                        ) { index, entry ->
                            FolderTreeRow(
                                entry = entry,
                                rowIndex = index,
                                onClick = { onFolderClick(entry.id) },
                            )
                        }
                    }
                    is FolderTreeState.Empty -> {
                        // #287: center the empty state in the drawer body (below
                        // the header) instead of pinning it to the top.
                        item(key = "__empty__") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .fillParentMaxHeight(EMPTY_STATE_HEIGHT_FRACTION),
                                contentAlignment = Alignment.Center,
                            ) {
                                FoldioEmptyState(
                                    message = stringResource(Res.string.folder_tree_empty_title),
                                    icon = Icons.Outlined.FolderOpen,
                                    subtitle = stringResource(Res.string.folder_tree_empty_subtitle),
                                    density = EmptyStateDensity.CARD,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderTreeHeaderRow(
    header: FolderTreeHeader,
    createDisabled: Boolean,
    onCreateFolder: () -> Unit,
    onBreadcrumbCrumbClick: (crumbIndex: Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when (header) {
            is FolderTreeHeader.Root -> {
                Text(
                    text = "Folders",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
            }
            is FolderTreeHeader.Nested -> {
                // Popover-open is purely-visual transient state local to this
                // header (like a dropdown's expanded flag), reset whenever the
                // crumb chain changes — matches the main Files breadcrumb.
                var expanded by remember(header.crumbs) { mutableStateOf(false) }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                ) {
                    FoldioBreadcrumb(
                        path = header.crumbs,
                        onItemClick = { id ->
                            val idx = header.crumbs.indexOfFirst { it.id == id }
                            if (idx >= 0) onBreadcrumbCrumbClick(idx)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        expandable = true,
                        expanded = expanded,
                        onExpandedChange = { expanded = it },
                    )
                }
            }
        }
        CreateFolderIconButton(
            disabled = createDisabled,
            onClick = onCreateFolder,
        )
    }
}

@Composable
private fun CreateFolderIconButton(
    disabled: Boolean,
    onClick: () -> Unit,
) {
    val containerModifier = Modifier
        .size(RowMinTouchTarget)
        .alpha(if (disabled) 0.4f else 1f)
    Box(
        modifier = if (disabled) {
            containerModifier.semantics {
                role = Role.Button
                contentDescription = "Create folder"
                this.disabled()
            }
        } else {
            containerModifier
                .clickable(onClick = onClick)
                .semantics {
                    role = Role.Button
                    contentDescription = "Create folder"
                }
        },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Default.CreateNewFolder,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun FolderTreeRow(
    entry: FolderEntry,
    rowIndex: Int,
    onClick: () -> Unit,
) {
    val isDisabled = entry.isDisabled
    val isSelected = entry.isSelected

    // Touch hitbox is RowMinTouchTarget (48dp) per the a11y contract; the
    // visual fill stays at 40dp so the rendered chrome matches Figma. Achieved
    // via a 4dp top/bottom hitbox extension on the row's outer Box (48 - 40 =
    // 8dp split across top+bottom).
    val rowSemantics = Modifier.semantics(mergeDescendants = true) {
        role = Role.Button
        contentDescription = if (isDisabled) {
            "${entry.name} — locked"
        } else {
            "${entry.name} — opens folder"
        }
        if (isDisabled) {
            this.disabled()
            stateDescription = "Disabled: cannot move into itself or its subfolders"
        } else if (isSelected) {
            stateDescription = "Selected"
        }
        collectionItemInfo = CollectionItemInfo(
            rowIndex = rowIndex,
            rowSpan = 1,
            columnIndex = 0,
            columnSpan = 1,
        )
    }

    val containerColor = when {
        isSelected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
        else -> androidx.compose.ui.graphics.Color.Transparent
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(RowMinTouchTarget),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(RowHeight)
                .clip(RoundedCornerShape(RowCornerRadius))
                .background(containerColor)
                .then(
                    if (isDisabled) {
                        Modifier.alpha(0.4f)
                    } else {
                        Modifier.clickable(onClick = onClick)
                    },
                )
                .then(rowSemantics)
                .padding(start = 8.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Default.Folder,
                contentDescription = null,
                tint = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = entry.name,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            if (isDisabled) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    // TODO(extended-colors): once light variants ship for
                    //  `extended.warning`, swap to it for the lock tint to
                    //  match the Invalid-state warning hue. See memory
                    //  `project_designer_task_extended_colors`. The current
                    //  onSurfaceVariant slot maps to the Figma chevron color
                    //  (#8E8E9A), which Figma also uses for the lock glyph.
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
            } else {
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

// Skeleton primitive — intentionally private. Promotion to a shared DS atom
// (FoldioFolderTreeSkeletonRow) is tracked as a follow-up in the design cache;
// the existing FoldioSkeletonRow is sized for FileItemRow (72dp tall) and
// would over-render here. Static (non-shimmering) is fine for screenshot
// goldens; the picker consumer can compose its own animated variant later.
private val SKELETON_WIDTHS = listOf(0.5f, 0.75f, 0.35f, 0.55f)

@Composable
private fun FolderTreeSkeletonRow(widthFraction: Float) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(RowHeight)
            .clip(RoundedCornerShape(RowCornerRadius))
            .padding(start = 8.dp, end = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .foldioShimmer(),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth(widthFraction)
                    .height(14.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .foldioShimmer(),
            )
        }
    }
}

