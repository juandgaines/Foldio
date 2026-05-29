package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Laptop
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Tablet
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.extended
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.versions_chip_conflict
import foldio.composeapp.generated.resources.versions_chip_current
import foldio.composeapp.generated.resources.versions_meta_separator
import foldio.composeapp.generated.resources.versions_row_a11y
import foldio.composeapp.generated.resources.versions_row_kebab_a11y
import foldio.composeapp.generated.resources.versions_row_pin_a11y
import foldio.composeapp.generated.resources.versions_row_unpin_a11y
import org.jetbrains.compose.resources.stringResource

// ---------------------------------------------------------------------------
// FoldioVersionRow — per-version row in the Version History list.
//
// Figma `version-row` (1819:11221), 4 child variants:
//   - Default (1819:11158) — past, unpinned, non-current
//   - Current (1819:11180) — `isCurrent = true`, filled blue CURRENT chip +
//                            1.5dp blue border on the row
//   - Pinned  (1819:11198) — `isPinned = true`, pin button filled blue
//   - Conflict (1819:11220) — multi-device unresolved conflict status (NOT
//                              surfaced by AC-005 — reserved for the
//                              Conflicts feature, ships here so the atom is
//                              feature-complete).
//
// Stateless per `feedback_no_remember_in_ds_components`: every input is
// hoisted; the ViewModel maps `Version.isCurrent / isPinned` to one of the
// four [FoldioVersionState] variants. `enabled = false` (offline) reduces
// the trailing buttons to 0.38α and disables their clicks while the row
// body stays tappable so the user can still attempt to preview a cached
// past version.
//
// Tokens trace to docs/design-cache/versioning.md §4 — every colour maps to
// `colorScheme.*` or `colorScheme.extended.*`. No raw hex literals.
// ---------------------------------------------------------------------------

/**
 * Visual variant of a version row. Drives background tint, border, chip,
 * and pin-button fill independently of the data flags so the same atom
 * also serves the Conflict use case (where neither isCurrent nor isPinned
 * is the discriminator).
 */
enum class FoldioVersionState {
    DEFAULT,
    CURRENT,
    PINNED,
    CONFLICT,
}

/** Device kind that originated the version — drives the leading icon glyph. */
enum class VersionDeviceKind {
    LAPTOP,
    PHONE,
    TABLET,
    OTHER,
}

/**
 * 358×72 row, 12dp rounded, per Figma `version-row` (1819:11221).
 *
 * @param versionLabel Pre-formatted (e.g. `"v5"`) — the ViewModel formats
 *   `Version.versionNumber` via `versions_label`.
 * @param timestamp Pre-formatted timestamp string (e.g. `"Tue, 6:08 PM"`).
 *   The ViewModel does the locale-aware formatting; the atom only renders.
 * @param deviceName Pre-resolved (fallback to "Unknown device" per
 *   AC-005-005 / ERR-001 is the ViewModel's job).
 * @param sizeLabel Pre-formatted human size (e.g. `"4.5 MB"`).
 * @param deviceKind Drives the leading icon plate glyph.
 * @param state One of [FoldioVersionState]. Default/Current/Pinned/Conflict
 *   are mutually exclusive at the render layer. The
 *   `PINNED + CURRENT` overlap edge (ERR-009) is handled by the ViewModel:
 *   it passes `state = CURRENT` (CURRENT wins for the affordance) and the
 *   pin button still highlights via [isPinned].
 * @param isPinned Independent of [state] so the pin button can be filled
 *   even when [state] is CURRENT (the overlap edge AC-005 ERR-009).
 * @param onClick Tap on the row body — opens preview / read-only viewer.
 * @param onTogglePin Tap on the leading pin button — optimistic flip
 *   (PERF-002). When [enabled] is false this is a no-op.
 * @param onOpenActions Tap on the trailing kebab — opens
 *   [FoldioVersionActionsSheet]. When [enabled] is false this is a no-op.
 * @param enabled Drives the OFF-002 offline-disabled affordance: greys out
 *   trailing buttons + suppresses their click callbacks. The row body
 *   stays tappable.
 * @param isOperating True when a per-version network call (restore / delete /
 *   pin-toggle) is in flight against THIS row. Renders an inline progress
 *   indicator over the trailing kebab and suppresses every click on the row
 *   so a double-tap can't fire a second concurrent request (device-test #2).
 */
@Composable
fun FoldioVersionRow(
    versionLabel: String,
    timestamp: String,
    deviceName: String,
    sizeLabel: String,
    deviceKind: VersionDeviceKind,
    state: FoldioVersionState,
    isPinned: Boolean,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onOpenActions: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isOperating: Boolean = false,
) {
    val rowBackground = when (state) {
        FoldioVersionState.CONFLICT -> MaterialTheme.colorScheme.extended.warning.copy(alpha = 0.04f)
        else -> MaterialTheme.colorScheme.surface
    }
    val borderColor = when (state) {
        FoldioVersionState.CURRENT -> MaterialTheme.colorScheme.primary
        FoldioVersionState.CONFLICT -> MaterialTheme.colorScheme.extended.warning.copy(alpha = 0.35f)
        else -> null
    }
    val borderWidth = when (state) {
        FoldioVersionState.CURRENT -> 1.5.dp
        FoldioVersionState.CONFLICT -> 1.dp
        else -> 0.dp
    }
    val plateBackground = when (state) {
        FoldioVersionState.CURRENT -> MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
        FoldioVersionState.CONFLICT -> MaterialTheme.colorScheme.extended.warning.copy(alpha = 0.12f)
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val versionNumberColor = when (state) {
        FoldioVersionState.CONFLICT -> MaterialTheme.colorScheme.extended.warning
        else -> MaterialTheme.colorScheme.primary
    }

    val rowA11y = stringResource(
        Res.string.versions_row_a11y,
        versionLabel,
        timestamp,
        deviceName,
        sizeLabel,
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(72.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(rowBackground)
            .then(
                if (borderColor != null) {
                    Modifier.border(borderWidth, borderColor, RoundedCornerShape(12.dp))
                } else {
                    Modifier
                },
            )
            // While a per-version network call is in flight, suppress the row
            // body click so a double-tap can't open a preview / actions sheet
            // mid-restore-or-delete (device-test #2). The kebab is replaced
            // by a progress indicator further down so the affordance is
            // visible without dimming the row metadata.
            .clickable(enabled = !isOperating, onClick = onClick)
            .padding(horizontal = 12.dp)
            .semantics { contentDescription = rowA11y },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DeviceIconPlate(
            deviceKind = deviceKind,
            background = plateBackground,
            tint = versionNumberColor,
        )
        HorizontalSpacer(width = 12.dp)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Visual fix #9: consolidate title-row typography. vN and
                // timestamp share `titleSmall` for a stable baseline; the
                // separator is `bodySmall` so it visually recedes.
                Text(
                    text = versionLabel,
                    style = MaterialTheme.typography.titleSmall,
                    color = versionNumberColor,
                )
                Text(
                    text = stringResource(Res.string.versions_meta_separator),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                )
                Text(
                    text = timestamp,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            Text(
                text = "$deviceName${stringResource(Res.string.versions_meta_separator)}$sizeLabel",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        HorizontalSpacer(width = 8.dp)
        if (state == FoldioVersionState.CURRENT) {
            CurrentChip()
            HorizontalSpacer(width = 8.dp)
        } else if (state == FoldioVersionState.CONFLICT) {
            ConflictChip()
            HorizontalSpacer(width = 8.dp)
        }
        TrailingButtons(
            isPinned = isPinned,
            versionLabel = versionLabel,
            enabled = enabled && !isOperating,
            isOperating = isOperating,
            onTogglePin = onTogglePin,
            onOpenActions = onOpenActions,
        )
    }
}

@Composable
private fun DeviceIconPlate(
    deviceKind: VersionDeviceKind,
    background: androidx.compose.ui.graphics.Color,
    tint: androidx.compose.ui.graphics.Color,
) {
    val glyph: ImageVector = when (deviceKind) {
        VersionDeviceKind.LAPTOP -> Icons.Filled.Laptop
        VersionDeviceKind.PHONE -> Icons.Filled.PhoneAndroid
        VersionDeviceKind.TABLET -> Icons.Filled.Tablet
        VersionDeviceKind.OTHER -> Icons.Filled.Devices
    }
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = glyph,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun CurrentChip() {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.primary)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Figma `1819:11180` ships "✓ CURRENT" — leading check glyph.
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(12.dp),
            )
            HorizontalSpacer(width = 4.dp)
            Text(
                text = stringResource(Res.string.versions_chip_current),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimary,
            )
        }
    }
}

@Composable
private fun ConflictChip() {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.extended.warning.copy(alpha = 0.12f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.extended.warning,
                modifier = Modifier.size(12.dp),
            )
            HorizontalSpacer(width = 4.dp)
            Text(
                text = stringResource(Res.string.versions_chip_conflict),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.extended.warning,
            )
        }
    }
}

@Composable
private fun TrailingButtons(
    isPinned: Boolean,
    versionLabel: String,
    enabled: Boolean,
    isOperating: Boolean,
    onTogglePin: () -> Unit,
    onOpenActions: () -> Unit,
) {
    val pinTint = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
        // AC-005: pinned state uses the dedicated `extended.versionPin` token
        // (F5A623) per Figma — distinct from `colorScheme.primary` so a future
        // primary-blue rebrand doesn't recolor pin glyphs.
        isPinned -> MaterialTheme.colorScheme.extended.versionPin
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val kebabTint = if (enabled) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
    }
    val pinA11y = if (isPinned) {
        stringResource(Res.string.versions_row_unpin_a11y, versionLabel)
    } else {
        stringResource(Res.string.versions_row_pin_a11y, versionLabel)
    }
    IconButton(
        onClick = onTogglePin,
        enabled = enabled,
        modifier = Modifier.size(32.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.PushPin,
            contentDescription = pinA11y,
            tint = pinTint,
            modifier = Modifier.size(18.dp),
        )
    }
    if (isOperating) {
        // Device-test #2: render a small progress indicator in the kebab
        // slot while a per-version network call is in flight against this
        // row. Keeps the affordance visible without dimming row metadata.
        Box(
            modifier = Modifier.size(32.dp),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    } else {
        IconButton(
            onClick = onOpenActions,
            enabled = enabled,
            modifier = Modifier.size(32.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = stringResource(
                    Res.string.versions_row_kebab_a11y,
                    versionLabel,
                ),
                tint = kebabTint,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
