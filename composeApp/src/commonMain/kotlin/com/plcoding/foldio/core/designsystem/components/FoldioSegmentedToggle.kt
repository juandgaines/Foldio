package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.FoldioDarkCharcoal
import com.plcoding.foldio.core.designsystem.theme.FoldioElevatedCharcoal
import com.plcoding.foldio.core.designsystem.theme.FoldioMutedGray
import com.plcoding.foldio.core.designsystem.theme.FoldioNearWhite
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme

/**
 * Auth-only segmented toggle used inside `AuthTheme`.
 *
 * This component intentionally uses the auth palette constants
 * ([FoldioDarkCharcoal], [FoldioElevatedCharcoal], [FoldioNearWhite],
 * [FoldioMutedGray]) because the auth flow is dark-forced by design
 * (see `AuthTheme` in `FoldioTheme.kt`). **Do not use this component
 * outside of `AuthTheme`** — its visual contract assumes the auth dark
 * palette and will look wrong on any other surface.
 *
 * Figma spec (LOGIN-TAB-1): full-width × 45dp container with 12dp radius
 * and 4dp inner padding. Each option expands with equal weight × 37dp
 * height. Active tab: [FoldioElevatedCharcoal] fill, 9dp radius, label
 * [FoldioNearWhite] Inter SemiBold 14sp. Inactive tab: transparent fill,
 * label [FoldioMutedGray].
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
            .background(FoldioDarkCharcoal, FoldioTheme.shapes.fieldShape)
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
                        color = if (isSelected) FoldioElevatedCharcoal else Color.Transparent,
                        shape = FoldioTheme.shapes.tabPill
                    )
                    .clickable { onSelect(index) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = FoldioTheme.authTypography.tabLabel,
                    color = if (isSelected) FoldioNearWhite else FoldioMutedGray
                )
            }
        }
    }
}
