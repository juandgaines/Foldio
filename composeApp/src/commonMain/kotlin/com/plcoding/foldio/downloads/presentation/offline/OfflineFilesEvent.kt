package com.plcoding.foldio.downloads.presentation.offline

/**
 * One-time events emitted by [OfflineFilesViewModel], consumed via
 * `ObserveAsEvents` at the route composable (never re-fired on recomposition).
 */
sealed interface OfflineFilesEvent {

    /** Pop back to the previous screen (Settings). */
    data object NavigateBack : OfflineFilesEvent

    /**
     * Show a transient snackbar — used for the "Open with…" launch outcome
     * (no viewer app / open failed, ADR-020). The route resolves [message] to a
     * string and shows it on the screen's `SnackbarHostState`.
     */
    data class ShowMessage(val message: com.plcoding.foldio.core.presentation.util.UiText) :
        OfflineFilesEvent
}
