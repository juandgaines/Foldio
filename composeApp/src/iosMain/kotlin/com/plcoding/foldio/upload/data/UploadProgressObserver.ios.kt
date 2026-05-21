package com.plcoding.foldio.upload.data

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
}
