package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.ds_version_cell_theirs
import foldio.composeapp.generated.resources.ds_version_cell_yours
import org.jetbrains.compose.resources.stringResource

// ---------------------------------------------------------------------------
// FoldioVersionCell — 140×94 picker cell per Figma `version-cell` (1535:8723).
//
// **NOT USED by AC-005 / Version History browse.** Per design cache §5.3, the
// Figma states are labelled "YOUR VERSION" (Default) and "SERVER VERSION"
// (Selected) — this is the **conflict-resolution side-by-side picker** cell
// used by the future Conflicts feature (spec §7 / W5a-4). It is re-skinned
// here so:
//   - the atom matches the revised Figma tokens (no stale stub on `main`);
//   - the consumer feature (W5a-4 conflicts) can adopt it without churn;
//   - the design-cache `goldens:` block (§13) can record a Phase 6 reference.
//
// Stateless per `feedback_no_remember_in_ds_components`.
// ---------------------------------------------------------------------------

/**
 * Which side of the conflict-resolution picker this cell represents. Drives
 * the role label and is independent of selection — both kinds can be
 * either Default or Selected.
 */
enum class VersionCellKind {
    /** Local pending upload — labelled "YOUR VERSION". */
    YOURS,

    /** Server's current version — labelled "SERVER VERSION". */
    THEIRS,
}

/**
 * 140×94 picker cell, 12dp rounded.
 *
 * @param kind YOURS / THEIRS — drives the role label tracking 0.6px, 10sp.
 * @param timestamp Pre-formatted (e.g. `"Tue, 6:08 PM"`).
 * @param sizeLabel Pre-formatted human size.
 * @param isSelected Selected = filled primary border @1.5dp + selected
 *   background tint; Default = subtle outline border @1dp + surface bg.
 * @param onClick Tap = pick this side of the conflict.
 */
@Composable
fun FoldioVersionCell(
    kind: VersionCellKind,
    timestamp: String,
    sizeLabel: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val background = if (isSelected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.06f)
    } else {
        MaterialTheme.colorScheme.surface
    }
    val borderColor = if (isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.06f)
    }
    val borderWidth = if (isSelected) 1.5.dp else 1.dp
    val roleLabel = when (kind) {
        VersionCellKind.YOURS -> stringResource(Res.string.ds_version_cell_yours)
        VersionCellKind.THEIRS -> stringResource(Res.string.ds_version_cell_theirs)
    }
    Column(
        modifier = modifier
            .size(width = 140.dp, height = 94.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(background)
            .border(borderWidth, borderColor, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = roleLabel,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = timestamp,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = sizeLabel,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
        // Use Alignment for visual symmetry on the role-label baseline.
        @Suppress("UNUSED_EXPRESSION") Alignment.Start
    }
}
