package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.core.designsystem.theme.extended
import com.plcoding.foldio.filemanagement.presentation.browser.BatchUploadState
import com.plcoding.foldio.filemanagement.presentation.browser.UploadRowState
import com.plcoding.foldio.filemanagement.presentation.browser.UploadRowStatus
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.action_retry
import foldio.composeapp.generated.resources.batch_upload_action_cancel
import foldio.composeapp.generated.resources.batch_upload_action_cancel_all
import foldio.composeapp.generated.resources.batch_upload_action_dismiss
import foldio.composeapp.generated.resources.batch_upload_aggregate_template
import foldio.composeapp.generated.resources.batch_upload_sheet_title
import foldio.composeapp.generated.resources.batch_upload_status_done
import foldio.composeapp.generated.resources.batch_upload_status_failed
import foldio.composeapp.generated.resources.batch_upload_status_queued
import foldio.composeapp.generated.resources.batch_upload_status_uploading_template
import org.jetbrains.compose.resources.stringResource

/**
 * R5.2d — Modal bottom sheet that surfaces the per-file progress of a
 * multi-file upload batch. Composed from existing DS atoms
 * ([FoldioGhostButton], [FoldioProgressBarFullWidth], [FoldioDivider],
 * [FileTypeIcon]) per `docs/design-cache/r5-2d-batch-upload.md` §2 — the
 * Figma source-of-truth for this composite atom is filed as a pending task
 * (no Figma frame exists yet).
 *
 * **Stateless**: receives [BatchUploadState], the platform [sheetState], and
 * four action callbacks; never holds row state, scroll state, or visibility
 * internally. Per `feedback_no_remember_in_ds_components`, [sheetState] is
 * required (no default) so the caller owns the ModalBottomSheet lifecycle
 * and can drive dismissal programmatically. Call sites use
 * `rememberModalBottomSheetState(...)` and pass the result in explicitly.
 *
 * Visibility is driven by [BatchUploadState.isVisible] — when `false` the
 * composable renders nothing. The caller does NOT wrap the call site in
 * `if (state.isVisible) { ... }` because dismiss animations require the
 * `ModalBottomSheet` to render its disappearance frames.
 *
 * Container styling matches [FoldioSortFilterSheet] / [FoldioVersionActionsSheet]
 * (the canonical bespoke sheets): `containerColor = surfaceVariant`,
 * `shape = FoldioTheme.shapes.contextMenuShape`.
 *
 * See `docs/acceptance/r5-2d-multi-file-batch.md` AC-R5-2d-030..036.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatchUploadProgressSheet(
    state: BatchUploadState,
    sheetState: SheetState,
    onCancelAll: () -> Unit,
    onCancelRow: (uploadId: String) -> Unit,
    onRetry: (uploadId: String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!state.isVisible) return
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = FoldioTheme.shapes.contextMenuShape,
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier.testTag(BatchUploadSheetTags.ROOT),
    ) {
        BatchUploadSheetContent(
            state = state,
            onCancelAll = onCancelAll,
            onCancelRow = onCancelRow,
            onRetry = onRetry,
            onDismiss = onDismiss,
        )
    }
}

/**
 * Body of [BatchUploadProgressSheet] split out for two reasons:
 *  1. `@PreviewTest` goldens render the body directly — `ModalBottomSheet`
 *     paints a scrim + slide-up animation that confuses pixel diffs.
 *  2. Tests can call this composable without a window / SheetState dance.
 *
 * Both consumers MUST match the production sheet's container styling
 * (`surfaceVariant` background) when wrapping this content.
 */
@Composable
fun BatchUploadSheetContent(
    state: BatchUploadState,
    onCancelAll: () -> Unit,
    onCancelRow: (uploadId: String) -> Unit,
    onRetry: (uploadId: String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp),
    ) {
        BatchUploadSheetHeader(
            doneCount = state.doneCount,
            totalCount = state.totalCount,
            inProgressCount = state.inProgressCount,
            hasActiveRow = hasActiveRow(state),
            onCancelAll = onCancelAll,
            onDismiss = onDismiss,
        )
        FoldioDivider()
        // LazyColumn (not Column) per PERF-002: must remain jank-free at 50
        // rows. heightIn cap keeps the sheet from swallowing the whole
        // screen on small-form-factor devices.
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 480.dp)
                .testTag(BatchUploadSheetTags.ROW_LIST),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 4.dp),
        ) {
            items(items = state.uploads, key = { it.uploadId }) { row ->
                BatchUploadRow(
                    row = row,
                    onCancelRow = onCancelRow,
                    onRetry = onRetry,
                )
            }
        }
    }
}

/**
 * Header: title + aggregate line ("N of M uploaded · K in progress") +
 * Cancel All + Dismiss buttons (AC-R5-2d-031, -032, -035). Cancel All is
 * suppressed when no row is still active (queued or uploading) per
 * AC-R5-2d-032.
 */
@Composable
private fun BatchUploadSheetHeader(
    doneCount: Int,
    totalCount: Int,
    inProgressCount: Int,
    hasActiveRow: Boolean,
    onCancelAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = stringResource(Res.string.batch_upload_sheet_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = stringResource(
                Res.string.batch_upload_aggregate_template,
                doneCount,
                totalCount,
                inProgressCount,
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag(BatchUploadSheetTags.HEADER_AGGREGATE),
        )
        VerticalSpacer(height = 4.dp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (hasActiveRow) {
                FoldioGhostButton(
                    text = stringResource(Res.string.batch_upload_action_cancel_all),
                    onClick = onCancelAll,
                    modifier = Modifier.testTag(BatchUploadSheetTags.CANCEL_ALL),
                )
            } else {
                // Hold the layout slot so Dismiss stays right-aligned even
                // once Cancel All disappears (AC-R5-2d-032 + AC-R5-2d-040).
                VerticalSpacer(height = 0.dp)
            }
            FoldioGhostButton(
                text = stringResource(Res.string.batch_upload_action_dismiss),
                onClick = onDismiss,
                modifier = Modifier.testTag(BatchUploadSheetTags.DISMISS),
            )
        }
    }
}

/**
 * Single row: file-type icon (40 dp) + name + status sub-line +
 * progress bar (for Uploading/Failed only) + trailing action
 * (Retry / Cancel / nothing) per AC-R5-2d-033 and AC-R5-2d-034.
 */
@Composable
private fun BatchUploadRow(
    row: UploadRowState,
    onCancelRow: (uploadId: String) -> Unit,
    onRetry: (uploadId: String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag(BatchUploadSheetTags.row(row.uploadId)),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FileTypeIcon(
                isFolder = false,
                extension = row.displayName.substringAfterLast('.', missingDelimiterValue = ""),
            )
            HorizontalSpacer(width = 12.dp)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = row.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                StatusSubLine(row = row)
            }
            HorizontalSpacer(width = 8.dp)
            TrailingAction(
                row = row,
                onCancelRow = onCancelRow,
                onRetry = onRetry,
            )
        }
        // Progress bar only when Uploading or Failed — Queued has no progress
        // to show; Done is full-width green check in the sub-line per design.
        when (row.status) {
            UploadRowStatus.Uploading -> FoldioProgressBarFullWidth(
                progress = row.progressFraction,
                kind = ProgressBarKind.DEFAULT,
            )
            UploadRowStatus.Failed -> FoldioProgressBarFullWidth(
                progress = row.progressFraction,
                kind = ProgressBarKind.CRITICAL,
            )
            UploadRowStatus.Queued, UploadRowStatus.Done -> Unit
        }
    }
}

@Composable
private fun StatusSubLine(row: UploadRowState) {
    val (icon: ImageVector?, text: String, tint) = when (row.status) {
        UploadRowStatus.Queued -> Triple(
            Icons.Filled.Schedule,
            stringResource(Res.string.batch_upload_status_queued),
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
        UploadRowStatus.Uploading -> Triple(
            null,
            stringResource(
                Res.string.batch_upload_status_uploading_template,
                (row.progressFraction.coerceIn(0f, 1f) * 100f).toInt(),
            ),
            MaterialTheme.colorScheme.primary,
        )
        UploadRowStatus.Done -> Triple(
            Icons.Filled.CheckCircle,
            stringResource(Res.string.batch_upload_status_done),
            MaterialTheme.colorScheme.extended.success,
        )
        UploadRowStatus.Failed -> Triple(
            Icons.Filled.Cancel,
            stringResource(Res.string.batch_upload_status_failed),
            MaterialTheme.colorScheme.error,
        )
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(14.dp),
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = tint,
        )
    }
}

@Composable
private fun TrailingAction(
    row: UploadRowState,
    onCancelRow: (uploadId: String) -> Unit,
    onRetry: (uploadId: String) -> Unit,
) {
    when (row.status) {
        UploadRowStatus.Queued, UploadRowStatus.Uploading -> FoldioGhostButton(
            text = stringResource(Res.string.batch_upload_action_cancel),
            onClick = { onCancelRow(row.uploadId) },
            size = FoldioButtonSize.XS,
            modifier = Modifier.testTag(BatchUploadSheetTags.cancel(row.uploadId)),
        )
        UploadRowStatus.Failed -> FoldioGhostButton(
            text = stringResource(Res.string.action_retry),
            onClick = { onRetry(row.uploadId) },
            size = FoldioButtonSize.XS,
            modifier = Modifier.testTag(BatchUploadSheetTags.retry(row.uploadId)),
        )
        UploadRowStatus.Done -> Unit
    }
}

/**
 * AC-R5-2d-032: Cancel All is present only when at least one row is still
 * `Queued` or `Uploading`. Once every row settles (Done / Failed) the button
 * disappears — only Dismiss remains.
 */
private fun hasActiveRow(state: BatchUploadState): Boolean =
    state.rows.values.any {
        it.status == UploadRowStatus.Queued || it.status == UploadRowStatus.Uploading
    }

/**
 * Stable test tags for [BatchUploadProgressSheet]. Used by android-cli
 * structural diffs and Robot tests; production code never inspects them.
 */
object BatchUploadSheetTags {
    const val ROOT = "batch-upload-sheet"
    const val HEADER_AGGREGATE = "batch-upload-sheet:aggregate"
    const val CANCEL_ALL = "batch-upload-sheet:cancel-all"
    const val DISMISS = "batch-upload-sheet:dismiss"
    const val ROW_LIST = "batch-upload-sheet:row-list"

    fun row(uploadId: String): String = "batch-upload-sheet:row:$uploadId"
    fun cancel(uploadId: String): String = "batch-upload-sheet:cancel:$uploadId"
    fun retry(uploadId: String): String = "batch-upload-sheet:retry:$uploadId"
}
