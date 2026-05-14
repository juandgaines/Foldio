package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.drag_overlay_a11y_bulk
import foldio.composeapp.generated.resources.drag_overlay_a11y_single
import foldio.composeapp.generated.resources.drag_overlay_bulk_label
import org.jetbrains.compose.resources.stringResource

/**
 * Content payload for [FoldioDragOverlay].
 *
 * The atom is intentionally split into a `Single` (drag of one item — show
 * its name + icon) and `Bulk` (drag of N items — show "N items" + a stacked-
 * cards glyph). Callers pick the variant based on whether multi-select was
 * active when the drag gesture started.
 */
sealed interface FoldioDragOverlayContent {
    /**
     * Single item being dragged — chip shows the item's name + the caller-
     * provided icon (typically a [FileTypeIcon]).
     */
    data class Single(
        val name: String,
        val icon: @Composable () -> Unit,
    ) : FoldioDragOverlayContent

    /**
     * N items being dragged — chip shows "N items" + a stacked-cards glyph
     * (placeholder icon; replace with the canonical Figma asset once the
     * design lead draws the chip).
     */
    data class Bulk(
        val itemCount: Int,
    ) : FoldioDragOverlayContent
}

/**
 * Floating drag chip that follows the finger during a drag-to-move gesture.
 *
 * Phase E PR-6 (Files browsing — `1139:1595`, drag axis states 35–38).
 *
 * **Figma gap.** This atom is undrawn at DS-atom level in Figma — state 35
 * shows the in-place row's semi-transparent pickup state, state 38 shows the
 * post-drop snackbar, but the floating chip itself has no frame in
 * `813:158` (the DS components page). See
 * `docs/design-cache/files-browsing.md` § "Pending Figma gaps" #1.
 *
 * Invented per Material drag conventions until the design lead adds a
 * canonical frame:
 *  - Rounded card, 12dp corner, `surfaceContainerHighest` fill.
 *  - 8dp shadow elevation → "lifted off the surface".
 *  - 0.95f alpha → translucent enough to peek at content under the finger.
 *  - 56dp height, wraps width up to 240dp.
 *  - Single content: 40dp leading icon-tile + name (titleSmall, single line).
 *  - Bulk content: 40dp leading stacked-cards icon (placeholder) + "N items".
 *
 * **Positionless.** The DS atom does NOT know where to render itself — the
 * gesture handler in the consumer wraps it with `Modifier.offset { dragOffset
 * }` (or equivalent) and renders it above the regular row layer (typically
 * via a `Popup` or a top-level `Box` overlay). That wiring is owned by the
 * Phase E flow-integration PRs, not this DS-atom-only PR.
 *
 * **Stateless re: drop-target.** The row-level
 * [FileItemRowDragState.DropValid] / [FileItemRowDragState.DropInvalid]
 * states already light up the destination row — the chip itself does not
 * need to convey valid/invalid state. A "drop-state accent ring" parameter
 * can be added later if needed.
 *
 * **Accessibility.** The chip carries `liveRegion = Polite` so TalkBack
 * announces it once when it appears mid-gesture. `Role.Image` because the
 * chip itself is not interactive — the gesture handler owns drop logic.
 */
@Composable
fun FoldioDragOverlay(
    content: FoldioDragOverlayContent,
    modifier: Modifier = Modifier,
) {
    val a11yDescription: String = when (content) {
        is FoldioDragOverlayContent.Single ->
            stringResource(Res.string.drag_overlay_a11y_single, content.name)
        is FoldioDragOverlayContent.Bulk ->
            stringResource(Res.string.drag_overlay_a11y_bulk, content.itemCount)
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = modifier
            .alpha(0.95f)
            .shadow(elevation = 8.dp, shape = RoundedCornerShape(12.dp))
            .widthIn(max = 240.dp)
            .heightIn(min = 56.dp, max = 56.dp)
            .semantics {
                contentDescription = a11yDescription
                role = Role.Image
                liveRegion = LiveRegionMode.Polite
            },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (content) {
                is FoldioDragOverlayContent.Single -> {
                    content.icon()
                    HorizontalSpacer(width = 12.dp)
                    Text(
                        text = content.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                is FoldioDragOverlayContent.Bulk -> {
                    BulkStackedIconTile(icon = Icons.Filled.ContentCopy)
                    HorizontalSpacer(width = 12.dp)
                    Text(
                        text = stringResource(
                            Res.string.drag_overlay_bulk_label,
                            content.itemCount,
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Placeholder 40dp icon tile for the [FoldioDragOverlayContent.Bulk] variant.
 * Uses `surfaceVariant` / `onSurfaceVariant` to match the visual weight of
 * [FileTypeIcon] tiles in the Single variant. Replace the inner glyph with
 * the canonical Figma asset once the design lead draws it.
 */
@Composable
private fun BulkStackedIconTile(icon: ImageVector) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
    }
}
