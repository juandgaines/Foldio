package com.plcoding.foldio.core.presentation.batch

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plcoding.foldio.core.designsystem.components.FoldioDialog
import com.plcoding.foldio.core.designsystem.components.FoldioDialogCancelVariant
import com.plcoding.foldio.core.designsystem.components.FoldioDialogKind
import com.plcoding.foldio.core.designsystem.components.FoldioDialogLayout
import com.plcoding.foldio.core.designsystem.components.FoldioOperationsPill
import com.plcoding.foldio.core.designsystem.components.OperationsPillState
import com.plcoding.foldio.core.presentation.util.ObserveAsEvents
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.sync_cancel_all_uploads_body
import foldio.composeapp.generated.resources.sync_cancel_upload_confirm
import foldio.composeapp.generated.resources.sync_cancel_upload_dialog_title
import foldio.composeapp.generated.resources.sync_cancel_upload_dismiss
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * W5a-5 (ADR-015) — global mount for the ongoing batch-upload indicator.
 *
 * Replaces the heavy [com.plcoding.foldio.core.designsystem.components.FoldioOperationsPill]-less
 * `BatchUploadProgressSheet` + re-open FAB chip that this host previously
 * rendered. The full sheet was retired: the only persistent affordance the
 * user needs while a batch uploads is a compact summary that drills into the
 * Sync screen (the canonical transfers surface), so the host now renders a
 * single [FoldioOperationsPill] (`ongoing-operations-pill`, Figma 1357:8177)
 * docked bottom-end.
 *
 * Sits above the bottom-nav `NavHost` in `App.kt` so the pill stays visible
 * while the user roams Home / Files / Recents / Sync / Settings — not just
 * the Files screen where the batch was kicked off.
 *
 * State + the worker/BGTask event feed still come from
 * [GlobalBatchUploadSheetViewModel] (resolved via `koinViewModel`), which owns
 * the [com.plcoding.foldio.filemanagement.presentation.browser.BatchUploadAggregator]
 * (unchanged — ADR-015). The host stays a thin renderer: it derives the pill
 * variant from the aggregate counts and forwards the tap up to `App.kt` via
 * [onNavigateToSync] (the call site navigates to `SyncRoute` — the VM never
 * learns navigation types exist).
 *
 * Pill visibility: the pill renders whenever there is in-flight or failed
 * work to summarise — i.e. at least one row that is NOT a clean `Done`.
 * A batch that finishes with zero failures leaves no surviving rows to
 * summarise, so the pill disappears (mirrors the durable-feed model in
 * [com.plcoding.foldio.core.designsystem.components.FoldioOperationsPill]).
 */
@Composable
fun GlobalBatchUploadSheetHost(
    onNavigateToSync: () -> Unit,
) {
    val viewModel = koinViewModel<GlobalBatchUploadSheetViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()

    // One-shot nav: the VM emits NavigateToSync on a pill tap; we forward to
    // the call-site callback so App.kt owns the actual navController.navigate.
    ObserveAsEvents(viewModel.events) { event ->
        when (event) {
            BatchUploadHostEvent.NavigateToSync -> onNavigateToSync()
        }
    }

    // The aggregator feed (terminal + running events) is owned by
    // GlobalBatchUploadSheetViewModel — it subscribes in the VM's `init {}`,
    // which runs as this VM is constructed on the host's first composition
    // (well before any batch can be enqueued). See the VM KDoc for why this
    // avoids the fast-Worker / first-emission-flush race.

    val failedCount = state.failedCount
    val totalCount = state.totalCount

    // "Active" here counts everything not yet terminal (Queued + Uploading) so a
    // freshly-seeded batch that hasn't streamed a chunk yet still reads as
    // in-progress.
    val pendingCount = totalCount - state.doneCount - failedCount

    // Persist after a clean completion until the user taps × — visibility is
    // driven by the aggregator's userDismissed intent flag, NOT the live counts
    // (which go quiet on success). A new batch clears the flag.
    if (totalCount == 0 || state.userDismissed) return

    val pillState = when {
        failedCount > 0 && pendingCount == 0 -> OperationsPillState.HAS_FAILURES
        failedCount > 0 -> OperationsPillState.PARTIAL_FAILURE
        // No failures, nothing pending → the batch finished cleanly. Persist as
        // a "complete" pill until the user dismisses it.
        pendingCount == 0 -> OperationsPillState.COMPLETE
        else -> OperationsPillState.ACTIVE
    }

    // Device feedback: tapping the pill's × while uploads are in flight used to
    // silently dismiss the pill (Workers kept running), so cancelling an upload
    // from outside the Sync screen showed no confirmation. Now the × routes
    // through the same "Cancel upload?" confirm as the Sync row × (#344) when
    // there is pending work — confirm cancels ALL in-flight uploads. With no
    // pending work (clean/failed-only pill) the × stays a plain UI dismiss.
    var showCancelConfirm by remember { mutableStateOf(false) }

    if (showCancelConfirm) {
        FoldioDialog(
            title = stringResource(Res.string.sync_cancel_upload_dialog_title),
            body = stringResource(Res.string.sync_cancel_all_uploads_body),
            confirmText = stringResource(Res.string.sync_cancel_upload_confirm),
            cancelText = stringResource(Res.string.sync_cancel_upload_dismiss),
            kind = FoldioDialogKind.DESTRUCTIVE,
            cancelButtonVariant = FoldioDialogCancelVariant.GHOST,
            layout = FoldioDialogLayout.STACKED,
            onConfirm = {
                viewModel.onCancelAll()
                showCancelConfirm = false
            },
            onCancel = { showCancelConfirm = false },
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp)),
        contentAlignment = Alignment.BottomCenter,
    ) {
        FoldioOperationsPill(
            state = pillState,
            // Active = still-pending rows (Queued + Uploading). The ACTIVE
            // copy "Syncing {active} of {total} items" reads the first number
            // as the in-progress count, matching the Sync screen's pill.
            activeCount = pendingCount,
            onClick = viewModel::onPillTapped,
            // Durable model (ADR-017): a completed upload leaves no surviving
            // row, so there is no meaningful "done" count to surface here.
            doneCount = 0,
            totalCount = totalCount,
            failedCount = failedCount,
            // Trailing ×: while uploads are pending, confirm-then-cancel-all;
            // otherwise (clean/failed-only) dismiss the persistent pill (UI-only).
            onDismiss = {
                if (pendingCount > 0) {
                    showCancelConfirm = true
                } else {
                    viewModel.onDismiss()
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag(BatchUploadPillTags.ROOT),
        )
    }
}

/** Test tags for the global ongoing-operations pill. */
object BatchUploadPillTags {
    const val ROOT = "batch-upload-ops-pill"
}
