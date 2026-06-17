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
import com.plcoding.foldio.core.designsystem.components.OperationsPillCopy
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
 * App-global mount for the sync pill (ADR-015 / "all sync activity" product
 * decision). A single [FoldioOperationsPill] docked bottom-center that summarises
 * EVERY transfer in flight — uploads (single AND batch), downloads, and pinned
 * refreshes — driven by [GlobalBatchUploadSheetViewModel]'s combined feed.
 *
 * Sits above the bottom-nav `NavHost` in `App.kt` so it stays visible on Home /
 * Files / Recents / Sync / Settings. (The Sync screen no longer renders its own
 * pill — this global one is the single canonical pill on every tab.)
 *
 * The host is a thin renderer: it maps the VM's count state to the pill variant +
 * the SYNC copy set and forwards the body tap up to `App.kt` via [onNavigateToSync]
 * (the call site navigates to `SyncRoute` — the VM never learns nav types exist).
 *
 * Visibility:
 *  - show while there is active OR failed work to summarise;
 *  - on a clean completion show "Sync complete" until the user taps × ;
 *  - hide when there is nothing to summarise and any "complete" pill was dismissed.
 */
@Composable
fun GlobalBatchUploadSheetHost(
    onNavigateToSync: () -> Unit,
) {
    val viewModel = koinViewModel<GlobalBatchUploadSheetViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()

    // One-shot nav: the VM emits NavigateToSync on a pill tap; we forward to the
    // call-site callback so App.kt owns the actual navController.navigate.
    ObserveAsEvents(viewModel.events) { event ->
        when (event) {
            BatchUploadHostEvent.NavigateToSync -> onNavigateToSync()
        }
    }

    val hasLiveWork = state.activeCount > 0 || state.failedCount > 0 || state.queuedCount > 0

    // × dismisses the pill even mid-transfer; the VM clears userDismissed on the next
    // idle→busy transition so a fresh transfer re-opens it.
    if (state.userDismissed) return
    val showComplete = state.complete

    // Nothing in flight and no completion to surface → render nothing.
    if (!hasLiveWork && !showComplete) return

    val pendingCount = state.activeCount + state.queuedCount

    val pillState = when {
        showComplete -> OperationsPillState.COMPLETE
        state.failedCount > 0 && pendingCount == 0 -> OperationsPillState.HAS_FAILURES
        state.failedCount > 0 -> OperationsPillState.PARTIAL_FAILURE
        else -> OperationsPillState.ACTIVE
    }

    // The × cancels in-flight uploads (with a confirm) when any are pending;
    // otherwise it is a plain UI dismiss (downloads/refreshes self-evict, and a
    // failed-only / complete pill has nothing to cancel).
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
                viewModel.onCancelAllUploads()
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
            copy = OperationsPillCopy.SYNC,
            // "Syncing {active} items" reads the in-progress count.
            activeCount = state.activeCount,
            onClick = viewModel::onPillTapped,
            // Durable model: a completed transfer leaves the feed, so the partial-
            // failure "{done} of {total} done" reads 0 done — only surviving
            // (active + failed) rows are counted.
            doneCount = 0,
            totalCount = state.totalCount,
            failedCount = state.failedCount,
            // × → confirm-cancel uploads when any are pending; otherwise dismiss.
            onDismiss = {
                if (state.hasCancellableUploads) {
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

/** Test tags for the global sync pill. */
object BatchUploadPillTags {
    const val ROOT = "batch-upload-ops-pill"
}
