package com.plcoding.foldio.core.presentation.batch

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plcoding.foldio.core.designsystem.components.BatchUploadProgressSheet
import com.plcoding.foldio.filemanagement.presentation.browser.UploadRowStatus
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.batch_upload_reopen_chip_in_flight
import foldio.composeapp.generated.resources.batch_upload_reopen_chip_recent
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * R5.2d fix-loop — global mount for [BatchUploadProgressSheet] + the
 * floating re-open chip. Sits above the bottom-nav `NavHost` in `App.kt`
 * so the user can see batch-upload progress from Home / Files / Recents /
 * Sync / Settings — not just the Files screen where the batch was kicked
 * off.
 *
 * Two visible surfaces, driven by the same [BatchUploadAggregator] state:
 *
 *  - The full [BatchUploadProgressSheet] when `state.isVisible == true`.
 *  - A small floating "in-flight uploads" chip when there are rows
 *    (`state.rows.isNotEmpty()`) but the sheet was dismissed
 *    (`state.isVisible == false`). Tapping the chip flips
 *    `isVisible = true` via [BatchUploadAggregator.show] so the user can
 *    re-surface the sheet without starting a new batch.
 *
 * State + actions come from [GlobalBatchUploadSheetViewModel] (resolved via
 * `koinViewModel`), which owns the [com.plcoding.foldio.filemanagement.presentation.browser.BatchUploadAggregator]
 * + [com.plcoding.foldio.upload.domain.UploadRepository] collaborators. The
 * host stays a thin renderer — no data-layer dependency reaches the
 * composable directly.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlobalBatchUploadSheetHost() {
    val viewModel = koinViewModel<GlobalBatchUploadSheetViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)

    // The aggregator feed (terminal + running events) is owned by
    // GlobalBatchUploadSheetViewModel — it subscribes in the VM's `init {}`,
    // which runs as this VM is constructed on the host's first composition
    // (well before any batch can be enqueued). See the VM KDoc for why this
    // avoids the fast-Worker / first-emission-flush race.

    BatchUploadProgressSheet(
        state = state,
        sheetState = sheetState,
        onCancelAll = viewModel::onCancelAll,
        onCancelRow = viewModel::onCancelRow,
        onRetry = viewModel::onRetry,
        onDismiss = viewModel::onDismiss,
    )

    // Re-open chip: small floating FAB-style indicator that appears
    // bottom-end whenever there are rows in the aggregator but the
    // user has dismissed the sheet. Badge count surfaces the number of
    // rows still in-flight (Queued + Uploading); zero means everything
    // is in a terminal state (Done / Failed) and the chip becomes a
    // history re-opener.
    if (!state.isVisible && state.rows.isNotEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(PaddingValues(end = 16.dp, bottom = 96.dp)),
            contentAlignment = Alignment.BottomEnd,
        ) {
            val inFlightCount = state.rows.values.count { row ->
                row.status == UploadRowStatus.Queued ||
                    row.status == UploadRowStatus.Uploading
            }
            FloatingActionButton(
                onClick = viewModel::onShow,
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier
                    .size(56.dp)
                    .wrapContentSize()
                    .testTag(BatchUploadReopenChipTags.ROOT),
            ) {
                if (inFlightCount > 0) {
                    BadgedBox(
                        badge = {
                            Badge { Text(text = inFlightCount.toString()) }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Upload,
                            contentDescription = stringResource(
                                Res.string.batch_upload_reopen_chip_in_flight,
                                inFlightCount,
                            ),
                        )
                    }
                } else {
                    Icon(
                        imageVector = Icons.Filled.Upload,
                        contentDescription = stringResource(
                            Res.string.batch_upload_reopen_chip_recent,
                        ),
                    )
                }
            }
        }
    }
}

/** Test tags for the global re-open chip. */
object BatchUploadReopenChipTags {
    const val ROOT = "batch-upload-reopen-chip"
}
