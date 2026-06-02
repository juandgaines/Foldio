package com.plcoding.foldio.screenshots

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import com.plcoding.foldio.core.designsystem.components.BottomSheetAction
import com.plcoding.foldio.core.designsystem.components.BreadcrumbItem
import com.plcoding.foldio.core.designsystem.components.BrowseTopBarVariant
import com.plcoding.foldio.core.designsystem.components.ConnectionPinState
import com.plcoding.foldio.core.designsystem.components.EncryptionStatusState
import com.plcoding.foldio.core.designsystem.components.FabAction
import com.plcoding.foldio.core.designsystem.components.FileItemRow
import com.plcoding.foldio.core.designsystem.components.FileTypeIcon
import com.plcoding.foldio.core.designsystem.components.FoldioBrandTopBar
import com.plcoding.foldio.core.designsystem.components.FoldioBreadcrumb
import com.plcoding.foldio.core.designsystem.components.FoldioBrowseTopBar
import com.plcoding.foldio.core.designsystem.components.FoldioCheckboxRow
import com.plcoding.foldio.core.designsystem.components.FoldioConnectionPin
import com.plcoding.foldio.core.designsystem.components.FoldioDestructiveButton
import com.plcoding.foldio.core.designsystem.components.FoldioDialog
import com.plcoding.foldio.core.designsystem.components.FoldioDialogKind
import com.plcoding.foldio.core.designsystem.components.FoldioDialogLayout
import com.plcoding.foldio.core.designsystem.components.FoldioEncryptionStatusCard
import com.plcoding.foldio.core.designsystem.components.FoldioErrorState
import com.plcoding.foldio.core.designsystem.components.FoldioEmptyState
import com.plcoding.foldio.core.designsystem.components.FoldioExpandableFab
import com.plcoding.foldio.core.designsystem.components.FoldioFab
import com.plcoding.foldio.core.designsystem.components.FoldioGhostButton
import com.plcoding.foldio.core.designsystem.components.FoldioGridCard
import com.plcoding.foldio.core.designsystem.components.FoldioInlineCard
import com.plcoding.foldio.core.designsystem.components.FoldioInlineErrorBanner
import com.plcoding.foldio.core.designsystem.components.FoldioListSectionHeader
import com.plcoding.foldio.core.designsystem.components.FoldioLoadingIndicator
import com.plcoding.foldio.core.designsystem.components.FoldioNameCollisionDialog
import com.plcoding.foldio.core.designsystem.components.FoldioOperationsPill
import com.plcoding.foldio.core.designsystem.components.FoldioPaginationFooter
import com.plcoding.foldio.core.designsystem.components.FoldioPrimaryButton
import com.plcoding.foldio.core.designsystem.components.FoldioProgressBar
import com.plcoding.foldio.core.designsystem.components.FoldioRadioRow
import com.plcoding.foldio.core.designsystem.components.FoldioRecentSearchesList
import com.plcoding.foldio.core.designsystem.components.FoldioRenameDialog
import com.plcoding.foldio.core.designsystem.components.FoldioScopeChips
import com.plcoding.foldio.core.designsystem.components.FoldioSearchListItem
import com.plcoding.foldio.core.designsystem.components.FoldioSecondaryButton
import com.plcoding.foldio.core.designsystem.components.FoldioSegmentedToggle
import com.plcoding.foldio.core.designsystem.components.FoldioSkeletonRowStatic
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbar
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarKind
import com.plcoding.foldio.core.designsystem.components.FoldioSortChipsRow
import com.plcoding.foldio.core.designsystem.components.FoldioSortDirectionToggle
import com.plcoding.foldio.core.designsystem.components.FoldioSortFilterSummary
import com.plcoding.foldio.core.designsystem.components.FoldioFileKind
import com.plcoding.foldio.core.designsystem.components.FoldioStorageBreakdownCard
import com.plcoding.foldio.core.designsystem.components.FoldioStorageBreakdownItem
import com.plcoding.foldio.core.designsystem.components.FoldioStorageCard
import com.plcoding.foldio.core.designsystem.components.StorageBreakdownLayout
import com.plcoding.foldio.core.designsystem.components.StorageSegment
import com.plcoding.foldio.core.designsystem.components.FoldioSwitch
import com.plcoding.foldio.core.designsystem.components.FoldioSyncErrorBanner
import com.plcoding.foldio.core.designsystem.components.FoldioSyncStatusPill
import com.plcoding.foldio.core.designsystem.components.FoldioVersionCell
import com.plcoding.foldio.core.designsystem.components.FoldioVersionRow
import com.plcoding.foldio.core.designsystem.components.FoldioVersionState
import com.plcoding.foldio.core.designsystem.components.InlineCardKind
import com.plcoding.foldio.core.designsystem.components.ItemSyncStatus
import com.plcoding.foldio.core.designsystem.components.OperationsPillState
import com.plcoding.foldio.core.designsystem.components.PaginationFooterState
import com.plcoding.foldio.core.designsystem.components.ProgressBarKind
import com.plcoding.foldio.core.designsystem.components.SearchScope
import com.plcoding.foldio.core.designsystem.components.SnackbarAction
import com.plcoding.foldio.core.designsystem.components.SortDirection
import com.plcoding.foldio.core.designsystem.components.StorageCardLayout
import com.plcoding.foldio.core.designsystem.components.StorageIndicator
import com.plcoding.foldio.core.designsystem.components.StorageIndicatorSize
import com.plcoding.foldio.core.designsystem.components.StorageState
import com.plcoding.foldio.core.designsystem.components.SyncCardState
import com.plcoding.foldio.core.designsystem.components.SyncStatusIndicator
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.sync.domain.SyncStatus

// ---------------------------------------------------------------------------
// DS preview goldens — dark theme only.
//
// Every public DS component on `dsm-003-6-component-previews-audit` should
// have at least one @PreviewTest in this file. Goal: catch regressions by
// pixel-diffing the rendered output against the captured golden.
//
// Constraints (ADR + screenshotTest classpath):
//   - No `material-icons-extended` — only `material-icons-core`. Use the
//     shipped Filled set (Search, Folder, Settings, Add, Refresh, ...). If a
//     component requires an extended icon and can't be parameterised to skip
//     it, omit the icon and add a one-line code comment.
//   - No real ViewModels, no DI, no Coroutines flowing through state. State
//     is constructed inline; callbacks are `{}`. Skeletons use the *static*
//     variant so shimmer never bleeds into a golden.
//   - All previews wrap content in `FoldioTheme(darkTheme = true)` and an
//     opaque `DarkSurface` background — `showBackground = true` paints the
//     renderer surface white, which clashes with our dark colorScheme.
// ---------------------------------------------------------------------------

private const val PREVIEW_WIDTH_PHONE = 411

/**
 * Wraps preview content with an opaque `colorScheme.background` Surface so
 * the white renderer background that `showBackground = true` would otherwise
 * paint never leaks into dark goldens.
 */
@Composable
private fun DarkSurface(content: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Box(modifier = Modifier.padding(16.dp)) {
            content()
        }
    }
}

/**
 * Filled-square placeholder vector. `material-icons-core` is not on the
 * screenshotTest classpath, so anywhere a `BottomSheetAction` / `FabAction`
 * needs an `ImageVector` we substitute this 24x24 square. The visual
 * regression coverage is on layout, spacing, and color — not on the icon
 * glyph itself.
 */
private val PlaceholderIcon: ImageVector = ImageVector.Builder(
    name = "Placeholder",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
).apply {
    path(
        fill = SolidColor(androidx.compose.ui.graphics.Color.White),
        pathFillType = PathFillType.NonZero,
    ) {
        moveTo(4f, 4f)
        lineTo(20f, 4f)
        lineTo(20f, 20f)
        lineTo(4f, 20f)
        close()
    }
}.build()

/**
 * Stand-in trailing affordance for top-bar / list-row previews. Renders a
 * 24dp PlaceholderIcon inside a 48dp tap target — same footprint as a real
 * IconButton wrapping a Material icon. Used to verify trailing-action layout
 * structure (count, spacing, alignment) without needing extended icons on
 * the screenshotTest classpath.
 */
@Composable
private fun BrowseActionIcon(destructive: Boolean = false) {
    Box(
        modifier = Modifier.size(48.dp),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        androidx.compose.material3.Icon(
            imageVector = PlaceholderIcon,
            contentDescription = null,
            tint = if (destructive) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            modifier = Modifier.size(24.dp),
        )
    }
}

// ---------------------------------------------------------------------------
// Buttons (FoldioButtons.kt)
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "Button - Primary",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun FoldioPrimaryButtonPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FoldioPrimaryButton(text = "Continue", onClick = {})
                FoldioPrimaryButton(text = "Disabled", onClick = {}, enabled = false)
                FoldioPrimaryButton(text = "Loading", onClick = {}, isLoading = true)
            }
        }
    }
}

@PreviewTest
@Preview(
    name = "Button - Secondary",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun FoldioSecondaryButtonPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FoldioSecondaryButton(text = "Cancel", onClick = {})
                FoldioSecondaryButton(text = "Disabled", onClick = {}, enabled = false)
                FoldioSecondaryButton(text = "Loading", onClick = {}, isLoading = true)
            }
        }
    }
}

@PreviewTest
@Preview(
    name = "Button - Destructive",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun FoldioDestructiveButtonPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FoldioDestructiveButton(text = "Delete", onClick = {})
                FoldioDestructiveButton(text = "Disabled", onClick = {}, enabled = false)
                FoldioDestructiveButton(text = "Loading", onClick = {}, isLoading = true)
            }
        }
    }
}

@PreviewTest
@Preview(
    name = "Button - Ghost",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun FoldioGhostButtonPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FoldioGhostButton(text = "Reset", onClick = {})
                FoldioGhostButton(text = "Disabled", onClick = {}, enabled = false)
                FoldioGhostButton(text = "Loading", onClick = {}, isLoading = true)
            }
        }
    }
}

@PreviewTest
@Preview(
    name = "Button - XS sizes",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun FoldioButtonXsPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FoldioPrimaryButton(
                    text = "Save",
                    onClick = {},
                    size = com.plcoding.foldio.core.designsystem.components.FoldioButtonSize.XS,
                )
                FoldioPrimaryButton(
                    text = "Saving",
                    onClick = {},
                    isLoading = true,
                    size = com.plcoding.foldio.core.designsystem.components.FoldioButtonSize.XS,
                )
                FoldioPrimaryButton(
                    text = "Off",
                    onClick = {},
                    enabled = false,
                    size = com.plcoding.foldio.core.designsystem.components.FoldioButtonSize.XS,
                )
            }
        }
    }
}

// XS coverage for the other three button kinds — Figma `button.png` XS row
// shows all four. Goldens for these were missing in the prior dispatch.
@PreviewTest
@Preview(
    name = "Button - Secondary XS",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun FoldioSecondaryButtonXsPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FoldioSecondaryButton(
                    text = "Cancel",
                    onClick = {},
                    size = com.plcoding.foldio.core.designsystem.components.FoldioButtonSize.XS,
                )
                FoldioSecondaryButton(
                    text = "Disabled",
                    onClick = {},
                    enabled = false,
                    size = com.plcoding.foldio.core.designsystem.components.FoldioButtonSize.XS,
                )
                FoldioSecondaryButton(
                    text = "Loading",
                    onClick = {},
                    isLoading = true,
                    size = com.plcoding.foldio.core.designsystem.components.FoldioButtonSize.XS,
                )
            }
        }
    }
}

@PreviewTest
@Preview(
    name = "Button - Ghost XS",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun FoldioGhostButtonXsPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FoldioGhostButton(
                    text = "Action",
                    onClick = {},
                    size = com.plcoding.foldio.core.designsystem.components.FoldioButtonSize.XS,
                )
                FoldioGhostButton(
                    text = "Disabled",
                    onClick = {},
                    enabled = false,
                    size = com.plcoding.foldio.core.designsystem.components.FoldioButtonSize.XS,
                )
                FoldioGhostButton(
                    text = "Loading",
                    onClick = {},
                    isLoading = true,
                    size = com.plcoding.foldio.core.designsystem.components.FoldioButtonSize.XS,
                )
            }
        }
    }
}

@PreviewTest
@Preview(
    name = "Button - Destructive XS",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun FoldioDestructiveButtonXsPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FoldioDestructiveButton(
                    text = "Delete",
                    onClick = {},
                    size = com.plcoding.foldio.core.designsystem.components.FoldioButtonSize.XS,
                )
                FoldioDestructiveButton(
                    text = "Disabled",
                    onClick = {},
                    enabled = false,
                    size = com.plcoding.foldio.core.designsystem.components.FoldioButtonSize.XS,
                )
                FoldioDestructiveButton(
                    text = "Loading",
                    onClick = {},
                    isLoading = true,
                    size = com.plcoding.foldio.core.designsystem.components.FoldioButtonSize.XS,
                )
            }
        }
    }
}

// DES-001 — FoldioButtonSize.S coverage. Used by ConflictResolutionDialog
// (D1 three-CTA row at 340dp dialog width) and any other tight CTA row that
// cannot fit the Default 15sp label without wrapping. Drops the label to
// labelMedium (12sp Medium) + 36dp min-height; min-width stays 64dp.
@PreviewTest
@Preview(
    name = "Button - S sizes",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun FoldioButtonSPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FoldioPrimaryButton(
                    text = "Use Server",
                    onClick = {},
                    size = com.plcoding.foldio.core.designsystem.components.FoldioButtonSize.S,
                )
                FoldioSecondaryButton(
                    text = "Keep Mine",
                    onClick = {},
                    size = com.plcoding.foldio.core.designsystem.components.FoldioButtonSize.S,
                )
                FoldioSecondaryButton(
                    text = "Keep Both",
                    onClick = {},
                    size = com.plcoding.foldio.core.designsystem.components.FoldioButtonSize.S,
                )
                FoldioGhostButton(
                    text = "Action",
                    onClick = {},
                    size = com.plcoding.foldio.core.designsystem.components.FoldioButtonSize.S,
                )
                FoldioDestructiveButton(
                    text = "Discard",
                    onClick = {},
                    size = com.plcoding.foldio.core.designsystem.components.FoldioButtonSize.S,
                )
                FoldioPrimaryButton(
                    text = "Loading",
                    onClick = {},
                    isLoading = true,
                    size = com.plcoding.foldio.core.designsystem.components.FoldioButtonSize.S,
                )
                FoldioPrimaryButton(
                    text = "Off",
                    onClick = {},
                    enabled = false,
                    size = com.plcoding.foldio.core.designsystem.components.FoldioButtonSize.S,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Switch / Selection rows / Segmented toggle (FoldioSwitch, FoldioSelectionRows,
// FoldioSegmentedToggle)
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "Switch",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun FoldioSwitchPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FoldioSwitch(checked = true, onCheckedChange = {})
                FoldioSwitch(checked = false, onCheckedChange = {})
                FoldioSwitch(checked = true, onCheckedChange = {}, enabled = false)
                FoldioSwitch(checked = false, onCheckedChange = {}, enabled = false)
            }
        }
    }
}

@PreviewTest
@Preview(
    name = "Selection rows - Checkbox and Radio",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun FoldioSelectionRowsPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FoldioCheckboxRow(checked = true, onCheckedChange = {}, label = "Folders only")
                FoldioCheckboxRow(checked = false, onCheckedChange = {}, label = "Files only")
                FoldioCheckboxRow(
                    checked = false,
                    onCheckedChange = {},
                    label = "Disabled",
                    enabled = false,
                )
                FoldioRadioRow(selected = true, onSelect = {}, label = "Newest first")
                FoldioRadioRow(selected = false, onSelect = {}, label = "Oldest first")
                FoldioRadioRow(
                    selected = false,
                    onSelect = {},
                    label = "Disabled",
                    enabled = false,
                )
            }
        }
    }
}

@PreviewTest
@Preview(
    name = "Segmented toggle",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun FoldioSegmentedTogglePreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            FoldioSegmentedToggle(
                options = listOf("List", "Grid"),
                selectedIndex = 0,
                onSelect = {},
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Sort / Filter / Scope chips (FoldioFilterChips, FoldioScopeChips,
// FoldioSortDirectionToggle, FoldioSortFilterSummary)
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "Sort chips row",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun FoldioSortChipsRowPreview() {
    // Figma `sort-chips` (825:251) and FILTER BY TYPE row in
    // `sort-filter-sheet` (1157:2867) both render canonical labels —
    // "Name / Date modified / Size / Type" per Phase D F1 content-match.
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            FoldioSortChipsRow(
                options = listOf("Name", "Date modified", "Size", "Type"),
                selected = "Name",
                onSelect = {},
                label = { it },
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "Scope chips",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun FoldioScopeChipsPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FoldioScopeChips(scope = SearchScope.CURRENT, onScopeChange = {})
                FoldioScopeChips(scope = SearchScope.EVERYWHERE, onScopeChange = {})
            }
        }
    }
}

@PreviewTest
@Preview(
    name = "Sort direction toggle - asc",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun FoldioSortDirectionToggleAscPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            FoldioSortDirectionToggle(direction = SortDirection.ASC, onDirectionChange = {})
        }
    }
}

@PreviewTest
@Preview(
    name = "Sort direction toggle - desc",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun FoldioSortDirectionToggleDescPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            FoldioSortDirectionToggle(direction = SortDirection.DESC, onDirectionChange = {})
        }
    }
}

@PreviewTest
@Preview(
    name = "Sort filter summary - default",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun FoldioSortFilterSummaryDefaultPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            FoldioSortFilterSummary(
                sortLabel = "Name ↑",
                kindLabel = "All types",
                onSortClick = {},
                onFilterClick = {},
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "Sort filter summary - active",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun FoldioSortFilterSummaryActivePreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            FoldioSortFilterSummary(
                sortLabel = "Date ↓",
                kindLabel = "Images",
                onSortClick = {},
                onFilterClick = {},
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Sort/filter sheet content — render the inner Column directly. The actual
// `FoldioSortFilterSheet` always wraps in `ModalBottomSheet`, which can't be
// captured by Compose Preview (no Activity). This preview reproduces the
// content layout so visual regressions in spacing/typography still surface.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "Sort filter sheet content",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE,
)
@Composable
fun FoldioSortFilterSheetContentPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Sheet title
                androidx.compose.material3.Text(
                    text = "Sort & filter",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                // SORT BY — radio list per Figma `sort-filter-sheet`
                // (1152:2587). Replaces the prior chip-row that auditor flagged
                // as drift.
                androidx.compose.material3.Text(
                    text = "SORT BY",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FoldioRadioRow(selected = false, onSelect = {}, label = "Name")
                FoldioRadioRow(selected = true, onSelect = {}, label = "Date modified")
                FoldioRadioRow(selected = false, onSelect = {}, label = "Size")
                FoldioRadioRow(selected = false, onSelect = {}, label = "Type")

                // ORDER — Asc/Desc chip pair.
                androidx.compose.material3.Text(
                    text = "ORDER",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FoldioSortDirectionToggle(direction = SortDirection.DESC, onDirectionChange = {})

                // FILTER BY TYPE — chip row per Figma. Uses FoldioSortChipsRow
                // since both are single-select chip groups visually.
                androidx.compose.material3.Text(
                    text = "FILTER BY TYPE",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // FILTER BY TYPE chips per Figma state 15 (1157:2867) —
                // verbatim content per Phase D F1: 4 chips only (no Videos,
                // no PDFs), All selected by default.
                FoldioSortChipsRow(
                    options = listOf("All", "Folders", "Images", "Docs"),
                    selected = "All",
                    onSelect = {},
                    label = { it },
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    FoldioGhostButton(text = "Reset", onClick = {})
                    FoldioPrimaryButton(text = "Apply", onClick = {})
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Top bars (FoldioBrandTopBar, FoldioBrowseTopBar)
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "Brand top bar",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE,
)
@Composable
fun FoldioBrandTopBarPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            FoldioBrandTopBar()
        }
    }
}

@PreviewTest
@Preview(
    name = "Browse top bar - List",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE,
)
@Composable
fun FoldioBrowseTopBarListPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            FoldioBrowseTopBar(
                title = "Documents",
                variant = BrowseTopBarVariant.DEFAULT_LIST,
                onNavBack = {},
                actions = {
                    // Trailing affordances per Figma `app-bar / browse` Default
                    // List: search icon + view-mode pill + overflow. Glyphs use
                    // PlaceholderIcon (test-rig limit — extended icons not on
                    // screenshotTest classpath); structure / spacing still
                    // verifiable.
                    BrowseActionIcon()
                    BrowseActionIcon()
                    BrowseActionIcon()
                },
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "Browse top bar - Grid",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE,
)
@Composable
fun FoldioBrowseTopBarGridPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            FoldioBrowseTopBar(
                title = "Documents",
                variant = BrowseTopBarVariant.DEFAULT_GRID,
                onNavBack = {},
                actions = {
                    BrowseActionIcon()
                    BrowseActionIcon()
                    BrowseActionIcon()
                },
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "Browse top bar - Selection",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE,
)
@Composable
fun FoldioBrowseTopBarSelectionPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            FoldioBrowseTopBar(
                title = "3 selected",
                variant = BrowseTopBarVariant.SELECTION,
                onNavBack = {},
                actions = {
                    // Selection variant Figma: folder/download/share/trash. The
                    // last icon is destructive-tinted (red) — preview uses
                    // BrowseActionIcon(destructive = true) for that one.
                    BrowseActionIcon()
                    BrowseActionIcon()
                    BrowseActionIcon()
                    BrowseActionIcon(destructive = true)
                },
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "Browse top bar - Search",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE,
)
@Composable
fun FoldioBrowseTopBarSearchPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            FoldioBrowseTopBar(
                title = "documents",
                variant = BrowseTopBarVariant.SEARCH,
                onNavBack = {},
                actions = {
                    // Search variant trailing X (clear-input affordance).
                    BrowseActionIcon()
                },
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Breadcrumb (FoldioBreadcrumb)
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "Breadcrumb - inline",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE,
)
@Composable
fun FoldioBreadcrumbInlinePreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            // UPG-016 F1 — use a 4-crumb path so the golden exercises the
            // overflow collapse rule (path.size > MAX_INLINE_CRUMBS). Expected
            // render: `… > Projects > Assets` matching Figma `1110:1606`
            // Default crop.
            FoldioBreadcrumb(
                path = listOf(
                    BreadcrumbItem(id = null, name = "Root"),
                    BreadcrumbItem(id = "1", name = "Work"),
                    BreadcrumbItem(id = "2", name = "Projects"),
                    BreadcrumbItem(id = "3", name = "Assets"),
                ),
                onItemClick = {},
            )
        }
    }
}

// UPG-016 — `Expanded` variant per Figma frame `1110:1579`.
//
// The full FoldioBreadcrumb(expandable=true, expanded=true) renders its
// popover via Compose `Popup`, which is invisible to layoutlib previews (same
// limitation as `Dialog` / `ModalBottomSheet` — only paints to real windows
// and ALSO inserts an opaque-white render artifact in alpha14).
//
// The chevron-down hint inside FoldioBreadcrumb is gated on `expanded == true`
// (UPG-016 F2 fix), but we cannot set `expanded = true` here without the
// Popup artifact wrecking the golden. The preview therefore renders the pill
// in its Default-shape (no chevron), composes the chevron-down icon manually
// to match what production paints between the pill and the popover, and then
// renders the popover panel directly via `BreadcrumbExpandedPanel`. Production
// callers always use the wrapped FoldioBreadcrumb; this preview pins the
// visual contract for the Expanded variant.
@PreviewTest
@Preview(
    name = "Breadcrumb - expanded",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE,
    heightDp = 380,
)
@Composable
fun FoldioBreadcrumbExpandedPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            androidx.compose.foundation.layout.Column(
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp),
            ) {
                val path = listOf(
                    BreadcrumbItem(id = null, name = "Root"),
                    BreadcrumbItem(id = "1", name = "Work"),
                    BreadcrumbItem(id = "2", name = "Projects"),
                    BreadcrumbItem(id = "3", name = "Assets"),
                )
                // Pill (Default shape — no chevron renders here because we
                // pass `expanded = false` to keep layoutlib from spawning
                // the Popup artifact).
                FoldioBreadcrumb(
                    path = path,
                    onItemClick = {},
                    expandable = true,
                    expanded = false,
                    onExpandedChange = {},
                )
                // Chevron-down hint, manually composed to mirror the
                // production-shape gating on `expanded == true`. Matches
                // FoldioBreadcrumb's own chevron render: 14dp icon, tint
                // `onSurfaceVariant`, centered beneath the pill.
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = androidx.compose.ui.Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                }
                // Popover panel content rendered inline because `Popup`
                // doesn't paint in layoutlib. See KDoc on
                // `BreadcrumbExpandedPanel`.
                com.plcoding.foldio.core.designsystem.components.BreadcrumbExpandedPanel(
                    path = path,
                    onPick = {},
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// FAB / Expandable FAB (FoldioFab, FoldioExpandableFab)
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "FAB",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun FoldioFabPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            FoldioFab(onClick = {})
        }
    }
}

@PreviewTest
@Preview(
    name = "Expandable FAB - collapsed",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun FoldioExpandableFabCollapsedPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            FoldioExpandableFab(
                actions = listOf(
                    FabAction(icon = PlaceholderIcon, label = "Upload", onClick = {}),
                    FabAction(icon = PlaceholderIcon, label = "New folder", onClick = {}),
                ),
                expanded = false,
                onExpandedChange = {},
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "Expandable FAB - expanded",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun FoldioExpandableFabExpandedPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            FoldioExpandableFab(
                actions = listOf(
                    FabAction(icon = PlaceholderIcon, label = "Upload", onClick = {}),
                    FabAction(icon = PlaceholderIcon, label = "New folder", onClick = {}),
                ),
                expanded = true,
                onExpandedChange = {},
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Indicators / pills / cards (FoldioConnectionPin, FoldioOperationsPill,
// FoldioEncryptionStatusCard, FoldioInlineCard, FoldioInlineErrorBanner,
// FoldioSyncStatusPill, FoldioSyncErrorBanner, FoldioProgressBar,
// FoldioStorageCard, StorageIndicator)
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "Connection pin",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun FoldioConnectionPinPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FoldioConnectionPin(state = ConnectionPinState.RECONNECTING)
                FoldioConnectionPin(state = ConnectionPinState.OFFLINE)
            }
        }
    }
}

@PreviewTest
@Preview(
    name = "Operations pill",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE,
)
@Composable
fun FoldioOperationsPillPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                FoldioOperationsPill(
                    state = OperationsPillState.ACTIVE,
                    activeCount = 12,
                    onClick = {},
                    modifier = Modifier.fillMaxWidth(),
                )
                FoldioOperationsPill(
                    state = OperationsPillState.HAS_FAILURES,
                    activeCount = 0,
                    failedCount = 2,
                    onClick = {},
                    modifier = Modifier.fillMaxWidth(),
                )
                FoldioOperationsPill(
                    state = OperationsPillState.PARTIAL_FAILURE,
                    activeCount = 0,
                    doneCount = 3,
                    totalCount = 5,
                    failedCount = 2,
                    onClick = {},
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@PreviewTest
@Preview(
    name = "Encryption status card - OK",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE,
)
@Composable
fun FoldioEncryptionStatusCardOkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            FoldioEncryptionStatusCard(
                state = EncryptionStatusState.OK,
                onAction = {},
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "Encryption status card - Needs re-encryption",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE,
)
@Composable
fun FoldioEncryptionStatusCardNeedsPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            FoldioEncryptionStatusCard(
                state = EncryptionStatusState.NEEDS_REENCRYPTION,
                onAction = {},
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "Encryption status card - Reencrypting",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE,
)
@Composable
fun FoldioEncryptionStatusCardReencryptingPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            FoldioEncryptionStatusCard(
                state = EncryptionStatusState.REENCRYPTING,
                onAction = {},
                progress = 0.42f,
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "Inline card - WARNING INFO ERROR SUCCESS",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE,
)
@Composable
fun FoldioInlineCardPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FoldioInlineCard(text = "Some uploads queued", kind = InlineCardKind.WARNING)
                FoldioInlineCard(text = "New version available", kind = InlineCardKind.INFO)
                FoldioInlineCard(text = "Failed to load folder", kind = InlineCardKind.ERROR)
                // FIX-LOOP-2 #2: SUCCESS variant used by Verify Email — Resent (458:14).
                FoldioInlineCard(text = "Verification email sent.", kind = InlineCardKind.SUCCESS)
            }
        }
    }
}

@PreviewTest
@Preview(
    name = "Inline error banner (alias)",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE,
)
@Composable
fun FoldioInlineErrorBannerPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            FoldioInlineErrorBanner(
                text = "Couldn't refresh — tap to retry",
                onDismiss = {},
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "Sync status pill - states",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun FoldioSyncStatusPillPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FoldioSyncStatusPill(status = SyncStatus.CONNECTING)
                FoldioSyncStatusPill(status = SyncStatus.SYNCED)
                FoldioSyncStatusPill(status = SyncStatus.PAUSED)
                FoldioSyncStatusPill(status = SyncStatus.ERROR)
                FoldioSyncStatusPill(status = SyncStatus.OFFLINE)
                FoldioSyncStatusPill(status = SyncStatus.PAUSED, wifiOnly = true)
            }
        }
    }
}

@PreviewTest
@Preview(
    name = "Sync error banner",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE,
)
@Composable
fun FoldioSyncErrorBannerPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            FoldioSyncErrorBanner(onRetry = {})
        }
    }
}

@PreviewTest
@Preview(
    name = "Progress bar - determinate",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE,
)
@Composable
fun FoldioProgressBarDeterminatePreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FoldioProgressBar(progress = 0.0f)
                FoldioProgressBar(progress = 0.35f)
                FoldioProgressBar(progress = 0.75f)
                FoldioProgressBar(progress = 1.0f)
                FoldioProgressBar(progress = 0.95f, kind = ProgressBarKind.CRITICAL)
            }
        }
    }
}

// Indeterminate variant — Compose's `LinearProgressIndicator` ships
// indeterminate animation; freeze with a single deterministic value (0.4f) so
// the golden remains stable. We do not ship a true indeterminate snapshot.
@PreviewTest
@Preview(
    name = "Progress bar - indeterminate (frozen)",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE,
)
@Composable
fun FoldioProgressBarIndeterminateFrozenPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            FoldioProgressBar(progress = 0.4f)
        }
    }
}

// Sample multi-segment breakdown for Row previews — fractions are intentionally
// staggered so each donut segment is visually distinguishable in the golden.
private val SampleStorageBreakdown = listOf(
    StorageSegment(FoldioFileKind.IMAGES, 0.18f),
    StorageSegment(FoldioFileKind.VIDEOS, 0.14f),
    StorageSegment(FoldioFileKind.DOCUMENTS, 0.06f),
    StorageSegment(FoldioFileKind.AUDIO, 0.04f),
    StorageSegment(FoldioFileKind.ARCHIVES, 0.02f),
    StorageSegment(FoldioFileKind.OTHER, 0.04f),
)

@PreviewTest
@Preview(
    name = "Storage card - row (Synced Syncing Offline)",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE,
)
@Composable
fun FoldioStorageCardRowPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FoldioStorageCard(
                    usedBytes = 12L * 1024 * 1024 * 1024,
                    totalBytes = 50L * 1024 * 1024 * 1024,
                    syncState = SyncCardState.SYNCED,
                    breakdown = SampleStorageBreakdown,
                )
                FoldioStorageCard(
                    usedBytes = 22L * 1024 * 1024 * 1024,
                    totalBytes = 50L * 1024 * 1024 * 1024,
                    syncState = SyncCardState.SYNCING,
                    breakdown = SampleStorageBreakdown,
                )
                FoldioStorageCard(
                    usedBytes = 22L * 1024 * 1024 * 1024,
                    totalBytes = 50L * 1024 * 1024 * 1024,
                    syncState = SyncCardState.OFFLINE,
                    breakdown = SampleStorageBreakdown,
                )
            }
        }
    }
}

@PreviewTest
@Preview(
    name = "Storage card - column (Synced Syncing Offline)",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE,
)
@Composable
fun FoldioStorageCardColumnPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FoldioStorageCard(
                    usedBytes = 12L * 1024 * 1024 * 1024,
                    totalBytes = 50L * 1024 * 1024 * 1024,
                    syncState = SyncCardState.SYNCED,
                    layout = StorageCardLayout.COLUMN,
                )
                FoldioStorageCard(
                    usedBytes = 22L * 1024 * 1024 * 1024,
                    totalBytes = 50L * 1024 * 1024 * 1024,
                    syncState = SyncCardState.SYNCING,
                    layout = StorageCardLayout.COLUMN,
                    syncingItemCount = 3,
                )
                FoldioStorageCard(
                    usedBytes = 22L * 1024 * 1024 * 1024,
                    totalBytes = 50L * 1024 * 1024 * 1024,
                    syncState = SyncCardState.OFFLINE,
                    layout = StorageCardLayout.COLUMN,
                )
            }
        }
    }
}

// Sample legend data for the breakdown card previews. Realistic byte sizes per
// kind so each row's right-aligned bytes text is distinct in the goldens. Last
// entry is `isEmpty = true` so the Empty LegendRow variant gets coverage.
private val SampleBreakdown = listOf(
    FoldioStorageBreakdownItem(FoldioFileKind.IMAGES, bytes = 2_576_980_377L), // 2.4 GB
    FoldioStorageBreakdownItem(FoldioFileKind.VIDEOS, bytes = 1_932_735_283L), // 1.8 GB
    FoldioStorageBreakdownItem(FoldioFileKind.DOCUMENTS, bytes = 1_027_604_480L), // 980 MB
    FoldioStorageBreakdownItem(FoldioFileKind.AUDIO, bytes = 440_401_920L), // 420 MB
    FoldioStorageBreakdownItem(FoldioFileKind.ARCHIVES, bytes = 188_743_680L), // 180 MB
    FoldioStorageBreakdownItem(FoldioFileKind.OTHER, bytes = 0L, isEmpty = true),
)

private val SampleVersionHistory = FoldioStorageBreakdownItem(
    kind = FoldioFileKind.VERSION_HISTORY,
    bytes = 1_073_741_824L, // 1.0 GB
)

private const val PREVIEW_WIDTH_TABLET = 600
private const val PREVIEW_WIDTH_PHONE_LANDSCAPE = 300

@PreviewTest
@Preview(
    name = "Storage breakdown card - Phone (with VH footer)",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE,
)
@Composable
fun FoldioStorageBreakdownCardPhonePreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            FoldioStorageBreakdownCard(
                breakdown = SampleBreakdown,
                versionHistory = SampleVersionHistory,
                layout = StorageBreakdownLayout.PHONE,
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "Storage breakdown card - Phone (no footer)",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE,
)
@Composable
fun FoldioStorageBreakdownCardPhoneNoFooterPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            FoldioStorageBreakdownCard(
                breakdown = SampleBreakdown,
                layout = StorageBreakdownLayout.PHONE,
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "Storage breakdown card - Tablet (with VH footer)",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_TABLET,
)
@Composable
fun FoldioStorageBreakdownCardTabletPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            FoldioStorageBreakdownCard(
                breakdown = SampleBreakdown,
                versionHistory = SampleVersionHistory,
                layout = StorageBreakdownLayout.TABLET,
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "Storage breakdown card - PhoneLandscape (with VH footer)",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_LANDSCAPE,
)
@Composable
fun FoldioStorageBreakdownCardPhoneLandscapePreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            FoldioStorageBreakdownCard(
                breakdown = SampleBreakdown,
                versionHistory = SampleVersionHistory,
                layout = StorageBreakdownLayout.PHONE_LANDSCAPE,
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "Storage indicator - states (Normal Warning Critical Offline)",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE,
)
@Composable
fun StorageIndicatorPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                StorageIndicator(
                    usedBytes = 5L * 1024 * 1024 * 1024,
                    totalBytes = 50L * 1024 * 1024 * 1024,
                    state = StorageState.NORMAL,
                )
                StorageIndicator(
                    usedBytes = 40L * 1024 * 1024 * 1024,
                    totalBytes = 50L * 1024 * 1024 * 1024,
                    state = StorageState.WARNING,
                )
                StorageIndicator(
                    usedBytes = 48L * 1024 * 1024 * 1024,
                    totalBytes = 50L * 1024 * 1024 * 1024,
                    state = StorageState.CRITICAL,
                )
                StorageIndicator(
                    usedBytes = 25L * 1024 * 1024 * 1024,
                    totalBytes = 50L * 1024 * 1024 * 1024,
                    state = StorageState.OFFLINE,
                )
            }
        }
    }
}

@PreviewTest
@Preview(
    name = "Storage indicator - compact",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun StorageIndicatorCompactPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StorageIndicator(
                    usedBytes = 25L * 1024 * 1024 * 1024,
                    totalBytes = 50L * 1024 * 1024 * 1024,
                    state = StorageState.NORMAL,
                    size = StorageIndicatorSize.COMPACT,
                )
                StorageIndicator(
                    usedBytes = 48L * 1024 * 1024 * 1024,
                    totalBytes = 50L * 1024 * 1024 * 1024,
                    state = StorageState.CRITICAL,
                    size = StorageIndicatorSize.COMPACT,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// SyncStatusIndicator (per-item) — all 12 ItemSyncStatus states. Each must
// render with a distinct (icon, tint) pair per Figma `sync-badge` (1001:472).
// Six per row keeps the preview compact at 411dp width.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "Sync status indicator - 12 states",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE,
)
@Composable
fun SyncStatusIndicatorPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    SyncStatusIndicator(syncStatus = ItemSyncStatus.SYNCED)
                    SyncStatusIndicator(syncStatus = ItemSyncStatus.AVAILABLE)
                    SyncStatusIndicator(syncStatus = ItemSyncStatus.UNAVAILABLE)
                    SyncStatusIndicator(syncStatus = ItemSyncStatus.SYNCING)
                    SyncStatusIndicator(syncStatus = ItemSyncStatus.UPLOADING)
                    SyncStatusIndicator(syncStatus = ItemSyncStatus.UPLOAD_QUEUED)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    SyncStatusIndicator(syncStatus = ItemSyncStatus.ERROR)
                    SyncStatusIndicator(syncStatus = ItemSyncStatus.CONFLICT)
                    SyncStatusIndicator(syncStatus = ItemSyncStatus.DOWNLOADING)
                    SyncStatusIndicator(syncStatus = ItemSyncStatus.DOWNLOAD_FAILED)
                    SyncStatusIndicator(syncStatus = ItemSyncStatus.DOWNLOAD_QUEUED)
                    SyncStatusIndicator(syncStatus = ItemSyncStatus.PARTIALLY_OFFLINE)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Snackbars (FoldioSnackbar) — render each kind stacked. Material icons
// referenced by `kindIconAndTint` for SUCCESS/RECONNECT/MOVE/BULK_PARTIAL all
// resolve to filled icons available in `material-icons-core`.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "Snackbar - 7 kinds",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE,
)
@Composable
fun FoldioSnackbarKindsPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FoldioSnackbar(message = "Saved", kind = FoldioSnackbarKind.SUCCESS)
                FoldioSnackbar(
                    message = "Reconnecting…",
                    kind = FoldioSnackbarKind.RECONNECT,
                )
                FoldioSnackbar(
                    message = "Failed to upload",
                    kind = FoldioSnackbarKind.ERROR,
                    action = SnackbarAction(label = "Retry", onClick = {}),
                )
                FoldioSnackbar(message = "Search ready", kind = FoldioSnackbarKind.INFO)
                FoldioSnackbar(
                    message = "Moved to Documents",
                    kind = FoldioSnackbarKind.MOVE,
                    action = SnackbarAction(label = "Undo", onClick = {}),
                )
                FoldioSnackbar(
                    message = "3 of 5 uploaded",
                    kind = FoldioSnackbarKind.BULK_PARTIAL,
                )
                // W5' WARNING kind — foreground conflict-detected surface with a
                // Resolve action button. Amber tint via `extended.warning`.
                FoldioSnackbar(
                    message = "Conflict detected on report.pdf",
                    kind = FoldioSnackbarKind.WARNING,
                    action = SnackbarAction(label = "Resolve", onClick = {}),
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Pagination footer (FoldioPaginationFooter)
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "Pagination footer - states",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE,
)
@Composable
fun FoldioPaginationFooterPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FoldioPaginationFooter(state = PaginationFooterState.IDLE, onLoadMore = {})
                FoldioPaginationFooter(state = PaginationFooterState.LOADING)
                FoldioPaginationFooter(state = PaginationFooterState.END, totalItemCount = 128)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// State components (FoldioStateComponents) — Loading / Error / Empty
// FoldioErrorState/FoldioEmptyState may be invoked without an icon to avoid
// pulling in `material-icons-extended`.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "Loading indicator",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE,
    heightDp = 200,
)
@Composable
fun FoldioLoadingIndicatorPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            FoldioLoadingIndicator()
        }
    }
}

@PreviewTest
@Preview(
    name = "Empty state - SCREEN density",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE,
    heightDp = 360,
)
@Composable
fun FoldioEmptyStatePreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            // No icon — `material-icons-extended` not on screenshotTest classpath.
            // Generic copy: this DS atom is reused across empty search results,
            // empty folders, etc. — preview shouldn't suggest a specific feature.
            FoldioEmptyState(
                message = "Nothing here yet",
                subtitle = "Items will appear here once available.",
                actionText = "Refresh",
                onAction = {},
            )
        }
    }
}

// CARD-density scenarios per Figma `empty-state` (1130:2017). Five named
// scenarios (EmptyFolder, NoResults, UpToDate, NoRecent, NoOffline) packed
// into a single preview to keep the golden surface compact.
@PreviewTest
@Preview(
    name = "Empty state - CARD scenarios",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE,
    heightDp = 720,
)
@Composable
fun FoldioEmptyStateScenariosPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                FoldioEmptyState(
                    message = "Empty folder",
                    subtitle = "Drop files here to get started.",
                    density = com.plcoding.foldio.core.designsystem.components.EmptyStateDensity.CARD,
                )
                FoldioEmptyState(
                    message = "No results",
                    subtitle = "Try a different keyword.",
                    density = com.plcoding.foldio.core.designsystem.components.EmptyStateDensity.CARD,
                )
                FoldioEmptyState(
                    message = "You're all caught up",
                    subtitle = "Everything is in sync.",
                    density = com.plcoding.foldio.core.designsystem.components.EmptyStateDensity.CARD,
                )
                FoldioEmptyState(
                    message = "No recent activity",
                    subtitle = "Files you open will appear here.",
                    density = com.plcoding.foldio.core.designsystem.components.EmptyStateDensity.CARD,
                )
                FoldioEmptyState(
                    message = "Nothing offline",
                    subtitle = "Pin files to keep them on this device.",
                    density = com.plcoding.foldio.core.designsystem.components.EmptyStateDensity.CARD,
                )
            }
        }
    }
}

@PreviewTest
@Preview(
    name = "Error state - SCREEN density",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE,
    heightDp = 360,
)
@Composable
fun FoldioErrorStatePreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            // No icon — `material-icons-extended` not on screenshotTest classpath.
            FoldioErrorState(
                message = "Couldn't load this folder",
                subtitle = "Check your connection and try again.",
                onRetry = {},
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "Error state - CARD density",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE,
    heightDp = 200,
)
@Composable
fun FoldioErrorStateCardPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            FoldioErrorState(
                message = "Couldn't refresh",
                subtitle = "Pull to retry.",
                onRetry = {},
                density = com.plcoding.foldio.core.designsystem.components.EmptyStateDensity.CARD,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Skeletons (FoldioSkeleton) — use the *Static* variant only. The shimmering
// `FoldioSkeletonRow` / `FoldioSkeletonTile` would never render the same
// pixels twice and break golden stability.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "Skeleton row - static",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE,
)
@Composable
fun FoldioSkeletonRowStaticPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FoldioSkeletonRowStatic()
                FoldioSkeletonRowStatic()
                FoldioSkeletonRowStatic()
            }
        }
    }
}

// ---------------------------------------------------------------------------
// List section header (FoldioListSectionHeader)
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "List section header",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE,
)
@Composable
fun FoldioListSectionHeaderPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            FoldioListSectionHeader(label = "Today")
        }
    }
}

