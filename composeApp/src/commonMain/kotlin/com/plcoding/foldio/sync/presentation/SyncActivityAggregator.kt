package com.plcoding.foldio.sync.presentation

import com.plcoding.foldio.upload.data.UploadRunningProgress
import com.plcoding.foldio.upload.data.UploadTerminalEvent
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * W5a-2 plain-Kotlin state machine that folds THIS device's upload progress —
 * Worker / BGTask running progress ([onLocalProgress]) and terminal events
 * ([onLocalTerminal]) — into a single [SyncActivityState] [StateFlow] for the
 * Sync tab "Transferring" section.
 *
 * In-flight progress is a LOCAL concern (ADR-016 + DEV-W5a-2-003): other
 * devices' in-flight uploads are intentionally NOT surfaced. The originating
 * device owns the upload's lifecycle (retry survives app-kill); a peer device
 * can't act on it, so the SSE `UPLOAD_PROGRESS` mirror is not consumed.
 * Other-device uploads appear here only once committed — via the existing
 * Wave-3 `ItemCreated` → file-list refresh — or via the conflict surface.
 *
 * Lives in `commonMain` with NO Compose imports (mirrors
 * `filemanagement/presentation/browser/BatchUploadAggregator`) so the same
 * aggregation rules apply on Android and iOS. The ViewModel owns one shared
 * instance (a DI `single` — the Sync screen is recreated on tab re-entry but
 * the feed must keep accruing) and feeds it from `viewModelScope` collectors.
 *
 * ## Contract
 *
 *  - **Monotonic progress (AC-W5a-2-006):** a lower fraction arriving after a
 *    higher one is clamped to the previously-seen max so the bar never moves
 *    backwards.
 *
 *  - **Ordering (AC-W5a-2-014):** [SyncActivityState.transfers] is ordered by
 *    first-seen time. The backing map is rebuilt in that order on every
 *    mutation.
 *
 *  - **Terminal handling:** [onLocalTerminal] `Completed` marks the row `Done`
 *    (it lingers [DONE_LINGER_MS] then evicts so the user sees the 100% tick),
 *    `Failed` marks it `Failed` and it is evicted immediately — the failed
 *    list is W5a-3's surface (AC-W5a-2-007/008).
 *
 * Eviction is LAZY: the [DONE_LINGER_MS] prune runs on every mutation against
 * the injected [clock], so no background ticker is needed (deterministic +
 * unit-testable). Removing a row NEVER touches the DAO / upload pipeline
 * (DUR-001) — this is a pure view-model-side projection.
 */
@OptIn(ExperimentalTime::class)
class SyncActivityAggregator(
    private val clock: Clock = Clock.System,
) {

    /**
     * Single source of truth. The entries map and the published
     * [SyncActivityState] are folded into ONE [MutableStateFlow] value so every
     * mutation is an atomic [update] CAS — there is NO side-channel mutable map
     * accessed off the StateFlow's internal lock. This mirrors
     * `BatchUploadAggregator`, which likewise never carries a separate mutable
     * map: both feed callbacks ([onLocalProgress] / [onLocalTerminal]) are
     * `launchIn(viewModelScope)` coroutines on a shared DI `single`, so a CAS
     * loop — not "happens to run on Main" — is what makes concurrent mutation
     * correct.
     */
    private val _internal = MutableStateFlow(Internal.Empty)

    /**
     * Public projection consumed by `SyncViewModel.observeAggregate()` (as a
     * `Flow` via `onEach`) and by tests (via `.value`). Derived from the
     * internal holder so the entry-map plumbing never leaks into UI state.
     * Implemented as a scope-free [StateFlow] mapping (no `stateIn` — the
     * aggregator owns no [kotlinx.coroutines.CoroutineScope]): `value` reads
     * straight off [_internal] and collection delegates to the mapped upstream.
     */
    val state: StateFlow<SyncActivityState> = MappedStateFlow(_internal) { it.activityState }

    /**
     * Internal bookkeeping holder: the entries map (per uploadId) plus the
     * already-derived [activityState]. Both are recomputed together inside each
     * [update] lambda so they can never drift.
     */
    private data class Internal(
        val entries: LinkedHashMap<String, Entry>,
        val activityState: SyncActivityState,
    ) {
        companion object {
            val Empty = Internal(LinkedHashMap(), SyncActivityState.Empty)
        }
    }

    /**
     * Internal bookkeeping per uploadId: the public row plus the timestamps
     * used for ordering ([firstSeenMillis]) and Done-linger eviction
     * ([terminalAtMillis]). Kept out of [SyncTransferRow] so the UI state
     * stays free of plumbing the renderer never reads.
     */
    private data class Entry(
        val row: SyncTransferRow,
        val firstSeenMillis: Long,
        val terminalAtMillis: Long?,
    )

    /** A chunk-progress sample from this device's Worker / BGTask. */
    fun onLocalProgress(progress: UploadRunningProgress) {
        _internal.update { current ->
            val now = clock.now().toEpochMilliseconds()
            val copy = LinkedHashMap(current.entries)
            val existing = copy[progress.uploadId]
            // A prior terminal row is sticky — late progress after Done/Failed is
            // ignored (the Worker should not emit it, but defensive is cheap).
            if (existing != null && existing.row.status.isTerminal) {
                return@update publish(copy, now)
            }
            val clampedFraction = progress.fraction
                .coerceIn(0f, 1f)
                .coerceAtLeast(existing?.row.localFraction)
            val row = SyncTransferRow(
                uploadId = progress.uploadId,
                displayName = progress.displayName,
                progressFraction = clampedFraction,
                status = SyncTransferStatus.Uploading,
            )
            copy[progress.uploadId] = Entry(
                row = row,
                // Preserve first-seen if the row already existed so it keeps its
                // place in the queue rather than jumping to the end.
                firstSeenMillis = existing?.firstSeenMillis ?: now,
                terminalAtMillis = null,
            )
            publish(copy, now)
        }
    }

    /** Terminal event from this device's Worker / BGTask. */
    fun onLocalTerminal(event: UploadTerminalEvent) {
        _internal.update { current ->
            val now = clock.now().toEpochMilliseconds()
            val copy = LinkedHashMap(current.entries)
            val existing = copy[event.uploadId]
            when (event) {
                is UploadTerminalEvent.Completed -> {
                    val base = existing ?: seedEntry(
                        uploadId = event.uploadId,
                        displayName = event.displayName,
                        now = now,
                    )
                    copy[event.uploadId] = base.copy(
                        row = base.row.copy(
                            displayName = event.displayName,
                            progressFraction = 1f,
                            status = SyncTransferStatus.Done,
                        ),
                        terminalAtMillis = now,
                    )
                }
                // Failed rows are W5a-3's surface — evict here so they don't linger
                // in the Transferring section (AC-W5a-2-008).
                is UploadTerminalEvent.Failed -> copy.remove(event.uploadId)
            }
            publish(copy, now)
        }
    }

    private fun seedEntry(
        uploadId: String,
        displayName: String,
        now: Long,
    ): Entry = Entry(
        row = SyncTransferRow(
            uploadId = uploadId,
            displayName = displayName,
            progressFraction = 0f,
            status = SyncTransferStatus.Queued,
        ),
        firstSeenMillis = now,
        terminalAtMillis = null,
    )

    /**
     * Pure projection: prune expired rows from [working] then return a fresh
     * [Internal] carrying the surviving (re-ordered) entry map plus its derived
     * [SyncActivityState]. Called from inside every [update] lambda so the
     * entries map and the published state are recomputed together and can never
     * drift. Mutates the passed-in [working] copy in place — that copy is always
     * a fresh `LinkedHashMap` snapshot made inside the CAS lambda, never the
     * live value.
     *
     * Pruning is lazy (driven by [now]) so the aggregator owns no timer:
     *  - `Done` rows older than [DONE_LINGER_MS] evict (the 100% tick has been
     *    shown). Local rows otherwise end on a clean Worker terminal event.
     */
    private fun publish(working: LinkedHashMap<String, Entry>, now: Long): Internal {
        val iterator = working.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next().value
            val row = entry.row
            val expiredDone = row.status == SyncTransferStatus.Done &&
                entry.terminalAtMillis != null &&
                now - entry.terminalAtMillis >= DONE_LINGER_MS
            if (expiredDone) {
                iterator.remove()
            }
        }

        // Rebuild ordered by first-seen time (insertion order for the UI list).
        val ordered = working.values.sortedBy { it.firstSeenMillis }
        val orderedEntries = LinkedHashMap<String, Entry>(ordered.size)
        val rows = LinkedHashMap<String, SyncTransferRow>(ordered.size)
        for (entry in ordered) {
            orderedEntries[entry.row.uploadId] = entry
            rows[entry.row.uploadId] = entry.row
        }
        return Internal(
            entries = orderedEntries,
            activityState = SyncActivityState.fromRows(rows),
        )
    }

    private companion object {
        /** How long a completed row stays visible so the 100% tick registers. */
        const val DONE_LINGER_MS = 2_000L
    }
}

/** A row's status is terminal once it can no longer advance. */
private val SyncTransferStatus.isTerminal: Boolean
    get() = this == SyncTransferStatus.Done || this == SyncTransferStatus.Failed

/** Previously-seen fraction for monotonic clamping; `0f` when there is no row. */
private val SyncTransferRow?.localFraction: Float
    get() = this?.progressFraction ?: 0f

/**
 * Scope-free read-only [StateFlow] that projects a source [StateFlow] through
 * [transform]. Used so [SyncActivityAggregator] can fold its bookkeeping into a
 * single internal [MutableStateFlow] (the WARN-001 CAS fix) while still exposing
 * a `StateFlow<SyncActivityState>` whose `.value` reads straight off the source
 * — without owning a `CoroutineScope` to host a `stateIn`. `replayCache`/`value`
 * are computed on demand; `collect` delegates to the mapped upstream `Flow`.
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
