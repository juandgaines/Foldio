package com.plcoding.foldio.core.designsystem.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.ds_expandable_fab_close_menu_a11y
import foldio.composeapp.generated.resources.ds_expandable_fab_open_menu_a11y
import org.jetbrains.compose.resources.stringResource

/**
 * Expandable FAB shipping subset per Figma `fab` (813:265). State=Collapsed
 * is the standard 56dp circular FAB; State=ExpandedMvp reveals a vertical
 * mini-menu of upload actions above the FAB.
 *
 * State=Expanded (full action set) is deferred until Wave 4 design lands;
 * use the existing [FoldioFab] for screens that only need the simple +.
 */
data class FabAction(
    val icon: ImageVector,
    val label: String,
    val onClick: () -> Unit,
)

@Composable
fun FoldioExpandableFab(
    actions: List<FabAction>,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.Bottom,
    ) {
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn() + slideInVertically(initialOffsetY = { it }),
            exit = fadeOut() + slideOutVertically(targetOffsetY = { it }),
        ) {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 12.dp),
            ) {
                actions.forEach { action ->
                    ActionRow(action = action, onPick = {
                        action.onClick()
                        onExpandedChange(false)
                    })
                }
            }
        }

        FoldioFab(
            onClick = { onExpandedChange(!expanded) },
            icon = {
                Icon(
                    imageVector = if (expanded) Icons.Default.Close else Icons.Default.Add,
                    contentDescription = if (expanded) {
                        stringResource(Res.string.ds_expandable_fab_close_menu_a11y)
                    } else {
                        stringResource(Res.string.ds_expandable_fab_open_menu_a11y)
                    },
                    tint = MaterialTheme.colorScheme.onPrimary,
                )
            },
        )
    }
}

@Composable
private fun ActionRow(action: FabAction, onPick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = action.label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(horizontal = 10.dp, vertical = 6.dp),
        )
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(8.dp))
        androidx.compose.foundation.layout.Box(
            modifier = Modifier
                .size(40.dp)
                .clip(FoldioTheme.shapes.fabShape)
                .background(MaterialTheme.colorScheme.primary)
                .clickable(onClick = onPick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = action.icon,
                contentDescription = action.label,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
