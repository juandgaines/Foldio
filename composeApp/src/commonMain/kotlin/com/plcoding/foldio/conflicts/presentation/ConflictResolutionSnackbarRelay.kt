package com.plcoding.foldio.conflicts.presentation

import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarKind
import com.plcoding.foldio.core.presentation.util.UiText
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * Process-singleton relay that bridges the W5' conflict-resolution modal
 * dialog's success / error snackbars across to the Sync tab's `SnackbarHost`.
 *
 * The dialog is rendered on its own back-stack entry, so it can't reach the
 * `SnackbarHostState` owned by `composable<SyncRoute>`. Instead the dialog
 * host (`HomeNavGraph.dialog<ConflictResolutionRoute>`) pushes outcomes into
 * this relay, and the SyncRoute observer drains them into its own snackbar
 * host. Process-singleton because (a) only one dialog can be open at a time
 * and (b) keeping it app-wide avoids any `SavedStateHandle` Parcelable
 * gymnastics around `UiText`.
 *
 * Failures (`ShowError`) are routed identically to successes so the Sync
 * snackbar surface stays the single source of truth for both outcomes.
 *
 * Bound as a Koin `single` in `ConflictsModule`.
 */
class ConflictResolutionSnackbarRelay {

    private val channel = Channel<Event>(capacity = Channel.BUFFERED)

    data class Event(val message: UiText, val kind: FoldioSnackbarKind)

    /** Producer side — called by the dialog host on each outcome. */
    fun send(message: UiText, kind: FoldioSnackbarKind) {
        channel.trySend(Event(message, kind))
    }

    /**
     * Consumer side — collected once by `composable<SyncRoute>` so the
     * snackbar surfaces on the user's primary attention surface. The
     * underlying channel is buffered + non-replaying, so an unmounted Sync
     * tab keeps unread events queued and they fire on next resume; an
     * already-mounted Sync tab fires them immediately.
     */
    val events: Flow<Event> = channel.receiveAsFlow()
}
