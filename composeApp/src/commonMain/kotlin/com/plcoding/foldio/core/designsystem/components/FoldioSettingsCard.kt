package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.extended

/**
 * Grouped rounded card container for a Settings section — Figma settings redesign
 * ([1658:10423](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1658-10423)).
 *
 * Background `extended.surfaceElevated` (#1A1A1F), corner radius 14dp, rows stacked
 * FLUSH in a [Column] with NO dividers (confirmed against the Figma source — the faint
 * separation in older mocks was row padding, not lines). Clipped to the rounded shape
 * so the first/last rows' ripples and backgrounds respect the corners.
 *
 * Stateless per `feedback_no_remember_in_ds_components` — pure layout, the caller
 * supplies the rows as [content].
 */
@Composable
fun FoldioSettingsCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.extended.surfaceElevated),
        content = content,
    )
}
