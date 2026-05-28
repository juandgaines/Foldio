package com.plcoding.foldio.downloads.presentation.offline

/**
 * One-time events emitted by [OfflineFilesViewModel], consumed via
 * `ObserveAsEvents` at the route composable (never re-fired on recomposition).
 */
sealed interface OfflineFilesEvent {

    /** Pop back to the previous screen (Settings). */
    data object NavigateBack : OfflineFilesEvent
}
