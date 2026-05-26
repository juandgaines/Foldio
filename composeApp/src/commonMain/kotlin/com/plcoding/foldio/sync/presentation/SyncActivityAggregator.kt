package com.plcoding.foldio.sync.presentation

import com.plcoding.foldio.upload.domain.UploadRunningProgress
import com.plcoding.foldio.upload.domain.UploadTerminalEvent
import com.plcoding.foldio.upload.domain.UploadError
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
 *    `Failed` marks it `Failed` and RETAINS it (W5a-3): failed rows are split
 *    out of [SyncActivityState.transfers] (status filter) into
 *    [SyncActivityState.failed] and persist until the user retries
 *    ([retry]/[retryAll]) or clears them ([clear]/[clearAll]) —
 *    AC-W5a-3-001 (AC-W5a-2-008 preserved: they never appear in Transferring).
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
        /**
         * The mapped [UploadError] for a `Failed` row (W5a-3). `null` on
         * non-failed rows and on failures whose terminal event carried no
         * error — the UI maps `null` to a generic "Upload failed" string
         * (AC-W5a-3-003). Carried on the entry (not [SyncTransferRow]) so the
         * Transferring row model stays free of error plumbing.
         */
        val error: UploadError? = null,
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
                // W5a sync-row-v2: thread the metadata fields through for the
                // "{folder} · {size} · {percent}" line. Both are nullable on the
                // producer; if a later emission drops them, keep the last known
                // non-null value so the row's metadata doesn't flicker.
                sizeBytes = progress.sizeBytes ?: existing?.row?.sizeBytes,
                parentId = progress.parentId ?: existing?.row?.parentId,
                // folderName is left null here — SyncViewModel owns the
                // parentId→name cache and merges the resolved name into the row
                // when it projects the aggregator state into SyncState (it can't
                // be resolved synchronously inside this pure state machine).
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
                // W5a-3: Failed rows are RETAINED (not evicted) — they are the
                // Failed section's surface and persist until the user retries or
                // clears them (AC-W5a-3-001). They are split out of the
                // Transferring list by SyncActivityState.transfers (status filter)
                // so they never linger in the Transferring section
                // (AC-W5a-2-008 preserved). A second terminal failure for the
                // same id replaces the existing entry (keyed on uploadId — no
                // duplicate row; ERR-W5a-3-002 / AC-W5a-3-020).
                is UploadTerminalEvent.Failed -> {
                    val base = existing ?: seedEntry(
                        uploadId = event.uploadId,
                        displayName = event.displayName,
                        now = now,
                    )
                    copy[event.uploadId] = base.copy(
                        row = base.row.copy(
                            displayName = event.displayName,
                            status = SyncTransferStatus.Failed,
                        ),
                        terminalAtMillis = now,
                        error = event.error,
                    )
                }
            }
            publish(copy, now)
        }
    }

    /**
     * W5a-3 — optimistically remove the failed row for [uploadId] after a retry
     * is dispatched. The Worker re-enqueue (driven by the ViewModel) repopulates
     * a fresh Transferring row via `observeRunning()` once it starts; until then
     * the row simply disappears from the Failed section. A no-op if [uploadId]
     * is not a currently-failed row. Removing a row NEVER touches the DAO / upload
     * pipeline (DUR-W5a-3-001/002) — pure view-side projection.
     */
    fun retry(uploadId: String) = removeFailed(setOf(uploadId))

    /** W5a-3 — optimistically remove every failed row (Retry all). */
    fun retryAll() = removeFailed(failedUploadIds())

    /**
     * W5a sync-row-v2 — optimistically remove the ACTIVE transfer row for
     * [uploadId] after the user taps the row's × cancel. Mirrors [retry]'s
     * optimistic removal but the inverse status guard: only `Queued`/`Uploading`
     * rows are removable here, so a stray cancel can never evict a `Done` (about
     * to evict on its own) or `Failed` row (owned by the Failed section's
     * retry/clear). The actual upload abort is driven by the ViewModel
     * (`UploadRepository.cancel`); this is the pure view-side removal. A no-op if
     * [uploadId] is not a currently-active row. Removing a row NEVER touches the
     * DAO / upload pipeline (DUR-001) — pure projection.
     */
    fun cancelTransfer(uploadId: String) {
        _internal.update { current ->
            val now = clock.now().toEpochMilliseconds()
            val copy = LinkedHashMap(current.entries)
            val status = copy[uploadId]?.row?.status
            if (status == SyncTransferStatus.Queued || status == SyncTransferStatus.Uploading) {
                copy.remove(uploadId)
            }
            publish(copy, now)
        }
    }

    /** W5a-3 — per-row clear (×): drop one failed row from the view only. */
    fun clear(uploadId: String) = removeFailed(setOf(uploadId))

    /** W5a-3 — Clear all: drop every failed row from the view only. */
    fun clearAll() = removeFailed(failedUploadIds())

    /**
     * BUG-2 — force the lazy [DONE_LINGER_MS] prune to run NOW. Eviction is
     * otherwise lazy (re-evaluated only on the next mutation), so when the LAST
     * upload completes and no further events arrive, its `Done` row would linger
     * at 100% forever. The ViewModel schedules a call ~[DONE_LINGER_MS] after a
     * terminal `Completed` so the row evicts even on a quiescent feed. No-op when
     * nothing is expired.
     */
    fun pruneExpired() {
        _internal.update { current ->
            publish(LinkedHashMap(current.entries), clock.now().toEpochMilliseconds())
        }
    }

    private fun failedUploadIds(): Set<String> =
        _internal.value.entries.values
            .filter { it.row.status == SyncTransferStatus.Failed }
            .map { it.row.uploadId }
            .toSet()

    /**
     * Remove the given failed [uploadIds] from the entry map. Only `Failed` rows
     * are removable here — a request for a non-failed id is silently ignored so
     * a stray retry/clear can never evict an active Transferring row.
     */
    private fun removeFailed(uploadIds: Set<String>) {
        if (uploadIds.isEmpty()) return
        _internal.update { current ->
            val now = clock.now().toEpochMilliseconds()
            val copy = LinkedHashMap(current.entries)
            for (id in uploadIds) {
                if (copy[id]?.row?.status == SyncTransferStatus.Failed) {
                    copy.remove(id)
                }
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
        val errors = LinkedHashMap<String, UploadError?>(ordered.size)
        val failedAt = LinkedHashMap<String, Long>(ordered.size)
        for (entry in ordered) {
            orderedEntries[entry.row.uploadId] = entry
            rows[entry.row.uploadId] = entry.row
            errors[entry.row.uploadId] = entry.error
            // For Failed rows, terminalAtMillis is the failure time — feed it
            // through so SyncActivityState can order the Failed list oldest-first
            // (WARN-1). A second failure restamps terminalAtMillis (Failed branch
            // sets it to `now`), so the row re-sorts to the end.
            if (entry.row.status == SyncTransferStatus.Failed) {
                failedAt[entry.row.uploadId] = entry.terminalAtMillis ?: 0L
            }
        }
        return Internal(
            entries = orderedEntries,
            activityState = SyncActivityState.fromRows(rows, errors, failedAt),
        )
    }

    companion object {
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
