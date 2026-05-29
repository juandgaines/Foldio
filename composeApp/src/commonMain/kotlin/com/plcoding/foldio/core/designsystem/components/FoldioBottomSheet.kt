package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme

/**
 * @param trailingHint Optional muted right-justified copy rendered after the
 *   row label (e.g. `"→ v6"` on a Restore action). When `null`, no trailing
 *   slot renders. Added per Visual-Should-fix #10 — Figma `1819:11261` shows
 *   the Restore row's "→ v{N+1}" hint right-aligned, but the legacy
 *   icon+label-only shape forced consumers to inline the hint into the
 *   label, which read awkwardly.
 */
data class BottomSheetAction(
    val icon: ImageVector,
    val label: String,
    val isDestructive: Boolean = false,
    val enabled: Boolean = true,
    val trailingHint: String? = null,
    val onClick: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoldioBottomSheet(
    onDismiss: () -> Unit,
    actions: List<BottomSheetAction>,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(),
    header: @Composable (() -> Unit)? = null,
    footer: @Composable (() -> Unit)? = null,
) {

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = FoldioTheme.shapes.contextMenuShape,
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier,
    ) {
        Column {
            if (header != null) {
                header()
                FoldioDivider()
            }

            actions.forEach { action ->
                val contentColor = when {
                    !action.enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                    action.isDestructive -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurface
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .then(
                            if (action.enabled) {
                                Modifier.clickable(onClick = action.onClick)
                            } else {
                                Modifier
                            }
                        )
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = action.icon,
                        contentDescription = action.label,
                        tint = contentColor,
                        modifier = Modifier.size(24.dp),
                    )
                    HorizontalSpacer(width = 16.dp)
                    Text(
                        text = action.label,
                        style = MaterialTheme.typography.bodyLarge,
                        color = contentColor,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (action.trailingHint != null) {
                        HorizontalSpacer(width = 8.dp)
                        Text(
                            text = action.trailingHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                alpha = if (action.enabled) 1f else 0.38f,
                            ),
                        )
                    }
                }
            }

            if (footer != null) {
                FoldioDivider()
                footer()
            }

            VerticalSpacer(height = 8.dp)
        }
    }
}
