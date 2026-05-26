package com.plcoding.foldio.sync.presentation

import com.plcoding.foldio.upload.domain.UploadProgressObserver

import com.plcoding.foldio.upload.domain.UploadActivity
import com.plcoding.foldio.upload.domain.UploadActivityStatus
import com.plcoding.foldio.upload.domain.UploadError
import com.plcoding.foldio.upload.domain.UploadRunningProgress
import com.plcoding.foldio.upload.domain.UploadTerminalEvent
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * W5a durable-feed (ADR-017) thin projection holder for the Sync tab's
 * Transferring / Queued / Failed feed.
 *
 * The feed source is now `UploadProgressObserver.observeActivity()` — a
 * **durable** `Flow<List<UploadActivity>>` derived from the persisted
 * `pending_uploads` table ⨝ the live platform work-state. It repopulates on
 * cold start, so failed / queued / in-flight uploads survive process death and
 * stay retryable. This retires the old live-only model (`observeRunning()` +
 * terminal `observe()` folded via `onLocalProgress`/`onLocalTerminal`) and its
 * Done-linger eviction machinery: a completed upload's `pending_uploads` row is
 * deleted, so it simply **disappears** from the next `observeActivity()`
 * emission — a completion is a removal, never a lingering `Done` row.
 *
 * The aggregator is therefore a stateless projection of the latest activity
 * snapshot: [setActivity] takes the full list and folds it into one
 * [SyncActivityState] via [SyncActivityState.fromActivities]. There is no
 * per-row bookkeeping, no clock, and no timer — the durable feed is the single
 * source of truth and a re-emission fully describes the new state.
 *
 * Lives in `commonMain` with NO Compose imports (mirrors
 * `filemanagement/presentation/browser/BatchUploadAggregator`) so the same
 * projection applies on Android and iOS. The ViewModel owns one shared instance
 * (a DI `single` — the Sync screen is recreated on tab re-entry but the feed
 * must keep its latest snapshot across those recreations) and feeds it from a
 * `viewModelScope` collector.
 *
 * ## Contract
 *
 *  - **Single source of truth.** The published [SyncActivityState] is derived
 *    purely from the most recent [setActivity] list. There is no optimistic
 *    view-side mutation: Retry re-enqueues the Worker (the row reclassifies
 *    `Queued`→`Uploading` via the next feed emission) and Clear deletes the
 *    durable record (the row vanishes from the next emission) — both flow back
 *    through `observeActivity()`, so the aggregator never removes a row itself.
 *
 *  - **Ordering.** [setActivity] preserves the incoming list order. The Android
 *    / iOS actuals order `pending_uploads` deterministically; the projection
 *    keeps that order so Compose lists have a stable iteration order across
 *    recompositions.
 *
 *  - **No Done state.** [UploadActivityStatus] is `Queued`/`Uploading`/`Failed`
 *    only; `SUCCEEDED` uploads are absent from the feed (their row is deleted on
 *    success).
 *
 * The single internal [MutableStateFlow] is mutated via an atomic [update] CAS
 * (mirrors `BatchUploadAggregator`): [setActivity] is called from a
 * `launchIn(viewModelScope)` collector, so a CAS loop — not "happens to run on
 * Main" — is what makes concurrent mutation correct.
 */
class SyncActivityAggregator {

    /**
     * Single source of truth — the published [SyncActivityState], folded from
     * the latest [setActivity] list inside one atomic [update] CAS.
     */
    private val _state = MutableStateFlow(SyncActivityState.Empty)

    /**
     * Public projection consumed by `SyncViewModel.observeAggregate()` (as a
     * `Flow` via `onEach`) and by tests (via `.value`).
     */
    val state: StateFlow<SyncActivityState> = MappedStateFlow(_state) { it }

    /**
     * Replace the feed with the latest durable activity snapshot. Projects the
     * full [activities] list into a fresh [SyncActivityState] — Queued /
     * Uploading rows populate the Transferring feed, Failed rows the Failed
     * feed, and the derived counts drive the chip badges + footer pill. The
     * incoming order is preserved.
     *
     * The folder-name overlay (parentId → display name) is applied VM-side when
     * projecting [SyncActivityState] into `SyncState`; this pure projection
     * leaves `folderName` null.
     */
    fun setActivity(activities: List<UploadActivity>) {
        _state.update { SyncActivityState.fromActivities(activities) }
    }
}

/**
 * Scope-free read-only [StateFlow] that projects a source [StateFlow] through
 * [transform]. Lets [SyncActivityAggregator] expose a `StateFlow` whose `.value`
 * reads straight off the source without owning a `CoroutineScope` to host a
 * `stateIn`. `replayCache`/`value` are computed on demand; `collect` delegates
 * to the mapped upstream `Flow`.
 */
@OptIn(kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi::class)
private class MappedStateFlow<T, R>(
    private val source: StateFlow<T>,
    private val transform: (T) -> R,
) : StateFlow<R> {

    override val value: R get() = transform(source.value)

    override val replayCache: List<R> get() = listOf(value)

    private val upstream = source.map(transform)

    override suspend fun collect(collector: FlowCollector<R>): Nothing {
        upstream.collect(collector)
        error("StateFlow collection never completes")
    }
}

// Status helpers used by the projection (kept here so the enum bridge is local).
internal val UploadActivityStatus.asTransferStatus: SyncTransferStatus
    get() = when (this) {
        UploadActivityStatus.Queued -> SyncTransferStatus.Queued
        UploadActivityStatus.Uploading -> SyncTransferStatus.Uploading
        UploadActivityStatus.Failed -> SyncTransferStatus.Failed
    }
