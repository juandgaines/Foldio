package com.plcoding.foldio.filemanagement.presentation.browser

import com.plcoding.foldio.upload.domain.UploadProgressSource

import com.plcoding.foldio.upload.domain.UploadTerminalEvent
import com.plcoding.foldio.upload.domain.UploadError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/**
 * R5.2d aggregator that turns per-Worker progress + terminal events into a
 * single [BatchUploadState] [StateFlow] for `BatchUploadProgressSheet`.
 *
 * Lives in commonMain so the same aggregation rules apply on Android
 * (`WorkManagerUploadProgressSource`) and iOS (`IosUploadTerminalEventBus`).
 * The ViewModel owns one instance per browser screen; the per-platform
 * progress sources feed into it via [onProgress] / [onTerminal] / VM-side
 * `collect { }` blocks.
 *
 * ## Contract
 *
 *  - [startBatch] seeds N `Queued` rows in pick order. `isVisible` flips to
 *    `true` only when N > 1 — single-file batches keep the R5.2a snackbar
 *    path (AC-R5-2d-027).
 *  - [onProgress] moves a row from `Queued`/`Uploading` to `Uploading`
 *    with the new fraction. Idempotent for monotonic input; non-monotonic
 *    drops (a `0f` after a `0.5f`) are clamped to the previously-seen max
 *    so the progress bar never moves backwards in the UI.
 *  - [onTerminal] moves a row to `Done` or `Failed` based on
 *    [UploadTerminalEvent] variant. After a terminal event a row is
 *    sticky — subsequent progress updates for the same uploadId are
 *    ignored (the Worker should not be emitting them but defensive
 *    code is cheap).
 *  - [dismiss] flips `isVisible = false` WITHOUT mutating rows — the user
 *    tapping Dismiss must not cancel in-flight uploads (AC-R5-2d-028).
 *    Subsequent [onProgress] / [onTerminal] continue to update the
 *    underlying row map but the sheet remains hidden until the next
 *    [startBatch] call.
 *  - [markRowFailed] explicitly fails a row by uploadId — used by the VM
 *    when `uploadBatch` returns a partial list (i.e. the repository
 *    failed to enqueue source N; the VM has to surface that failure even
 *    though no Worker terminal event will ever arrive for the un-enqueued
 *    row).
 *
 * Counters ([BatchUploadState.doneCount] etc.) are derived from the row
 * map via [BatchUploadState.fromRows] — never mutated independently.
 */
class BatchUploadAggregator {

    private val _state = MutableStateFlow(BatchUploadState.Empty)
    val state: StateFlow<BatchUploadState> = _state

    /**
     * Buffer for terminal / progress events that arrive BEFORE the row was
     * seeded via [startBatch]. Happens routinely on multi-file batches with
     * fast Workers (small photos = 1 chunk = Worker completes in ~1-2s,
     * but `uploadBatch` serially encrypts + initiates each source before
     * the VM seeds the aggregator — so Workers 1..N-1 can finish before
     * `startBatch` runs). [startBatch] replays any pending event for each
     * seeded uploadId so the row doesn't get stuck on Queued forever.
     *
     * `LinkedHashMap` for LRU eviction. Bounded at [MAX_PENDING_EVENTS] so
     * a random stale terminal can't leak memory across long sessions.
     * Per-uploadId: only the LATEST event is kept (a Failed then Completed
     * for the same id is a contract violation; if it happened the latest
     * wins which matches the live-update semantics).
     */
    private val pendingEvents: LinkedHashMap<String, PendingEvent> = LinkedHashMap()

    /**
     * Seed [seeds] as `Queued` rows in iteration order. Replaces any
     * previous batch. `isVisible` becomes `true` only when there is more
     * than one row — single-file batches use the snackbar path.
     *
     * Replays any [pendingEvents] for seeded uploadIds so a Worker that
     * finished before this call (race possible because `uploadBatch`
     * enqueues Workers serially while the VM only seeds AFTER the whole
     * batch returns) lands its terminal / latest progress fraction on
     * the row instead of being silently dropped.
     */
    fun startBatch(seeds: List<BatchUploadSeed>) {
        val rows = linkedMapOf<String, UploadRowState>()
        for (seed in seeds) {
            val baseRow = UploadRowState(
                uploadId = seed.uploadId,
                displayName = seed.displayName,
                progressFraction = 0f,
                status = UploadRowStatus.Queued,
            )
            rows[seed.uploadId] = pendingEvents.remove(seed.uploadId)
                ?.applyTo(baseRow)
                ?: baseRow
        }
        // A new batch clears any prior persistent-pill dismissal.
        _state.value = BatchUploadState.fromRows(
            rows = rows,
            isVisible = rows.size > 1,
            userDismissed = false,
        )
    }

    /**
     * Opens a NEW batch with no rows yet — the sheet appears immediately
     * with an empty body, and rows are added incrementally as each source
     * enqueues via [addRow]. Visibility is driven by [expectedTotal] so the
     * sheet shows the moment the user picks a multi-file batch, NOT after
     * `uploadBatch` finishes serially encrypting + initiating all sources
     * (could take several seconds for 9 files; the user previously saw
     * "nothing happens" for that whole interval).
     */
    fun beginBatch(expectedTotal: Int) {
        // Don't clear pendingEvents — Workers enqueued in the prior
        // serial pass may still be racing the sheet seed. Those events
        // get applied in [addRow] when the row materialises.
        _state.value = BatchUploadState.fromRows(
            rows = linkedMapOf(),
            isVisible = expectedTotal > 1,
            // A new batch clears any prior persistent-pill dismissal.
            userDismissed = false,
        )
    }

    /**
     * Add a single row to the in-progress batch (companion to [beginBatch]).
     * Replays any buffered event for the uploadId so a Worker that finished
     * before this row materialised lands its terminal on the freshly-added
     * row instead of being silently dropped.
     */
    fun addRow(seed: BatchUploadSeed) {
        _state.update { current ->
            val baseRow = UploadRowState(
                uploadId = seed.uploadId,
                displayName = seed.displayName,
                progressFraction = 0f,
                status = UploadRowStatus.Queued,
            )
            val row = pendingEvents.remove(seed.uploadId)
                ?.applyTo(baseRow)
                ?: baseRow
            BatchUploadState.fromRows(
                rows = current.rows.toMutableMap().apply { put(seed.uploadId, row) },
                isVisible = current.isVisible,
                userDismissed = current.userDismissed,
            )
        }
    }

    /**
     * Per-chunk progress update for an active upload. Non-monotonic
     * fractions are clamped to the previously-seen max for that row.
     * If the row isn't seeded yet, the fraction is buffered and replayed
     * by [startBatch] (see [pendingEvents]).
     */
    fun onProgress(uploadId: String, fraction: Float) {
        _state.update { current ->
            val row = current.rows[uploadId]
            if (row == null) {
                bufferPending(uploadId, PendingEvent.Progress(fraction.coerceIn(0f, 1f)))
                return@update current
            }
            if (row.status == UploadRowStatus.Done || row.status == UploadRowStatus.Failed) {
                return@update current
            }
            val clamped = fraction.coerceIn(0f, 1f).coerceAtLeast(row.progressFraction)
            val newRow = row.copy(
                progressFraction = clamped,
                status = UploadRowStatus.Uploading,
            )
            BatchUploadState.fromRows(
                rows = current.rows.toMutableMap().apply { put(uploadId, newRow) },
                isVisible = current.isVisible,
                userDismissed = current.userDismissed,
            )
        }
    }

    /**
     * Terminal event from the Worker / BGTask. Updates the row to `Done`
     * or `Failed`. Subsequent progress updates for the same uploadId are
     * ignored.
     *
     * If the row isn't seeded yet — common race: small files complete in
     * 1-2s, but `uploadBatch` serially encrypts + initiates each source
     * before the VM seeds the aggregator. Workers 1..N-1 finish before
     * `startBatch` runs. The terminal is buffered and replayed by
     * `startBatch` so the row doesn't stay stuck on Queued forever.
     */
    fun onTerminal(event: UploadTerminalEvent) {
        _state.update { current ->
            val row = current.rows[event.uploadId]
            if (row == null) {
                bufferPending(event.uploadId, PendingEvent.Terminal(event))
                return@update current
            }
            val newRow = when (event) {
                is UploadTerminalEvent.Completed -> row.copy(
                    progressFraction = 1f,
                    status = UploadRowStatus.Done,
                )
                is UploadTerminalEvent.Failed -> row.copy(
                    status = UploadRowStatus.Failed,
                )
            }
            BatchUploadState.fromRows(
                rows = current.rows.toMutableMap().apply { put(event.uploadId, newRow) },
                isVisible = current.isVisible,
                userDismissed = current.userDismissed,
            )
        }
    }

    private fun bufferPending(uploadId: String, event: PendingEvent) {
        // Terminal supersedes Progress — once a Worker finishes the in-flight
        // fraction is moot. Progress only overwrites if no terminal is buffered.
        val existing = pendingEvents[uploadId]
        if (existing is PendingEvent.Terminal && event is PendingEvent.Progress) return
        pendingEvents.remove(uploadId)
        pendingEvents[uploadId] = event
        while (pendingEvents.size > MAX_PENDING_EVENTS) {
            val oldest = pendingEvents.entries.iterator().next().key
            pendingEvents.remove(oldest)
        }
    }

    /**
     * Mark a specific row as `Failed` without going through a Worker
     * terminal event — used when the repository failed to enqueue the
     * Worker for source N (so no `WorkInfo.State.FAILED` will ever fire
     * for it). [error] is preserved for diagnostics but not stored on the
     * row state today; the VM is expected to surface it via a separate
     * one-shot snackbar event.
     */
    @Suppress("UNUSED_PARAMETER")
    fun markRowFailed(uploadId: String, error: UploadError) {
        _state.update { current ->
            val row = current.rows[uploadId] ?: return@update current
            BatchUploadState.fromRows(
                rows = current.rows.toMutableMap().apply {
                    put(uploadId, row.copy(status = UploadRowStatus.Failed))
                },
                isVisible = current.isVisible,
                userDismissed = current.userDismissed,
            )
        }
    }

    /**
     * UI-only hide: flips `isVisible = false`. Does NOT cancel any
     * in-flight Worker (AC-R5-2d-028). Subsequent updates continue to
     * mutate the row map silently — the sheet just stays hidden.
     */
    fun dismiss() {
        // Sync-UI corrections: also latch userDismissed so the persistent ops
        // pill (which ignores isVisible and shows whenever rows exist) hides
        // until the next batch. Rows are NOT mutated (AC-R5-2d-028).
        _state.update { it.copy(isVisible = false, userDismissed = true) }
    }

    /**
     * UI-only re-open: flips `isVisible = true` if there are rows to
     * show. Called from the floating "pending uploads" chip in the
     * [GlobalBatchUploadSheetHost] so the user can re-surface a
     * previously-dismissed sheet without starting a new batch. No-op
     * when the row map is empty — dismissing an empty aggregator and
     * then tapping the chip would otherwise show a blank sheet.
     */
    fun show() {
        _state.update {
            if (it.rows.isEmpty()) it else it.copy(isVisible = true, userDismissed = false)
        }
    }

    private companion object {
        /**
         * Cap on buffered orphan events. 200 absorbs 4× the
         * `MAX_BATCH_FILES = 50` cap (4 sequential batches in flight) without
         * memory growth. Beyond that we LRU-evict the oldest.
         */
        const val MAX_PENDING_EVENTS = 200
    }
}

/**
 * Internal buffer entry for orphan events ([BatchUploadAggregator.onTerminal] /
 * [BatchUploadAggregator.onProgress] called before [BatchUploadAggregator.startBatch]
 * seeded a matching row). Replayed against the seed in `startBatch`.
 */
private sealed interface PendingEvent {

    data class Progress(val fraction: Float) : PendingEvent

    data class Terminal(val event: UploadTerminalEvent) : PendingEvent

    fun applyTo(base: UploadRowState): UploadRowState = when (this) {
        is Progress -> base.copy(
            progressFraction = fraction,
            status = UploadRowStatus.Uploading,
        )
        is Terminal -> when (val ev = event) {
            is UploadTerminalEvent.Completed -> base.copy(
                progressFraction = 1f,
                status = UploadRowStatus.Done,
            )
            is UploadTerminalEvent.Failed -> base.copy(
                status = UploadRowStatus.Failed,
            )
        }
    }
}

/**
 * Pick-time seed for [BatchUploadAggregator.startBatch]: the uploadId
 * returned by `uploadBatch` paired with the file's `displayName` (kept
 * separately so the aggregator doesn't have to re-query the DAO).
 */
data class BatchUploadSeed(
    val uploadId: String,
    val displayName: String,
)
