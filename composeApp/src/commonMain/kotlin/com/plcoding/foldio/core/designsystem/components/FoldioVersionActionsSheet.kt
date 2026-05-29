package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Laptop
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Tablet
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.versions_action_delete
import foldio.composeapp.generated.resources.versions_action_delete_disabled_pinned_rationale
import foldio.composeapp.generated.resources.versions_action_download
import foldio.composeapp.generated.resources.versions_action_pin
import foldio.composeapp.generated.resources.versions_action_restore
import foldio.composeapp.generated.resources.versions_action_restore_hint
import foldio.composeapp.generated.resources.versions_action_unpin
import foldio.composeapp.generated.resources.versions_action_view
import foldio.composeapp.generated.resources.versions_meta_separator
import foldio.composeapp.generated.resources.versions_sheet_footer
import foldio.composeapp.generated.resources.versions_sheet_header_title
import org.jetbrains.compose.resources.stringResource

// ---------------------------------------------------------------------------
// FoldioVersionActionsSheet — per-version actions bottom sheet.
//
// Figma `version-actions-sheet` (1819:11261), 390×469. Built on top of
// [FoldioBottomSheet]. Renders a custom header (device-thumb plate + title +
// subtitle) and a fixed action list:
//   1. View this version          (always visible; OFF-003 conditional)
//   2. Download v{n}               (always visible; offline disables)
//   3. Restore as current          (HIDDEN when isCurrent — restoring the
//                                   current version is a no-op)
//   4. Pin / Unpin this version    (label swaps on isPinned)
//   5. Delete v{n}                 (HIDDEN when isCurrent; visible+DISABLED
//                                   when isPinned with rationale copy per
//                                   AC-005-024 + design cache §5.2 hint (a))
//
// **NOT shipped: "Save as new file"** — Figma draws it as action 5 but it
// maps to the removed `/fork` endpoint (spec 015 §5.4). See design cache
// §11.3 and §12 OOS-004.
//
// Stateless per `feedback_no_remember_in_ds_components`. [sheetState] is a
// REQUIRED parameter — the caller (typically a screen-level composable) owns
// the `rememberModalBottomSheetState()` instance so it can drive programmatic
// dismissal / observe drag state. F-1 fix: no default; no `remember*` inside
// the atom body.
// ---------------------------------------------------------------------------

/**
 * Per-version actions bottom sheet.
 *
 * @param versionLabel `"v2"` etc. — used in header title and trailing copy
 *   on Delete + Download.
 * @param nextVersionLabel `"v6"` — shown as the trailing hint on Restore
 *   (the resulting version number after copy-on-restore). The ViewModel
 *   computes this as `currentVersion.number + 1`.
 * @param timestamp Pre-formatted (the ViewModel formats `createdAt`).
 * @param deviceName Pre-resolved (fallback handled upstream).
 * @param sizeLabel Pre-formatted human size.
 * @param deviceKind Drives the header device-thumb glyph.
 * @param isPinned Drives Pin↔Unpin label swap.
 * @param isCurrent When true: hides Restore + Delete entirely (cannot
 *   restore current to itself; cannot delete current — pre-flight per
 *   AC-005-023).
 * @param isOnline When false: View row stays interactive only if the
 *   ViewModel reports the bytes are cached (OFF-003 gating happens upstream
 *   — this atom just disables all write actions).
 * @param canDelete When false AND visible: render Delete as disabled with
 *   the pinned rationale copy (design cache §5.2 hint (a)). Pre-flight
 *   per AC-005-024.
 * @param onView View this version → opens preview.
 * @param onDownload Download v{n} → enqueues download.
 * @param onRestore Restore as current → confirm + POST /restore.
 * @param onTogglePin Pin / Unpin → PATCH versions/{id} {pinned: bool}.
 * @param onDelete Delete v{n} → confirm + DELETE versions/{id}.
 * @param onDismiss Drag-to-dismiss / scrim tap.
 * @param sheetState Owned by the caller. DS atoms are stateless per
 *   `feedback_no_remember_in_ds_components`; the screen creates the state via
 *   `rememberModalBottomSheetState()` and forwards it here. F-1.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoldioVersionActionsSheet(
    versionLabel: String,
    nextVersionLabel: String,
    timestamp: String,
    deviceName: String,
    sizeLabel: String,
    deviceKind: VersionDeviceKind,
    isPinned: Boolean,
    isCurrent: Boolean,
    isOnline: Boolean,
    canDelete: Boolean,
    onView: () -> Unit,
    onDownload: () -> Unit,
    onRestore: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    sheetState: SheetState,
    modifier: Modifier = Modifier,
    isOperating: Boolean = false,
) {
    val viewLabel = stringResource(Res.string.versions_action_view)
    val downloadLabel = stringResource(Res.string.versions_action_download, versionLabel)
    val restoreLabel = stringResource(Res.string.versions_action_restore)
    val restoreHint = stringResource(Res.string.versions_action_restore_hint, nextVersionLabel)
    val pinLabel = if (isPinned) {
        stringResource(Res.string.versions_action_unpin)
    } else {
        stringResource(Res.string.versions_action_pin)
    }
    val deleteLabel = stringResource(Res.string.versions_action_delete, versionLabel)
    val deleteDisabledRationale = stringResource(
        Res.string.versions_action_delete_disabled_pinned_rationale,
    )

    val actions = buildList {
        add(BottomSheetAction(icon = Icons.Filled.Visibility, label = viewLabel, onClick = onView))
        add(
            BottomSheetAction(
                icon = Icons.Filled.Download,
                label = downloadLabel,
                enabled = isOnline,
                onClick = onDownload,
            ),
        )
        if (!isCurrent) {
            // Visual fix #10: render the "→ v{N+1}" hint via the new trailing-hint
            // slot on BottomSheetAction (muted, right-justified) per Figma
            // `1819:11261` — no longer inlined into the label.
            //
            // Device-test #2: while a network call is in flight against this
            // version (pinpong-toggle, restore, or delete), disable every
            // mutating action so a re-opened sheet cannot start a second
            // concurrent call. The VM also guards via its pending-set, this
            // is the UX-visible affordance.
            add(
                BottomSheetAction(
                    icon = Icons.Filled.History,
                    label = restoreLabel,
                    trailingHint = restoreHint,
                    enabled = isOnline && !isOperating,
                    onClick = onRestore,
                ),
            )
        }
        add(
            BottomSheetAction(
                icon = Icons.Filled.PushPin,
                label = pinLabel,
                enabled = isOnline && !isOperating,
                onClick = onTogglePin,
            ),
        )
        if (!isCurrent) {
            // canDelete=false (pinned) renders the row visible-but-disabled with
            // the rationale copy in the label per design cache §5.2 hint (a).
            val effectiveLabel = if (canDelete) {
                deleteLabel
            } else {
                "$deleteLabel${stringResource(Res.string.versions_meta_separator)}$deleteDisabledRationale"
            }
            add(
                BottomSheetAction(
                    icon = Icons.Filled.Delete,
                    label = effectiveLabel,
                    isDestructive = true,
                    enabled = canDelete && isOnline && !isOperating,
                    onClick = onDelete,
                ),
            )
        }
    }

    FoldioBottomSheet(
        onDismiss = onDismiss,
        actions = actions,
        modifier = modifier,
        sheetState = sheetState,
        header = {
            VersionActionsHeader(
                versionLabel = versionLabel,
                timestamp = timestamp,
                deviceName = deviceName,
                sizeLabel = sizeLabel,
                deviceKind = deviceKind,
            )
        },
        footer = {
            // Visual fix #11: footer mirrors header subtitle in long form per
            // Figma `1819:11261` (`{timestamp} · {deviceName} · {sizeLabel}`).
            VersionActionsFooter(
                timestamp = timestamp,
                deviceName = deviceName,
                sizeLabel = sizeLabel,
            )
        },
    )
}

@Composable
private fun VersionActionsFooter(
    timestamp: String,
    deviceName: String,
    sizeLabel: String,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(
            text = stringResource(
                Res.string.versions_sheet_footer,
                timestamp,
                deviceName,
                sizeLabel,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun VersionActionsHeader(
    versionLabel: String,
    timestamp: String,
    deviceName: String,
    sizeLabel: String,
    deviceKind: VersionDeviceKind,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DeviceThumbPlate(deviceKind = deviceKind)
        HorizontalSpacer(width = 12.dp)
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(
                    Res.string.versions_sheet_header_title,
                    versionLabel,
                    timestamp,
                ),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "$deviceName${stringResource(Res.string.versions_meta_separator)}$sizeLabel",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun DeviceThumbPlate(deviceKind: VersionDeviceKind) {
    val glyph: ImageVector = when (deviceKind) {
        VersionDeviceKind.LAPTOP -> Icons.Filled.Laptop
        VersionDeviceKind.PHONE -> Icons.Filled.PhoneAndroid
        VersionDeviceKind.TABLET -> Icons.Filled.Tablet
        VersionDeviceKind.OTHER -> Icons.Filled.Devices
    }
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = glyph,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp),
        )
    }
}
