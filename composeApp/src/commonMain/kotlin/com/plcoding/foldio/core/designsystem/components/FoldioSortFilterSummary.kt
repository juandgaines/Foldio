package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Two outline chips summarising the active sort and kind filter, per Figma
 * `sort-filter-summary` (1988:13021). Both chips open the same combined
 * sort/filter sheet; the caller may route them to identical lambdas or
 * scroll-anchor the sheet to a section per chip.
 *
 * Layout: `[ sortLabel direction-arrow ]  [ kindLabel ]`. Each chip is 36dp
 * tall, 18dp radius, transparent fill, 1dp `outline` border. Arrows are part
 * of the [sortLabel] string (caller-formatted) so this component stays a
 * pure visual: see `formatSortChipLabel` at the call site.
 */
@Composable
fun FoldioSortFilterSummary(
    sortLabel: String,
    kindLabel: String,
    onSortClick: () -> Unit,
    onFilterClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SummaryChip(
            label = sortLabel,
            onClick = onSortClick,
            enabled = enabled,
        )
        SummaryChip(
            label = kindLabel,
            onClick = onFilterClick,
            enabled = enabled,
        )
    }
}

@Composable
private fun SummaryChip(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean,
) {
    val borderColor = MaterialTheme.colorScheme.outline
    val textColor = MaterialTheme.colorScheme.onSurface
    val alpha = if (enabled) 1f else 0.38f

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color.Transparent)
            .border(
                border = BorderStroke(1.dp, borderColor.copy(alpha = alpha)),
                shape = RoundedCornerShape(18.dp),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = 36.dp)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = textColor.copy(alpha = alpha),
        )
    }
}
