package com.plcoding.foldio.sync.presentation

import com.plcoding.foldio.core.presentation.util.UiText

/**
 * One-time events emitted by [SyncViewModel] (W5a-1 shell + W5a-3 Failed
 * section). Collected once in the `SyncRoute` `ObserveAsEvents` block.
 */
sealed interface SyncEvent {

    /**
     * Show a one-time error snackbar (W5a-3 review WARN-2). Emitted when a
     * retry re-enqueue fails so the failure is surfaced to the user — the
     * failed row is KEPT (not dropped) so they can retry again
     * (REL-W5a-3-004).
     */
    data class ShowError(val message: UiText) : SyncEvent
}
