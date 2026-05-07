package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.extended
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.ds_version_row_conflict_label
import foldio.composeapp.generated.resources.ds_version_row_current_label
import foldio.composeapp.generated.resources.ds_version_row_pinned_a11y
import org.jetbrains.compose.resources.stringResource

/**
 * State of a row/cell in the version history list. Wave 5 deferred, shipped
 * here so Wave 5 doesn't churn the DS layer.
 */
enum class FoldioVersionState {
    DEFAULT,
    CURRENT,
    PINNED,
    CONFLICT,
}

/**
 * 358x72 row in the version-history list per Figma `version-row`
 * (1819:11221). Wave 5 consumer.
 */
@Composable
fun FoldioVersionRow(
    label: String,
    timestamp: String,
    actor: String,
    state: FoldioVersionState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = when (state) {
        FoldioVersionState.DEFAULT -> MaterialTheme.colorScheme.surface
        FoldioVersionState.CURRENT -> MaterialTheme.colorScheme.primaryContainer
        FoldioVersionState.PINNED -> MaterialTheme.colorScheme.surfaceVariant
        FoldioVersionState.CONFLICT -> MaterialTheme.colorScheme.error.copy(alpha = 0.10f)
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(72.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(accent)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (state == FoldioVersionState.PINNED) {
                    HorizontalSpacer(width = 6.dp)
                    Icon(
                        imageVector = Icons.Default.PushPin,
                        contentDescription = stringResource(Res.string.ds_version_row_pinned_a11y),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            VerticalSpacer(height = 2.dp)
            Text(
                text = "$timestamp • $actor",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (state == FoldioVersionState.CURRENT) {
            HorizontalSpacer(width = 8.dp)
            Text(
                text = stringResource(Res.string.ds_version_row_current_label),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        if (state == FoldioVersionState.CONFLICT) {
            HorizontalSpacer(width = 8.dp)
            Text(
                text = stringResource(Res.string.ds_version_row_conflict_label),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.extended.warning,
            )
        }
    }
}

/**
 * 140x94 cell for horizontal version pickers per Figma `version-cell`
 * (1535:8723). Wave 5 deferred.
 */
@Composable
fun FoldioVersionCell(
    label: String,
    timestamp: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val border = if (isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outline
    }
    Column(
        modifier = modifier
            .size(width = 140.dp, height = 94.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = border,
                shape = RoundedCornerShape(12.dp),
            )
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = timestamp,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
