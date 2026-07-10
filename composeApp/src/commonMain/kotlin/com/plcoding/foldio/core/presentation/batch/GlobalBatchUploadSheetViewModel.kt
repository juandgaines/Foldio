package com.plcoding.foldio.core.presentation.batch

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.downloads.domain.DownloadRepository
import com.plcoding.foldio.downloads.domain.DownloadState
import com.plcoding.foldio.downloads.domain.DownloadStatus
import com.plcoding.foldio.downloads.domain.RefreshingDownload
import com.plcoding.foldio.filemanagement.presentation.browser.BatchUploadAggregator
import com.plcoding.foldio.upload.domain.UploadActivity
import com.plcoding.foldio.upload.domain.UploadActivityStatus
import com.plcoding.foldio.upload.domain.UploadProgressObserver
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Owns the app-global sync pill — state, actions, and the combined transfer feed
 * (uploads + downloads + pinned refreshes) whose counts mirror `SyncState.combined*`.
 * SEC: reads only ids / display names / counts — never file content or keys.
 */
class GlobalBatchUploadSheetViewModel(
    private val aggregator: BatchUploadAggregator,
    private val uploadProgressObserver: UploadProgressObserver,
    private val downloadRepository: DownloadRepository,
    private val logger: FoldioLogger,
) : ViewModel() {

    /**
     * Reactive dismissal latch. A [MutableStateFlow] (not a plain var) so tapping ×
     * re-emits [state] immediately. Set true on dismiss, cleared on the idle→busy
     * edge by [observeWorkTransitions] so a fresh transfer re-opens the pill.
     */
    private val userDismissed = MutableStateFlow(false)

    /**
     * Latched "Sync complete". The live feeds go quiet on completion (every row
     * leaves), so completion can't be derived from a single drain tick (it would
     * flip back to false on the next idle emission and the pill would vanish before
     * the user could dismiss it). [observeWorkTransitions] latches it true on the
     * busy→idle edge and clears it on dismiss / new work.
     */
    private val syncComplete = MutableStateFlow(false)

    /** Pill counts folded from the three durable transfer feeds (no intent state). */
    private val pillCounts: Flow<GlobalSyncPillState> =
        combine(
            uploadProgressObserver.observeActivity()
                .catch { emit(emptyList()) },
            downloadRepository.observeDownloads()
                .catch { emit(emptyList()) },
            downloadRepository.observeRefreshing()
                .catch { emit(emptyList()) },
        ) { uploads, downloads, refreshing ->
            toPillState(uploads, downloads, refreshing)
        }

    /**
     * Pill state = counts + the dismissal/completion latches. A pure combine (the
     * latches are driven separately by [observeWorkTransitions]), `WhileSubscribed`
     * so it idles when no screen is mounted.
     */
    val state: StateFlow<GlobalSyncPillState> =
        combine(pillCounts, userDismissed, syncComplete) { pill, dismissed, complete ->
            pill.copy(userDismissed = dismissed, complete = complete)
        }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS),
                initialValue = GlobalSyncPillState.Empty,
            )

    /**
     * One-shot navigation events. The pill's body tap is "drill into the transfers
     * surface" — but the VM must not know `SyncRoute` exists (navigation types
     * never leak into presentation). The tap is funnelled through this Channel and
     * `App.kt` maps it to `navController.navigate(SyncRoute)` at the host call site.
     */
    private val _events = Channel<BatchUploadHostEvent>(Channel.BUFFERED)
    val events: Flow<BatchUploadHostEvent> = _events.receiveAsFlow()

    init {
        logger.info(tag = TAG, message = "Batch aggregator feed init")
        // VM-lifetime (not composition-tied) so a fast Worker terminal isn't missed
        // before FileBrowser subscribes — the cross-feature batch-snackbar contract.
        viewModelScope.launch {
            uploadProgressObserver.observe().collect { event ->
                aggregator.onTerminal(event)
            }
        }
        viewModelScope.launch {
            uploadProgressObserver.observeRunning().collect { sample ->
                aggregator.onProgress(
                    uploadId = sample.uploadId,
                    fraction = sample.fraction,
                )
            }
        }
        observeWorkTransitions()
    }

    /**
     * Drive the dismissal + completion latches off live-work edges: the idle→busy
     * edge clears a stale dismissal (new transfer re-opens the pill); the busy→idle
     * edge latches "Sync complete" until dismissed. Kept out of [state]'s transform
     * so that combine stays a pure projection.
     */
    private fun observeWorkTransitions() {
        viewModelScope.launch {
            var hadTransfer = false
            pillCounts.collect { pill ->
                // Drive the dismissal + completion latches off TRANSFER work only
                // (uploads + downloads), NOT background pinned refreshes. Phase-J
                // proactive refreshes (DownloadsAligner) churn on every app
                // foreground / FULL_SYNC; counting them here re-fired "Sync
                // complete" and un-dismissed the pill on every return to the app
                // even after the user dismissed it (user-reported bug). Refreshes
                // still count toward the live pill summary (toPillState), just not
                // toward these latches. Failed transfers are durable and excluded
                // (they'd pin hadTransfer forever and block the next idle→busy edge).
                val transfer = pill.transferActive
                if (transfer) {
                    if (!hadTransfer) userDismissed.value = false
                    syncComplete.value = false
                } else if (hadTransfer && pill.failedCount == 0) {
                    syncComplete.value = true
                }
                hadTransfer = transfer
            }
        }
    }

    /**
     * Fold the three feeds into the pill's active / failed / total counts. Mirrors
     * `SyncState.combined*`: uploads (Uploading→active, Failed→failed, Queued is
     * waiting-but-not-active), downloads (DOWNLOADING→active, FAILED→failed,
     * QUEUED/PAUSED→waiting, COMPLETED ignored — it left the feed), and pinned
     * refreshes (each an active transfer). There is no done-count under the durable
     * model (a completed transfer leaves the feed); the pill uses active/failed copy.
     */
    private fun toPillState(
        uploads: List<UploadActivity>,
        downloads: List<DownloadStatus>,
        refreshing: List<RefreshingDownload>,
    ): GlobalSyncPillState {
        val uploadActive = uploads.count { it.status == UploadActivityStatus.Uploading }
        val uploadQueued = uploads.count { it.status == UploadActivityStatus.Queued }
        val uploadFailed = uploads.count { it.status == UploadActivityStatus.Failed }
        // Failed uploads are still "in flight" from the pill's view (cancellable
        // via cancel-all); downloads carry their own lifecycle on the row.
        val uploadInFlight = uploads.count { it.status != UploadActivityStatus.Failed }

        val downloadActive = downloads.count { it.state == DownloadState.DOWNLOADING }
        val downloadQueued = downloads.count {
            it.state == DownloadState.QUEUED || it.state == DownloadState.PAUSED
        }
        val downloadFailed = downloads.count { it.state == DownloadState.FAILED }
        // COMPLETED downloads have left the in-flight feed (Offline Files screen).
        val downloadInFlight = downloads.count { it.state != DownloadState.COMPLETED }

        val refreshCount = refreshing.size

        return GlobalSyncPillState(
            activeCount = uploadActive + downloadActive + refreshCount,
            queuedCount = uploadQueued + downloadQueued,
            failedCount = uploadFailed + downloadFailed,
            totalCount = uploadInFlight + downloadInFlight + refreshCount,
            // Transfer = user-initiated upload/download work only (excludes
            // background pinned refreshes). Drives the completion/dismissal
            // latches in observeWorkTransitions.
            transferActive = (uploadActive + uploadQueued + downloadActive + downloadQueued) > 0,
        )
    }

    /** Dismiss the pill (UI-only; in-flight transfers keep running). */
    fun onDismiss() {
        userDismissed.value = true
        syncComplete.value = false
    }

    /**
     * The pill body was tapped — emit a one-shot navigation event; `App.kt`
     * translates it into `navController.navigate(SyncRoute)`.
     */
    fun onPillTapped() {
        viewModelScope.launch { _events.send(BatchUploadHostEvent.NavigateToSync) }
    }

    private companion object {
        const val TAG = "GlobalSyncPill"
        const val SUBSCRIPTION_TIMEOUT_MS = 5_000L
    }
}

/**
 * Immutable state for the app-global sync pill, folded from the combined transfer
 * feed. Counts mirror `SyncState.combined*` so the pill and the Sync feed agree.
 *
 * @property activeCount transfers actively in progress (Uploading + Downloading +
 *   refreshing). Drives the "Syncing N items" copy + visibility.
 * @property queuedCount waiting-but-not-active transfers (Queued uploads + Queued/
 *   Paused downloads). Counts toward [totalCount] but not the "active" copy.
 * @property failedCount terminally-failed transfers (failed uploads + downloads).
 * @property totalCount every surviving in-flight row across both directions.
 * @property complete the feed drained to nothing after having had work — shows the
 *   persistent "Sync complete" pill until the user dismisses it.
 * @property userDismissed the user tapped × on the persistent pill; hides it until
 *   new activity arrives.
 */
data class GlobalSyncPillState(
    val activeCount: Int = 0,
    val queuedCount: Int = 0,
    val failedCount: Int = 0,
    val totalCount: Int = 0,
    val complete: Boolean = false,
    val userDismissed: Boolean = false,
    /**
     * `true` when any upload/download is active or queued (excludes background
     * pinned refreshes). Drives the completion + dismissal latches so a
     * background refresh never re-fires "Sync complete" or un-dismisses the
     * pill. Not rendered directly.
     */
    val transferActive: Boolean = false,
) {
    companion object {
        val Empty = GlobalSyncPillState()
    }
}

/** One-shot events emitted by [GlobalBatchUploadSheetViewModel]. */
sealed interface BatchUploadHostEvent {
    /** User tapped the pill body — drill into the Sync transfers screen. */
    data object NavigateToSync : BatchUploadHostEvent
}
