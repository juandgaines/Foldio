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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.core.designsystem.theme.extended
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.ds_inline_card_dismiss_a11y
import org.jetbrains.compose.resources.stringResource

/**
 * Four-kind inline banner per Figma `inline-card` (813:293) plus the SUCCESS
 * variant used by the email-verify resent state (Figma `Verify Email — Resent`
 * 458:14, FIX-LOOP-2 #2).
 *
 * Shape contract is identical across kinds (44dp height, 12dp radius, 1dp
 * border, 12dp horizontal padding); only the fill / border / text / leading
 * icon colours change per [InlineCardKind].
 */
enum class InlineCardKind {
    WARNING,
    INFO,
    ERROR,
    SUCCESS,
}

@Composable
fun FoldioInlineCard(
    text: String,
    kind: InlineCardKind,
    modifier: Modifier = Modifier,
    onDismiss: (() -> Unit)? = null,
) {
    val accent: Color = when (kind) {
        InlineCardKind.WARNING -> MaterialTheme.colorScheme.extended.warning
        InlineCardKind.INFO -> MaterialTheme.colorScheme.primary
        InlineCardKind.ERROR -> MaterialTheme.colorScheme.error
        InlineCardKind.SUCCESS -> MaterialTheme.colorScheme.extended.success
    }
    val leadingIcon = when (kind) {
        InlineCardKind.WARNING -> Icons.Default.Warning
        InlineCardKind.INFO -> Icons.Default.Info
        InlineCardKind.ERROR -> Icons.Default.ErrorOutline
        InlineCardKind.SUCCESS -> Icons.Default.CheckCircle
    }
    val shapes = FoldioTheme.shapes
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(shapes.bannerShape)
            .background(accent.copy(alpha = 0.10f))
            .border(
                width = 1.dp,
                color = accent.copy(alpha = 0.30f),
                shape = shapes.bannerShape,
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = leadingIcon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(18.dp),
        )
        HorizontalSpacer(width = 8.dp)
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = accent,
            modifier = Modifier.weight(1f),
        )
        if (onDismiss != null) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = stringResource(Res.string.ds_inline_card_dismiss_a11y),
                tint = accent,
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
}
