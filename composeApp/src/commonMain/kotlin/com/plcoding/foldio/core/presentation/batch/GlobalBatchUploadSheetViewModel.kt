package com.plcoding.foldio.core.presentation.batch

import com.plcoding.foldio.upload.domain.UploadProgressSource

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.filemanagement.presentation.browser.BatchUploadAggregator
import com.plcoding.foldio.filemanagement.presentation.browser.BatchUploadState
import com.plcoding.foldio.upload.domain.UploadProgressObserver
import com.plcoding.foldio.upload.domain.UploadError
import com.plcoding.foldio.upload.domain.UploadRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/**
 * Owns the app-global [GlobalBatchUploadSheetHost] — its state, its action
 * surface, AND the worker/BGTask event feed that drives it.
 *
 * The batch-upload progress sheet is mounted above the bottom-nav `NavHost`
 * so it stays visible while the user roams Home / Files / Recents / Sync /
 * Settings. The shared [BatchUploadAggregator] is therefore a DI `single`,
 * injected into the two ViewModels that need it — this one (reads + control
 * + feed) and `FileBrowserViewModel` (seeds rows when a batch is picked). It
 * is never injected into a composable or a non-ViewModel collaborator.
 *
 * ## Feed lives here (not a standalone class), started in `init {}`
 *
 * Previously a separate `BatchUploadAggregatorFeed` (`createdAtStart` Koin
 * `single`) owned the [UploadProgressObserver] collection. That put the
 * aggregator injection in a non-ViewModel class. Folded in here so the only
 * non-VM injection site goes away.
 *
 * Collection starts in `init {}` — deliberately NOT in an `onStart()` tied
 * to a `LaunchedEffect`. This VM is constructed on the first composition of
 * the always-mounted host (i.e. as soon as the user reaches the authed
 * graph), which is well before any batch upload can be kicked off (that
 * needs a later navigate-to-Files + pick). Starting in `init {}` keeps the
 * collector running for the whole VM lifetime and avoids the
 * composition-timing race that the old `createdAtStart` feed was guarding
 * against: a fast `UploadWorker` could go `RUNNING → SUCCEEDED` before a
 * composition-tied collector registered, and
 * `WorkManagerUploadProgressSource`'s first-emission-flush would then drop
 * the terminal as "historical", leaving a sheet row stuck on Waiting.
 *
 * Retry path matches `FileBrowserViewModel.retryBatchUploadRow`:
 * [UploadRepository.resume] (foreground), NOT [UploadRepository.resumeUpload]
 * (Worker-only — requires an explicit master-key parameter).
 */
class GlobalBatchUploadSheetViewModel(
    private val aggregator: BatchUploadAggregator,
    private val uploadRepository: UploadRepository,
    private val uploadProgressObserver: UploadProgressObserver,
    private val logger: FoldioLogger,
) : ViewModel() {

    val state: StateFlow<BatchUploadState> = aggregator.state

    /**
     * One-shot navigation events. The ops pill is a UI affordance whose only
     * action is "drill into the transfers surface" — but the VM must not know
     * `SyncRoute` exists (navigation types never leak into presentation). So
     * the tap is funnelled through this Channel and `App.kt` maps it to
     * `navController.navigate(SyncRoute)` at the host call site. Mirrors the
     * `Channel` + `receiveAsFlow` event pattern used across the app.
     */
    private val _events = Channel<BatchUploadHostEvent>(Channel.BUFFERED)
    val events: Flow<BatchUploadHostEvent> = _events.receiveAsFlow()

    init {
        logger.info(tag = TAG, message = "Feed init — subscribing to observer + runningProgress")
        viewModelScope.launch {
            uploadProgressObserver.observe().collect { event ->
                logger.info(
                    tag = TAG,
                    message = "TERMINAL ${event::class.simpleName} uploadId=${event.uploadId.take(8)}…",
                )
                aggregator.onTerminal(event)
            }
        }
        viewModelScope.launch {
            uploadProgressObserver.observeRunning().collect { sample ->
                logger.info(
                    tag = TAG,
                    message = "RUNNING uploadId=${sample.uploadId.take(8)}… fraction=${(sample.fraction * 100).toInt()}%",
                )
                aggregator.onProgress(
                    uploadId = sample.uploadId,
                    fraction = sample.fraction,
                )
            }
        }
    }

    /** Cancel every in-flight upload, then collapse the sheet. */
    fun onCancelAll() {
        viewModelScope.launch {
            try {
                uploadRepository.cancelAllUploads()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Best-effort, matches UploadRepository.cancelAllUploads KDoc.
            }
            aggregator.dismiss()
        }
    }

    /** Cancel a single in-flight upload and mark its row failed. */
    fun onCancelRow(uploadId: String) {
        viewModelScope.launch {
            try {
                uploadRepository.cancel(uploadId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Best-effort.
            }
            aggregator.markRowFailed(uploadId, UploadError.PickerCancelled)
        }
    }

    /**
     * Re-drive a failed row from the foreground. The result is consumed via
     * the terminal-event observer — no inline error to surface here (the
     * Failed row stays Failed until the next terminal tick).
     */
    fun onRetry(uploadId: String) {
        viewModelScope.launch {
            uploadRepository.resume(uploadId)
        }
    }

    /** Dismiss the sheet (UI-only; in-flight Workers keep running). */
    fun onDismiss() = aggregator.dismiss()

    /** Re-surface a previously-dismissed sheet via the re-open chip. */
    fun onShow() = aggregator.show()

    /**
     * The ongoing-operations pill was tapped. Emit a one-shot navigation
     * event; `App.kt` translates it into `navController.navigate(SyncRoute)`.
     */
    fun onPillTapped() {
        viewModelScope.launch { _events.send(BatchUploadHostEvent.NavigateToSync) }
    }

    private companion object {
        const val TAG = "BatchUploadFeed"
    }
}

/** One-shot events emitted by [GlobalBatchUploadSheetViewModel]. */
sealed interface BatchUploadHostEvent {
    /** User tapped the ops pill — drill into the Sync transfers screen. */
    data object NavigateToSync : BatchUploadHostEvent
}
