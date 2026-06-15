package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.quota_active_uploads_cancel_all
import foldio.composeapp.generated.resources.quota_active_uploads_device_count
import foldio.composeapp.generated.resources.quota_active_uploads_title
import foldio.composeapp.generated.resources.quota_dialog_close_a11y
import org.jetbrains.compose.resources.stringResource

/**
 * Active-uploads bottom sheet per Figma `2655:14777` (16dp top corners,
 * surfaceVariant, drag handle). Header "Active uploads" + "N devices" + ✕, a
 * LazyColumn of [FoldioActiveUploadSessionRow]s, and a destructive
 * "Cancel all uploads" footer.
 *
 * `FoldioBottomSheet` is `actions`-list-driven (icon + label rows only) and
 * cannot host rich device rows with embedded progress bars, so this atom wraps
 * `ModalBottomSheet` directly with matching chrome (surfaceVariant container,
 * `contextMenuShape`).
 *
 * Stateless per `feedback_no_remember_in_ds_components`. State is hoisted:
 * `sheetState` is a parameter with a sensible default; the row list is supplied
 * via the `sessionRows` content slot rendered inside the sheet's LazyColumn.
 *
 * **Row-slot API choice:** rather than taking a `List<data>` + a per-item
 * renderer (which would couple the atom to a row model), the caller emits its
 * rows directly into a [LazyListScope] slot. This keeps the atom domain-free
 * and lets the caller key its items. The caller is responsible for the
 * per-row [FoldioActiveUploadSessionRow] + stable keys + testTags.
 *
 * @param deviceCount Count rendered in the header ("N devices").
 * @param onDismiss Drag-dismiss / scrim / ✕ tap.
 * @param onCancelAll Footer destructive button tap.
 * @param sessionRows LazyColumn content slot — caller emits `item { … }` /
 *   `items(…) { … }` of [FoldioActiveUploadSessionRow]s.
 * @param sheetState Hoisted sheet state (default `rememberModalBottomSheetState`).
 * @param isCancellingAll Drives the footer button loading spinner.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoldioActiveUploadsSheet(
    deviceCount: Int,
    onDismiss: () -> Unit,
    onCancelAll: () -> Unit,
    sessionRows: LazyListScope.() -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(),
    isCancellingAll: Boolean = false,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = FoldioTheme.shapes.contextMenuShape,
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier,
    ) {
        Header(
            deviceCount = deviceCount,
            onDismiss = onDismiss,
        )
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 360.dp)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = sessionRows,
        )
        VerticalSpacer(height = 16.dp)
        FoldioDestructiveButton(
            text = stringResource(Res.string.quota_active_uploads_cancel_all),
            onClick = onCancelAll,
            isLoading = isCancellingAll,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        )
        VerticalSpacer(height = 16.dp)
    }
}

@Composable
private fun Header(
    deviceCount: Int,
    onDismiss: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(Res.string.quota_active_uploads_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        HorizontalSpacer(width = 8.dp)
        Text(
            text = stringResource(Res.string.quota_active_uploads_device_count, deviceCount),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        IconButton(
            onClick = onDismiss,
            modifier = Modifier.size(32.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = stringResource(Res.string.quota_dialog_close_a11y),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Preview
@Composable
private fun FoldioActiveUploadsSheetPreview() {
    // ModalBottomSheet can't render in a static @Preview; mirror the sheet body
    // (header + rows + footer) inside a plain Column for the golden.
    FoldioTheme {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
        ) {
            Header(deviceCount = 3, onDismiss = {})
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FoldioActiveUploadSessionRow(
                    deviceName = "MacBook Pro",
                    subtitle = "12 files · 340 MB · 60%",
                    deviceKind = VersionDeviceKind.LAPTOP,
                    progress = 0.6f,
                    onCancel = {},
                )
                FoldioActiveUploadSessionRow(
                    deviceName = "Pixel 8",
                    subtitle = "3 files · 88 MB · 25%",
                    deviceKind = VersionDeviceKind.PHONE,
                    progress = 0.25f,
                    onCancel = {},
                )
                FoldioActiveUploadSessionRow(
                    deviceName = "iPad Air",
                    subtitle = "5 files · 120 MB · Queued",
                    deviceKind = VersionDeviceKind.TABLET,
                    progress = null,
                    onCancel = {},
                )
            }
            VerticalSpacer(height = 16.dp)
            FoldioDestructiveButton(
                text = "Cancel all uploads",
                onClick = {},
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            )
        }
    }
}
