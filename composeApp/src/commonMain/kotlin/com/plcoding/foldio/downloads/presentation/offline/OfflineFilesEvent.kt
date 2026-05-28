package com.plcoding.foldio.downloads.presentation.offline

import com.plcoding.foldio.core.presentation.util.UiText

/**
 * One-time events emitted by [OfflineFilesViewModel], consumed via
 * `ObserveAsEvents` at the route composable (never re-fired on recomposition).
 */
sealed interface OfflineFilesEvent {

    /** Pop back to the previous screen (Settings). */
    data object NavigateBack : OfflineFilesEvent

    /**
     * Surface a feed-level failure (e.g. Room exception, vault unavailable)
     * so the screen does not silently sit on the loading skeleton forever.
     * Phase 6c review finding on PR #126 — the empty `.catch {}` in
     * [OfflineFilesViewModel] violated CLAUDE.md's "surface failures with
     * actionable recovery" reliability requirement.
     */
    data class ShowError(val message: UiText) : OfflineFilesEvent
}
