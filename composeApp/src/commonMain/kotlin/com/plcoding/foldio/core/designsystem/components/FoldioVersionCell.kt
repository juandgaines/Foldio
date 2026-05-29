package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Laptop
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Tablet
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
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
 * Per Figma `1535:8723` the cell stacks:
 *   1. Role label ("YOUR VERSION" / "SERVER VERSION")
 *   2. Device row — leading 12dp device-kind glyph + device name
 *   3. Timestamp
 *   4. Size label
 *
 * @param kind YOURS / THEIRS — drives the role label tracking 0.6px, 10sp.
 * @param deviceName Pre-resolved device name (e.g. `"Pixel 7 Pro"`,
 *   `"MacBook Pro"`). The caller resolves any null/blank fallback (locale-aware
 *   via `stringResource(versions_unknown_device)`) before passing it here.
 * @param deviceKind Drives the leading 12dp device-kind glyph in the device row.
 * @param timestamp Pre-formatted (e.g. `"Tue, 6:08 PM"`).
 * @param sizeLabel Pre-formatted human size.
 * @param isSelected Selected = filled primary border @1.5dp + selected
 *   background tint; Default = subtle outline border @1dp + surface bg.
 * @param onClick Tap = pick this side of the conflict.
 */
@Composable
fun FoldioVersionCell(
    kind: VersionCellKind,
    deviceName: String,
    deviceKind: VersionDeviceKind,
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
    val deviceGlyph: ImageVector = when (deviceKind) {
        VersionDeviceKind.LAPTOP -> Icons.Filled.Laptop
        VersionDeviceKind.PHONE -> Icons.Filled.PhoneAndroid
        VersionDeviceKind.TABLET -> Icons.Filled.Tablet
        VersionDeviceKind.OTHER -> Icons.Filled.Devices
    }
    Column(
        modifier = modifier
            .size(width = 140.dp, height = 94.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(background)
            .border(borderWidth, borderColor, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = roleLabel,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = deviceGlyph,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = deviceName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
        Text(
            text = timestamp,
            style = MaterialTheme.typography.bodySmall,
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
        )
    }
}
