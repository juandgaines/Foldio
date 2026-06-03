package com.plcoding.foldio.conflicts.presentation

import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarKind
import com.plcoding.foldio.core.presentation.util.UiText
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * Default implementation of [ConflictSnackbarRelay] — process-singleton bridge
 * between the W5' conflict-resolution modal dialog and the Sync tab's
 * `SnackbarHost`.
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
 * Bound as a Koin `single` in `ConflictsModule` and aliased to the
 * [ConflictSnackbarRelay] interface so cross-feature consumers depend on the
 * contract rather than this concrete class (see EXT-010 in
 * `docs/reviews/w5-prime-conflicts-external-review.md`).
 */
internal class ConflictResolutionSnackbarRelay : ConflictSnackbarRelay {

    private val channel = Channel<ConflictSnackbarRelay.Event>(capacity = Channel.BUFFERED)

    override fun send(message: UiText, kind: FoldioSnackbarKind) {
        channel.trySend(ConflictSnackbarRelay.Event(message, kind))
    }

    override val events: Flow<ConflictSnackbarRelay.Event> = channel.receiveAsFlow()
}
