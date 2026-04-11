package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme

/**
 * Segmented toggle used on the auth flow tabs (Sign In / Create Account).
 *
 * Adapts to light/dark via `MaterialTheme.colorScheme`:
 * - container: `surface`
 * - active tab: `surfaceVariant`
 * - active label: `onSurface`
 * - inactive label: `onSurfaceVariant`
 *
 * Figma ref `309:93-96` (light) / `1:819-824` (dark).
 *
 * Figma spec (LOGIN-TAB-1): full-width × 45dp container with 12dp radius
 * and 4dp inner padding. Each option expands with equal weight × 37dp
 * height.
 *
 * The component is stateless — all selection state lives in the ViewModel
 * and is passed in via [selectedIndex] + [onSelect].
 */
@Composable
fun FoldioSegmentedToggle(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(45.dp)
            .clip(FoldioTheme.shapes.fieldShape)
            .background(MaterialTheme.colorScheme.surface, FoldioTheme.shapes.fieldShape)
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEachIndexed { index, label ->
            val isSelected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(FoldioTheme.shapes.tabPill)
                    .background(
                        color = if (isSelected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent,
                        shape = FoldioTheme.shapes.tabPill
                    )
                    .clickable { onSelect(index) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = FoldioTheme.authTypography.tabLabel,
                    color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
