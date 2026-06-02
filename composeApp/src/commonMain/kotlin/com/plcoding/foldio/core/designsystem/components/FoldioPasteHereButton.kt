package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.cd_clear_clipboard
import foldio.composeapp.generated.resources.file_paste_action_paste_here
import org.jetbrains.compose.resources.stringResource

/**
 * Issue #194 — floating **Paste here** pill rendered above the bottom-nav while
 * the Files clipboard is armed. Implements Figma `1173:5192` (140×48 rounded
 * primary button with a paste icon + label) plus a trailing **X** clear
 * affordance added in polish-2 (no dedicated Figma frame yet — see
 * `docs/pending/figma-impl-gaps.md`).
 *
 * Stateless — the caller decides when to render it (via `state.clipboardItem
 * != null`) and dismisses it via the success path through the ViewModel; this
 * component owns no internal state per Foldio's "DS components are stateless"
 * rule.
 *
 * Positioning is the caller's responsibility — the screen renders this as an
 * overlay anchored bottom-center (NOT in the scaffold's `floatingActionButton`
 * slot, which is bottom-end). The upload FAB is hidden while the pill is up,
 * matching Figma frame 42.
 *
 * Layout (left → divider → right):
 * ```
 * [paste-icon] Paste here │ × ]
 *  primary tap target       ↑ own tap target (onClear)
 * ```
 *
 * The X is wrapped in its own clickable Box so taps on the icon route to
 * [onClear] without firing the main [onClick]. A 1dp vertical divider
 * separates the two regions so the dual affordance reads as two actions.
 *
 * @param onClick Fires the paste — caller dispatches
 *   `FileBrowserAction.OnPasteHereClick`.
 * @param onClear Clears the clipboard without pasting — caller dispatches
 *   `FileBrowserAction.ClearClipboard`. Tap target is the X icon area only.
 * @param contentDescription Override for the **paste** action's a11y label if
 *   the caller wants to embed the staged file name ("Paste contract.pdf here")
 *   rather than the generic label. Null falls back to the visible "Paste
 *   here" label. The clear X carries its own dedicated content description
 *   (`cd_clear_clipboard`).
 */
@Composable
fun FoldioPasteHereButton(
    onClick: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val pasteLabel = stringResource(Res.string.file_paste_action_paste_here)
    val clearLabel = stringResource(Res.string.cd_clear_clipboard)
    val shape = RoundedCornerShape(24.dp)
    Surface(
        modifier = modifier
            // Figma 1173:5192 — 140×48 base. Add ~40dp on the right for the X
            // region; the pill is intentionally wider than the spec to host
            // the polish-2 clear affordance (designer to author the variant).
            .height(48.dp)
            .defaultMinSize(minWidth = 180.dp)
            .widthIn(min = 180.dp),
        shape = shape,
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxHeight(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Primary action region — paste. Owns the main tap target.
            Row(
                modifier = Modifier
                    .clip(shape)
                    .clickable(
                        onClick = onClick,
                        role = Role.Button,
                    )
                    .padding(start = 20.dp, end = 16.dp)
                    .fillMaxHeight()
                    .semantics {
                        // Either the caller-provided "Paste <name> here" or
                        // the bare label; the X has its own separate
                        // semantics node so screen-readers announce them
                        // independently.
                        this.contentDescription = contentDescription ?: pasteLabel
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.ContentPaste,
                    // Icon a11y is owned by the parent Row's semantics — null
                    // here avoids a duplicate announcement.
                    contentDescription = null,
                )
                Text(
                    text = pasteLabel,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            // 1dp divider separates the two affordances so the dual tap-
            // target reads as deliberate. Uses onPrimary at 30% so it sits
            // softly against the primary fill (matches the typical chip-
            // style trailing-action treatment).
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .padding(vertical = 10.dp)
                    .background(
                        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.3f),
                    ),
            )
            // Clear affordance — its own tap target, NOT chained off onClick.
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .clip(shape)
                    .clickable(
                        onClick = onClear,
                        role = Role.Button,
                    )
                    .padding(horizontal = 12.dp)
                    .semantics {
                        role = Role.Button
                        this.contentDescription = clearLabel
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
