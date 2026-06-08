package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.extended

/**
 * Six-kind snackbar per Figma `snackbar` (820:192).
 *
 * Container: `surfaceVariant` bg, 12dp radius, 4dp shadow elevation. Leading
 * icon + tint vary per [FoldioSnackbarKind]; the body label sits to the
 * right of the icon and an optional trailing action button is rendered if
 * provided.
 *
 * Wire through `SnackbarHost` by supplying a custom `snackbar = { data ->
 * FoldioSnackbar(...) }` slot in the host.
 */
enum class FoldioSnackbarKind {
    SUCCESS,
    RECONNECT,
    ERROR,
    INFO,
    MOVE,
    BULK_PARTIAL,

    /**
     * W5' addition (design cache §6) — amber-tinted warning glyph for the
     * foreground conflict-detected snackbar (with a "Resolve" action button).
     * Distinct from [BULK_PARTIAL] because that one carries the batch-partial
     * semantic colour (also amber), whereas WARNING is purely a generic
     * "needs-attention" surface; keeping them separate avoids the call site
     * having to overload BULK_PARTIAL for non-batch flows.
     */
    WARNING,
}

data class SnackbarAction(
    val label: String,
    val onClick: () -> Unit,
)

@Composable
fun FoldioSnackbar(
    message: String,
    kind: FoldioSnackbarKind,
    modifier: Modifier = Modifier,
    action: SnackbarAction? = null,
) {
    val (icon, tint) = kindIconAndTint(kind)

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            .shadow(elevation = 4.dp, shape = RoundedCornerShape(12.dp)),
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(20.dp),
            )
            HorizontalSpacer(width = 12.dp)
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (action != null) {
                HorizontalSpacer(width = 8.dp)
                TextButton(
                    onClick = action.onClick,
                ) {
                    Text(
                        text = action.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun kindIconAndTint(kind: FoldioSnackbarKind): Pair<ImageVector, Color> {
    return when (kind) {
        FoldioSnackbarKind.SUCCESS -> Icons.Default.Check to MaterialTheme.colorScheme.extended.success
        FoldioSnackbarKind.RECONNECT -> Icons.Default.Refresh to MaterialTheme.colorScheme.extended.warning
        FoldioSnackbarKind.ERROR -> Icons.Default.ErrorOutline to MaterialTheme.colorScheme.error
        FoldioSnackbarKind.INFO -> Icons.Default.Info to MaterialTheme.colorScheme.primary
        FoldioSnackbarKind.MOVE -> Icons.Default.DriveFileMove to MaterialTheme.colorScheme.primary
        FoldioSnackbarKind.BULK_PARTIAL -> Icons.Default.Warning to MaterialTheme.colorScheme.extended.warning
        // W5' foreground conflict-detected surface — same amber tint as
        // BULK_PARTIAL (both bind to `extended.warning`) but kept as a distinct
        // enum value so call sites don't conflate "needs attention" with
        // batch-partial semantics.
        FoldioSnackbarKind.WARNING -> Icons.Default.Warning to MaterialTheme.colorScheme.extended.warning
    }
}
