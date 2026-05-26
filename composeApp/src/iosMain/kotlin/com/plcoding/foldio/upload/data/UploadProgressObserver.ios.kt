package com.plcoding.foldio.upload.data

import com.plcoding.foldio.upload.domain.UploadTerminalEvent

import com.plcoding.foldio.upload.domain.UploadRunningProgress

import com.plcoding.foldio.upload.domain.UploadProgressSource

import kotlinx.coroutines.flow.Flow

/**
 * iOS [UploadProgressSource]. Reads terminal-state events from
 * [IosUploadTerminalEventBus] — the in-process bus that
 * [UploadBGTaskHandler] writes to after each pending upload settles
 * during a background-task drain.
 *
 * Previously a `[FUTURE-PHASE] STUB` returning `emptyFlow()`; the iOS 26
 * minSdk bump (PR #105 follow-up; see ADR-013 §Cons + PR comment
 * 3281326529) unlocked `BGContinuedProcessingTask`'s richer task model,
 * which prompted finishing the foreground-observer wiring too. Same
 * source-of-truth shape as the Android `WorkManagerUploadProgressSource`
 * — emit one `UploadTerminalEvent` per upload that reaches a terminal
 * state, dedup is the bus's responsibility.
 *
 * Note: unlike Android's WorkManager flow, the iOS bus has no "sticky
 * historical state" — if the BGTask completes while the foreground
 * observer isn't subscribed, the event is dropped. That matches the
 * Android first-emission-flush fix's net behavior (the user sees the
 * file via SSE refresh on next browse; the snackbar is informational
 * not actionable).
 */
internal class IosUploadProgressSource : UploadProgressSource {
    override fun observe(): Flow<UploadTerminalEvent> = IosUploadTerminalEventBus.events

    /**
     * R5.2d — running progress samples published by [UploadBGTaskHandler]
     * via [IosUploadRunningProgressBus]. Same `replay = 0` contract as
     * the terminal bus: if the BGTask publishes while no foreground
     * observer is subscribed, the sample drops (the next sample will
     * supersede; the aggregator clamps to monotonic fractions).
     */
    override fun observeRunning(): Flow<UploadRunningProgress> =
        IosUploadRunningProgressBus.samples

    /**
     * [FUTURE-PHASE] STUB — not for end-user use. W5a (ADR-017) interface
     * contract placeholder; the real iOS implementation (over the shared
     * `pending_uploads` rows + the single-active BGTask state, with
     * `lastErrorCode` persisted by `UploadBGTaskHandler` on failure) is owned
     * by ios-dev. Returns an empty list so the durable Sync feed shows nothing
     * until that lands; commonMain + tests compile against the interface now.
     */
    override fun observeActivity(): Flow<List<UploadActivity>> =
        kotlinx.coroutines.flow.flowOf(emptyList())
}
