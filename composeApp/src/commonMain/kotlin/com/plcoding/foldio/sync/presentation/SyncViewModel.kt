package com.plcoding.foldio.sync.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.sync.domain.SyncPreferences
import com.plcoding.foldio.sync.domain.SyncRepository
import com.plcoding.foldio.sync.domain.SyncStatus
import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler
import com.plcoding.foldio.upload.domain.UploadProgressObserver
import com.plcoding.foldio.upload.domain.UploadTerminalEvent
import com.plcoding.foldio.upload.domain.UploadRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.sync_retry_enqueue_failed

/**
 * ViewModel for the Sync tab (W5a-1 shell + W5a-2 active-transfers feed).
 *
 * Scope contract (AC-W5a-1-003): this VM does NOT own the SSE lifecycle. The
 * connection is opened by the long-lived `SyncEventDispatcher` (a Koin
 * `single` started at app launch), so subscribing to [SyncRepository.status]
 * here is a pure read — it never opens or closes the socket. The VM:
 *  - mirrors `status` + `syncWifiOnly` into [SyncState] for the header/banners,
 *  - tracks whether at least one [SyncStatus.SYNCED] has been seen (to pick
 *    the empty-state copy — AC-W5a-1-011/012),
 *  - owns the selected scope chip (AC-W5a-1-009),
 *  - forwards the Retry action to [SyncRepository.retry] (AC-006-105),
 *  - feeds [SyncActivityAggregator] from this device's upload signals only and
 *    mirrors its aggregate into [SyncState] (W5a-2): running progress
 *    (`observeRunning()` → `onLocalProgress`) and terminal events
 *    (`observe()` → `onLocalTerminal`). In-flight progress is a LOCAL concern
 *    (see ADR-016 + DEV-W5a-2-003): other devices' in-flight uploads are NOT
 *    surfaced here — they appear only once committed (the existing Wave-3
 *    `ItemCreated` → file-list refresh) or via the conflict surface. The SSE
 *    `SyncEvent.UploadProgress` mirror is intentionally not consumed.
 *
 * Observation bootstraps on the FIRST collection of [state] via the `.onStart{}`
 * operator (AC-W5a-1-004), guarded by [hasLoadedInitialData]. The
 * `SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS)` grace window keeps
 * the single collector set alive across short configuration changes (REL-001);
 * the flag prevents a SECOND set from being launched on >5s re-entry (the
 * collectors are rooted in `viewModelScope`, not in the `stateIn` upstream, so
 * they outlive the upstream's cancellation — re-running `.onStart{}` unguarded
 * would accumulate duplicate collectors per re-entry, ERR-W5a-002). The
 * `initialValue` is seeded from the hot status StateFlow's current value so the
 * header is correct on the very first frame (ERR-W5a-004).
 *
 * The [aggregator] is a DI `single` (not owned here): the Sync screen is
 * recreated on tab re-entry but the transfer feed must keep accruing across
 * those recreations, and a fast upload may complete while the screen is gone
 * (REL-004). The VM merely feeds it and mirrors its [SyncActivityState] into
 * [SyncState].
 *
 * SEC-001/002: the VM reads only `uploadId`, `displayName`, and `fraction` —
 * never file content, keys, or `PendingUploadEntity` plumbing fields, and
 * never logs them.
 */
class SyncViewModel(
    private val syncRepository: SyncRepository,
    private val syncPreferences: SyncPreferences,
    private val uploadProgressObserver: UploadProgressObserver,
    private val aggregator: SyncActivityAggregator,
    private val uploadScheduler: BackgroundUploadScheduler,
    private val uploadRepository: UploadRepository,
    private val fileRepository: FileRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(
        SyncState(status = syncRepository.status.value),
    )

    /**
     * In-VM cache mapping a `parentId` → its resolved folder display name
     * (sync-rows-spec §0 — the first metadata segment is the FOLDER name). Filled
     * lazily by [resolveFolderNames] via `FileRepository.getItem`; read by
     * [withResolvedFolders] when projecting the aggregator state into [SyncState].
     * A plain mutable map guarded by the single-threaded `viewModelScope` Main
     * dispatcher (all reads/writes happen inside Main-confined flow collectors and
     * launches) — no `null` value is ever cached, so a miss always re-attempts.
     */
    private val folderNameCache = mutableMapOf<String, String>()

    /**
     * parentIds with an in-flight [resolveFolderNames] request, so a burst of
     * progress emissions for the same folder doesn't fan out duplicate lookups.
     */
    private val resolvingParentIds = mutableSetOf<String>()

    /**
     * Guards against launching a SECOND pair of collectors on screen re-entry.
     * The `observeStatus()`/`observeWifiOnly()` collectors are rooted in
     * `viewModelScope` (via `.launchIn`), NOT in the `stateIn` upstream — so
     * when `WhileSubscribed(5s)` cancels the upstream after the screen leaves
     * for >5s, the collectors survive. Without this flag the next subscription
     * would run `.onStart {}` again and launch a duplicate pair, accumulating
     * one extra pair per re-entry. The flag makes the bootstrap one-shot for
     * the VM's lifetime (a single collector pair, kept alive by viewModelScope).
     */
    private var hasLoadedInitialData = false

    val state: StateFlow<SyncState> = _state
        .onStart {
            if (!hasLoadedInitialData) {
                observeStatus()
                observeWifiOnly()
                observeLocalTransfers()
                observeAggregate()
                hasLoadedInitialData = true
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS),
            initialValue = _state.value,
        )

    private val eventChannel = Channel<SyncEvent>()
    val events = eventChannel.receiveAsFlow()

    fun onAction(action: SyncAction) {
        when (action) {
            SyncAction.OnRetryClick -> syncRepository.retry()
            is SyncAction.OnChipSelected -> {
                _state.update { it.copy(selectedChip = action.chip) }
            }
            is SyncAction.OnCancelTransfer -> cancelTransfer(action.uploadId)
            is SyncAction.OnRetryFailed -> retryFailed(listOf(action.uploadId))
            is SyncAction.OnClearFailed -> aggregator.clear(action.uploadId)
            SyncAction.OnRetryAllFailed ->
                retryFailed(_state.value.failed.map { it.uploadId })
            SyncAction.OnClearAllFailed -> aggregator.clearAll()
        }
    }

    /**
     * Re-enqueue the given failed [uploadIds] via [BackgroundUploadScheduler]
     * (AC-W5a-3-014/018). The aggregator row is dropped ONLY AFTER the enqueue
     * succeeds (WARN-2): on failure the row is KEPT so the user can retry again,
     * and a one-time [SyncEvent.ShowError] is emitted so the failure is visible
     * (REL-W5a-3-004) rather than silently swallowed.
     *
     * The master key is NOT touched here — the Worker reads it independently via
     * `WorkerMasterKeyProvider` (ADR-011 / SEC-W5a-3-003). Per-id failures do not
     * abort the loop (AC-W5a-3-016); `CancellationException` is rethrown so VM
     * teardown cancels in-flight retries cleanly (ERR-W5a-3-008). For "Retry all"
     * a single aggregate error is surfaced if at least one enqueue failed (one
     * snackbar, not one per failing row). The removal is optimistic: the Worker
     * repopulates a fresh Transferring row via `observeRunning()` once it starts
     * (AC-W5a-3-019).
     */
    private fun retryFailed(uploadIds: List<String>) {
        if (uploadIds.isEmpty()) return
        viewModelScope.launch {
            var anyFailed = false
            for (uploadId in uploadIds) {
                try {
                    uploadScheduler.enqueueUpload(uploadId)
                    // Only drop the row once the enqueue actually succeeded.
                    aggregator.retry(uploadId)
                } catch (e: Throwable) {
                    coroutineContext.ensureActive()
                    // Keep the row (do NOT call aggregator.retry) so the user can
                    // retry again; flag for the aggregate error below.
                    anyFailed = true
                }
            }
            if (anyFailed) {
                eventChannel.send(
                    SyncEvent.ShowError(
                        UiText.Resource(Res.string.sync_retry_enqueue_failed),
                    ),
                )
            }
        }
    }

    /**
     * Cancel the in-flight upload for [uploadId] (the row's × affordance). The
     * aggregator row is removed OPTIMISTICALLY first so the row disappears the
     * instant the user taps — the actual abort (`UploadRepository.cancel` →
     * server cancel + local cleanup) runs in [viewModelScope] and is best-effort.
     * `cancelTransfer` only evicts non-terminal rows, so a tap that races a
     * just-completed upload is a safe no-op on the view side. We do not surface a
     * snackbar on cancel failure: the upload either already terminated (nothing to
     * cancel) or the next Worker tick reconciles — a failed cancel is not an
     * actionable user error here. `CancellationException` propagates so VM
     * teardown cancels cleanly.
     */
    private fun cancelTransfer(uploadId: String) {
        aggregator.cancelTransfer(uploadId)
        viewModelScope.launch {
            uploadRepository.cancel(uploadId)
        }
    }

    /**
     * Project the [aggregator]'s [SyncActivityState] into [SyncState], stamping
     * each row's resolved [SyncTransferRow.folderName] / [SyncFailedRow.folderName]
     * from [folderNameCache] (sync-rows-spec §0). Rows whose `parentId` is not yet
     * cached render with no folder segment until [resolveFolderNames] fills it on a
     * later emission — the row is shown IMMEDIATELY, never blocked on the lookup.
     */
    private fun SyncActivityState.withResolvedFolders(): Pair<List<SyncTransferRow>, List<SyncFailedRow>> {
        val resolvedTransfers = transfers.map { row ->
            val name = row.parentId?.let { folderNameCache[it] }
            if (name != null) row.copy(folderName = name) else row
        }
        val resolvedFailed = failed.map { row ->
            val name = row.parentId?.let { folderNameCache[it] }
            if (name != null) row.copy(folderName = name) else row
        }
        return resolvedTransfers to resolvedFailed
    }

    /**
     * Resolve the folder name for every still-unresolved `parentId` in
     * [parentIds] via `FileRepository.getCachedItem` — a ROOM-ONLY lookup that
     * never hits the network (the parent folder is already in the local cache
     * because the user navigated into it to start the upload). A network-first
     * `getItem` would fire a round-trip per label during an active upload, which
     * is wrong (slow, and fails offline while the upload itself is local). A
     * cache miss (`null`) is left unresolved — the row simply keeps showing no
     * folder segment rather than a broken one. De-duped via [resolvingParentIds]
     * so a burst of progress samples for one folder triggers a single lookup.
     * Confined to [viewModelScope]'s Main dispatcher, so the cache/set mutations
     * need no extra synchronisation.
     */
    private fun resolveFolderNames(parentIds: Set<String>) {
        val pending = parentIds.filter {
            it !in folderNameCache && it !in resolvingParentIds
        }
        if (pending.isEmpty()) return
        resolvingParentIds += pending
        viewModelScope.launch {
            for (parentId in pending) {
                fileRepository.getCachedItem(parentId)?.let { item ->
                    folderNameCache[parentId] = item.name
                }
                resolvingParentIds -= parentId
            }
            // Re-project so rows for the now-resolved folders pick up their name.
            republishWithResolvedFolders()
        }
    }

    /** Re-stamp folder names onto the current rows (after a resolution lands). */
    private fun republishWithResolvedFolders() {
        val (transfers, failed) = aggregator.state.value.withResolvedFolders()
        _state.update { it.copy(transfers = transfers, failed = failed) }
    }

    /**
     * Mirrors `SyncRepository.status` into [SyncState] and latches
     * [SyncState.hasSyncedAtLeastOnce] on the first [SyncStatus.SYNCED] (so the
     * empty body switches from "No syncs yet" to "Everything is up to date").
     */
    private fun observeStatus(): Job =
        syncRepository.status
            .onEach { status ->
                _state.update {
                    it.copy(
                        status = status,
                        hasSyncedAtLeastOnce =
                            it.hasSyncedAtLeastOnce || status == SyncStatus.SYNCED,
                    )
                }
            }
            .launchIn(viewModelScope)

    /** Mirrors the Wi-Fi-only preference into [SyncState] (AC-006-103). */
    private fun observeWifiOnly(): Job =
        syncPreferences.syncWifiOnly
            .onEach { wifiOnly ->
                _state.update { it.copy(wifiOnly = wifiOnly) }
            }
            .launchIn(viewModelScope)

    /**
     * Feeds this device's Worker / BGTask signals into the [aggregator]
     * (AC-W5a-2-004/007/008). `observeRunning()` drives the live fraction;
     * `observe()` drives the terminal transitions. If `observeRunning()` errors
     * the section is simply absent — the empty body still renders (REL-002), so
     * the collector swallows upstream failures rather than crashing the screen.
     */
    private fun observeLocalTransfers(): Job {
        uploadProgressObserver.observe()
            .catch { /* REL-002 — terminal feed failure must not blank the screen. */ }
            .onEach { event ->
                aggregator.onLocalTerminal(event)
                // BUG-2: the aggregator's Done-linger eviction is LAZY (runs on
                // the next mutation). When this is the LAST upload to complete and
                // no further events arrive, the 100% row would linger forever.
                // Schedule a one-shot prune just past the linger window so the row
                // evicts on a quiescent feed. (Failed terminals are unaffected —
                // pruneExpired only evicts expired Done rows.)
                if (event is UploadTerminalEvent.Completed) {
                    viewModelScope.launch {
                        delay(SyncActivityAggregator.DONE_LINGER_MS + PRUNE_GRACE_MS)
                        aggregator.pruneExpired()
                    }
                }
            }
            .launchIn(viewModelScope)
        return uploadProgressObserver.observeRunning()
            .catch { /* REL-002 — running feed failure must not blank the screen. */ }
            .onEach { progress -> aggregator.onLocalProgress(progress) }
            .launchIn(viewModelScope)
    }

    /**
     * Mirrors the [aggregator]'s [SyncActivityState] into [SyncState] (the
     * transfer rows + the derived counts that drive the chip badge and footer
     * pill). Kept as a one-way projection so the aggregate fraction can never
     * drift from the row map (PERF-003).
     */
    private fun observeAggregate(): Job =
        aggregator.state
            .onEach { activity ->
                // Stamp already-cached folder names onto the rows; rows whose
                // parentId isn't cached yet render with no folder segment until
                // resolveFolderNames fills it (the row is never blocked on the
                // lookup — sync-rows-spec §0).
                val (transfers, failed) = activity.withResolvedFolders()
                _state.update {
                    it.copy(
                        transfers = transfers,
                        failed = failed,
                        transferringCount = activity.activeCount,
                        transfersDoneCount = activity.doneCount,
                        transfersFailedCount = activity.failedCount,
                        transfersTotalCount = activity.totalCount,
                        transfersAggregateFraction = activity.aggregateFraction,
                    )
                }
                // Fire-and-forget resolution for any parentId we haven't resolved
                // yet (across both sections). De-duped inside resolveFolderNames.
                val unresolvedParents = buildSet {
                    activity.transfers.forEach { it.parentId?.let(::add) }
                    activity.failed.forEach { it.parentId?.let(::add) }
                }
                if (unresolvedParents.isNotEmpty()) {
                    resolveFolderNames(unresolvedParents)
                }
            }
            .launchIn(viewModelScope)

    companion object {
        const val SUBSCRIPTION_TIMEOUT_MS = 5_000L

        /** Buffer past the aggregator's Done-linger before the scheduled prune fires. */
        const val PRUNE_GRACE_MS = 150L
    }
}
