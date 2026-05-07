package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.ds_sort_filter_apply
import foldio.composeapp.generated.resources.ds_sort_filter_reset
import org.jetbrains.compose.resources.stringResource

/**
 * Convenience sheet that composes [FoldioSortChipsRow] + [FoldioSortDirectionToggle]
 * + [FoldioCheckboxRow] + [FoldioRadioRow] inside a [ModalBottomSheet] per Figma
 * `sort-filter-sheet` (1152:2587).
 *
 * The shape is intentionally generic — callers wire whichever sort/filter
 * primitives their feature needs into [content]. Apply / Reset actions are
 * provided as standard slots so every sheet looks consistent.
 *
 * [sheetState] is required (no default) per project rule
 * (`feedback_no_remember_in_ds_components.md`): the caller owns the modal
 * sheet's animation state so it can pre-configure
 * `skipPartiallyExpanded = true` for content-tall sheets and dismiss
 * programmatically.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoldioSortFilterSheet(
    title: String,
    sheetState: SheetState,
    onApply: () -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    applyEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = FoldioTheme.shapes.contextMenuShape,
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            content()
            VerticalSpacer(height = 4.dp)
            androidx.compose.foundation.layout.Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                FoldioGhostButton(
                    text = stringResource(Res.string.ds_sort_filter_reset),
                    onClick = onReset,
                )
                FoldioPrimaryButton(
                    text = stringResource(Res.string.ds_sort_filter_apply),
                    onClick = onApply,
                    enabled = applyEnabled,
                )
            }
        }
    }
}
