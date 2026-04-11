package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.FoldioNearWhite
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme

/**
 * Inline error banner for auth screens (Login credential errors, Reset Password
 * invalid token). Replaces the Snackbar-based error pattern for form-level
 * errors that should stay visible until the user fixes the problem.
 *
 * Figma spec (per delta LOGIN-ERR-1):
 * - Full-width × 44dp
 * - Fill: `error.copy(alpha = 0.10f)`
 * - Border: 1dp `error.copy(alpha = 0.30f)`, 12dp radius
 * - Text: Inter Regular 13sp (`bodySmall`), `error` colour, left-aligned
 * - Close icon: 18dp `Icons.Default.Close`, `FoldioNearWhite` tint, right-aligned
 */
@Composable
fun FoldioInlineErrorBanner(
    text: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val error = MaterialTheme.colorScheme.error
    val shapes = FoldioTheme.shapes
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(shapes.bannerShape)
            .background(error.copy(alpha = 0.10f))
            .border(
                width = 1.dp,
                color = error.copy(alpha = 0.30f),
                shape = shapes.bannerShape,
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = error,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = Icons.Default.Close,
            contentDescription = "Dismiss error",
            tint = FoldioNearWhite,
            modifier = Modifier
                .size(18.dp)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onDismiss,
                ),
        )
    }
}
