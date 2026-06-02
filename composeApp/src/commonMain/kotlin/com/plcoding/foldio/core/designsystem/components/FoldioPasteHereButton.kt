package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.file_paste_action_paste_here
import org.jetbrains.compose.resources.stringResource

/**
 * Issue #194 — floating **Paste here** pill rendered above the bottom-nav while
 * the Files clipboard is armed. Implements Figma `1173:5192` (140×48 rounded
 * primary button with a paste icon + label). Stateless — the caller decides
 * when to render it (via `state.clipboardItem != null`) and dismisses it via
 * the success path through the ViewModel; this component owns no internal
 * state per Foldio's "DS components are stateless" rule.
 *
 * Positioning is the caller's responsibility — the FileBrowserScreen passes
 * this into [FoldioScaffold.floatingActionButton] so it occupies the same slot
 * the upload FAB normally would, sitting above the bottom-nav rail at the
 * scaffold's bottom-end inset. The team-lead decision was to swap the FAB for
 * the Paste here button while the clipboard is armed (rather than render both
 * — Figma frame 42 only shows the Paste here button, not the FAB).
 *
 * @param onClick Fires the paste — caller dispatches
 *   `FileBrowserAction.OnPasteHereClick`.
 * @param contentDescription Override for a11y if the caller wants to embed
 *   the staged file name ("Paste contract.pdf here") rather than the generic
 *   label. Null falls back to the visible "Paste here" label.
 */
@Composable
fun FoldioPasteHereButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val label = stringResource(Res.string.file_paste_action_paste_here)
    Button(
        onClick = onClick,
        modifier = modifier
            // Figma 1173:5192 — 140×48. `widthIn` keeps it from collapsing
            // when the content-description override is short, and `height`
            // pins the 48dp baseline.
            .height(48.dp)
            .defaultMinSize(minWidth = 140.dp)
            .widthIn(min = 140.dp)
            .semantics {
                role = Role.Button
                this.contentDescription = contentDescription ?: label
            },
        shape = RoundedCornerShape(24.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ),
        contentPadding = ButtonDefaults.ContentPadding,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.ContentPaste,
                // Icon a11y is owned by the parent Button's semantics — null
                // here avoids a duplicate announcement.
                contentDescription = null,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(end = 4.dp),
            )
        }
    }
}
