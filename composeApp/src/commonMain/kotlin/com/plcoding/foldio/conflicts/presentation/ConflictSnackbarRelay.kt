package com.plcoding.foldio.conflicts.presentation

import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarKind
import com.plcoding.foldio.core.presentation.util.UiText
import kotlinx.coroutines.flow.Flow

/**
 * Process-singleton relay that bridges the W5' conflict-resolution modal
 * dialog's success / error snackbars across to the Sync tab's `SnackbarHost`.
 *
 * Exposed as an interface so cross-feature consumers (e.g. `HomeNavGraph`,
 * which lives outside `conflicts/`) depend on a contract rather than the
 * concrete implementation. The concrete `ConflictResolutionSnackbarRelay`
 * stays `internal` to the conflicts feature — see EXT-010 in
 * `docs/reviews/w5-prime-conflicts-external-review.md`.
 *
 * Bound as a Koin `single` in `ConflictsModule` via
 * `singleOf(::ConflictResolutionSnackbarRelay) bind ConflictSnackbarRelay::class`.
 */
interface ConflictSnackbarRelay {

    /**
     * Buffered, non-replaying event payload emitted on each dialog outcome.
     * Top-level (not nested in the interface) so JVM/K-Native both keep the
     * binary identity stable across the interface boundary.
     */
    data class Event(val message: UiText, val kind: FoldioSnackbarKind)

    /** Producer side — called by the dialog host on each outcome. */
    fun send(message: UiText, kind: FoldioSnackbarKind)

    /**
     * Consumer side — collected once by `composable<SyncRoute>` so the
     * snackbar surfaces on the user's primary attention surface. The
     * underlying channel is buffered + non-replaying, so an unmounted Sync
     * tab keeps unread events queued and they fire on next resume; an
     * already-mounted Sync tab fires them immediately.
     */
    val events: Flow<Event>
}
