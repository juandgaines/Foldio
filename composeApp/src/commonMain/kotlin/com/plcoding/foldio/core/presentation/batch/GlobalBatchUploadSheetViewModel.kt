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
import com.plcoding.foldio.upload.domain.UploadRepository
import kotlinx.coroutines.CancellationException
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
 * Owns the app-global sync pill — its state, action surface, and the combined
 * transfer feed that drives it.
 *
 * The pill is mounted above the bottom-nav `NavHost` in `App.kt`, so it stays
 * visible while the user roams Home / Files / Recents / Sync / Settings.
 *
 * ## All-sync-activity feed (product decision)
 *
 * The pill now summarises EVERY transfer the Sync screen lists — uploads (single
 * AND batch), downloads, and pinned refreshes — not just multi-file uploads. It
 * therefore reads the same three durable feeds `SyncViewModel` projects, NOT the
 * `BatchUploadAggregator` (which only became visible for N>1 uploads):
 *  - [UploadProgressObserver.observeActivity] — durable `pending_uploads` feed
 *    (Queued / Uploading / Failed), single-file uploads included.
 *  - [DownloadRepository.observeDownloads] — in-flight downloads.
 *  - [DownloadRepository.observeRefreshing] — in-flight pinned refreshes.
 *
 * They are combined into [GlobalSyncPillState] (active / failed / total counts)
 * via [combine] and exposed as a `stateIn` StateFlow. The counts mirror
 * `SyncState.combined*` so the pill and the Sync feed never disagree.
 *
 * ## Batch aggregator feed (unchanged)
 *
 * This VM still drives the shared [BatchUploadAggregator] terminal/progress feed
 * from `init {}` — `FileBrowserViewModel.observeUploadTerminalEvents` reads the
 * aggregator's row membership to suppress per-file batch snackbars, so the feed
 * must keep running for the whole VM lifetime (a composition-tied collector would
 * miss a fast Worker's terminal — see git history for the first-emission-flush
 * race). The pill no longer renders FROM the aggregator, but the aggregator feed
 * is preserved for that cross-feature contract.
 *
 * SEC: reads only ids / display names / counts — never file content or keys —
 * and never logs them.
 */
class GlobalBatchUploadSheetViewModel(
    private val aggregator: BatchUploadAggregator,
    private val uploadRepository: UploadRepository,
    private val uploadProgressObserver: UploadProgressObserver,
    private val downloadRepository: DownloadRepository,
    private val logger: FoldioLogger,
) : ViewModel() {

    /**
     * Whether the user has dismissed the persistent "Sync complete" pill. The
     * live feeds go quiet on completion (every row leaves), so the pill needs an
     * intent flag to keep showing "Sync complete" until the × is tapped. Cleared
     * automatically when new activity arrives (a fresh transfer re-opens the pill).
     */
    private val userDismissed = MutableStateFlow(false)

    /** Tracks whether activity was non-empty on the previous combine tick. */
    private var hadActivity = false

    /**
     * Combined transfer feed → [GlobalSyncPillState]. The three durable feeds are
     * each `.catch`-guarded so one failing feed never blanks the pill (REL — the
     * pill must keep summarising the feeds that are still healthy). Hosted in
     * `viewModelScope` with `WhileSubscribed` so it idles when no screen is mounted.
     */
    val state: StateFlow<GlobalSyncPillState> =
        combine(
            uploadProgressObserver.observeActivity()
                .catch { emit(emptyList()) },
            downloadRepository.observeDownloads()
                .catch { emit(emptyList()) },
            downloadRepository.observeRefreshing()
                .catch { emit(emptyList()) },
            userDismissed,
        ) { uploads, downloads, refreshing, dismissed ->
            applyDismissalIntent(toPillState(uploads, downloads, refreshing), dismissed)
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
    }

    /**
     * Fold the three feeds into the pill's active / failed / total counts. Mirrors
     * `SyncState.combined*`: uploads (Uploading→active, Failed→failed, Queued is
     * waiting-but-not-active), downloads (DOWNLOADING→active, FAILED→failed,
     * QUEUED/PAUSED→waiting, COMPLETED ignored — it left the feed), and pinned
     * refreshes (each an active transfer). [doneCount] has no basis under the
     * durable model (a completed transfer leaves the feed), so it stays 0.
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
            // Any pending UPLOAD (Uploading/Queued) means the × confirms cancel-all.
            hasCancellableUploads = uploadActive + uploadQueued > 0,
        )
    }

    /**
     * Apply the [userDismissed] intent and "Sync complete" persistence:
     *  - new activity arriving clears a stale dismissal (a fresh transfer re-opens
     *    the pill);
     *  - when everything finishes cleanly (no active/queued/failed) the pill shows
     *    [GlobalSyncPillState.complete] until dismissed — UNLESS already dismissed.
     */
    private fun applyDismissalIntent(
        pill: GlobalSyncPillState,
        dismissed: Boolean,
    ): GlobalSyncPillState {
        val hasLiveWork =
            pill.activeCount > 0 || pill.queuedCount > 0 || pill.failedCount > 0
        // Idle → busy: a fresh transfer arrived after a dismissal, so re-open the
        // pill. Writing back makes the reset stick on later ticks; it converges —
        // next tick hadActivity is true so this branch can't re-fire.
        if (hasLiveWork && !hadActivity && dismissed) {
            userDismissed.value = false
        }
        val effectiveDismissed = if (hasLiveWork && !hadActivity) false else dismissed
        // Show "Sync complete" only after we have actually seen work go through and
        // it has now drained to nothing — not on a cold idle launch.
        val justCompleted = !hasLiveWork && hadActivity
        hadActivity = hasLiveWork
        return pill.copy(complete = justCompleted, userDismissed = effectiveDismissed)
    }

    /**
     * The × was tapped with in-flight uploads present: cancel every upload, then
     * latch the dismissal so the pill clears. Downloads/refreshes are left running
     * (they self-evict); the confirm dialog copy is upload-scoped.
     */
    fun onCancelAllUploads() {
        viewModelScope.launch {
            try {
                uploadRepository.cancelAllUploads()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Best-effort, matches UploadRepository.cancelAllUploads KDoc.
            }
            userDismissed.value = true
        }
    }

    /** Dismiss the persistent pill (UI-only; in-flight transfers keep running). */
    fun onDismiss() {
        userDismissed.value = true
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
 * @property hasCancellableUploads at least one Uploading/Queued upload — the × then
 *   routes through the "Cancel uploads?" confirm; otherwise the × is a plain dismiss.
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
    val hasCancellableUploads: Boolean = false,
    val complete: Boolean = false,
    val userDismissed: Boolean = false,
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
