package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import foldio.composeapp.generated.resources.ds_version_cell_yours_local
import org.jetbrains.compose.resources.stringResource

// ---------------------------------------------------------------------------
// FoldioVersionCell — fluid-width picker cell per Figma `version-cell`
// (1535:8723 / 1536:8742 — D2 instance).
//
// Used by the W5' conflict-resolution dialogs (D1 EditEdit pair + D2
// DeletedElsewhere singleton). Per design cache §3, the cell is content-driven
// (no hard-coded 140×94 — callers pass `Modifier.weight(1f)` to split the
// dialog row evenly), and is non-interactive in v1 (`onClick = null`).
//
// Stateless per `feedback_no_remember_in_ds_components`.
// ---------------------------------------------------------------------------

/**
 * Which side of the conflict-resolution picker this cell represents. Drives
 * the role label and is independent of selection — every kind can be either
 * Default or Selected.
 */
enum class VersionCellKind {
    /** D1 left — local pending upload, labelled "YOUR VERSION". */
    YOURS,

    /** D1 right — server's current version, labelled "SERVER VERSION". */
    THEIRS,

    /**
     * D2 single — local pending upload that exists ONLY on this device because
     * the file was deleted elsewhere. Labelled "YOUR LOCAL VERSION".
     */
    YOURS_LOCAL,
}

/**
 * Fluid-width picker cell, 12dp rounded.
 *
 * Per Figma `1535:8723` the cell stacks:
 *   1. Role label ("YOUR VERSION" / "SERVER VERSION" / "YOUR LOCAL VERSION")
 *   2. Device row — leading 12dp device-kind glyph + device name
 *   3. Timestamp
 *   4. Size label
 *
 * @param kind YOURS / THEIRS / YOURS_LOCAL — drives the role label.
 * @param deviceName Pre-resolved device name (e.g. `"Pixel 7 Pro"`,
 *   `"MacBook Pro"`). The caller resolves any null/blank fallback (locale-aware
 *   via `stringResource(versions_unknown_device)`) before passing it here.
 * @param deviceKind Drives the leading 12dp device-kind glyph in the device row.
 * @param timestamp Pre-formatted (e.g. `"Tue, 6:08 PM"`).
 * @param sizeLabel Pre-formatted human size.
 * @param isSelected Selected = primary border @1dp + tinted-primary background;
 *   Default = subtle outline border @1dp + surface bg.
 * @param onClick Optional tap handler. `null` (the W5' default) renders a
 *   non-interactive cell — D1/D2 dialogs in v1 resolve via the CTAs, not the
 *   cells (per design cache §1 "DESIGN INTENT" note).
 * @param modifier Hoisted by the caller — the dialog passes `Modifier.weight(1f)`
 *   to split the row evenly.
 */
@Composable
fun FoldioVersionCell(
    kind: VersionCellKind,
    deviceName: String,
    deviceKind: VersionDeviceKind,
    timestamp: String,
    sizeLabel: String,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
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
    // Design cache §3 — selected border tightened to 1dp (Figma) from the 1.5dp
    // pre-W5' stub.
    val borderWidth = 1.dp
    val roleLabel = when (kind) {
        VersionCellKind.YOURS -> stringResource(Res.string.ds_version_cell_yours)
        VersionCellKind.THEIRS -> stringResource(Res.string.ds_version_cell_theirs)
        VersionCellKind.YOURS_LOCAL -> stringResource(Res.string.ds_version_cell_yours_local)
    }
    val deviceGlyph: ImageVector = when (deviceKind) {
        VersionDeviceKind.LAPTOP -> Icons.Filled.Laptop
        VersionDeviceKind.PHONE -> Icons.Filled.PhoneAndroid
        VersionDeviceKind.TABLET -> Icons.Filled.Tablet
        VersionDeviceKind.OTHER -> Icons.Filled.Devices
    }
    // Compose the base modifier so the `onClick == null` path stays
    // non-interactive (no ripple, no a11y "Button" role). The clip + bg + border
    // chain is the same in both branches so the visual contract doesn't drift.
    val base = modifier
        .clip(RoundedCornerShape(12.dp))
        .background(background)
        .border(borderWidth, borderColor, RoundedCornerShape(12.dp))
    val containerModifier = if (onClick != null) base.clickable(onClick = onClick) else base
    Column(
        modifier = containerModifier.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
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
