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
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.ds_sort_direction_ascending
import foldio.composeapp.generated.resources.ds_sort_direction_descending
import org.jetbrains.compose.resources.stringResource

/**
 * Two outline chips for Asc / Desc selection per Figma `sort-direction-toggle`
 * (lives inside `sort-filter-sheet` `1152:2587`). Selected chip uses
 * `primary @ 16% alpha` fill, `primary` border, and `primary` text. Unselected
 * chip is transparent with an `outline` border.
 */
enum class SortDirection {
    ASC,
    DESC,
}

@Composable
fun FoldioSortDirectionToggle(
    direction: SortDirection,
    onDirectionChange: (SortDirection) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DirectionChip(
            label = stringResource(Res.string.ds_sort_direction_ascending),
            selected = direction == SortDirection.ASC,
            onClick = { onDirectionChange(SortDirection.ASC) },
            enabled = enabled,
        )
        DirectionChip(
            label = stringResource(Res.string.ds_sort_direction_descending),
            selected = direction == SortDirection.DESC,
            onClick = { onDirectionChange(SortDirection.DESC) },
            enabled = enabled,
        )
    }
}

@Composable
private fun DirectionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean,
) {
    val primary = MaterialTheme.colorScheme.primary
    val outline = MaterialTheme.colorScheme.outline
    val onSurface = MaterialTheme.colorScheme.onSurface

    val containerColor = if (selected) primary.copy(alpha = 0.16f) else Color.Transparent
    val borderColor = if (selected) primary else outline
    val textColor = if (selected) primary else onSurface
    val alpha = if (enabled) 1f else 0.38f

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(containerColor.copy(alpha = containerColor.alpha * alpha))
            .border(
                border = BorderStroke(1.dp, borderColor.copy(alpha = alpha)),
                shape = RoundedCornerShape(18.dp),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = 36.dp)
            .padding(start = 12.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = textColor.copy(alpha = alpha),
        )
    }
}
