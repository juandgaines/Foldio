package com.plcoding.foldio.conflicts.presentation

import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarKind
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.core.presentation.util.UiText
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.onFailure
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
 *
 * ## Drop policy (EXT-020)
 * Uses non-suspending `trySend` so callers (composable callbacks in
 * `HomeNavGraph`, ViewModel finish-resolve sites) never have to be in a
 * coroutine. The channel is [Channel.BUFFERED] (capacity 64), which is far
 * more than the expected concurrency — one snackbar per resolution tap. The
 * `ChannelResult` is observed via [kotlinx.coroutines.channels.ChannelResult.onFailure]
 * and a dropped send is logged through [FoldioLogger] so the otherwise-silent
 * failure mode becomes diagnosable. CLAUDE.md cross-cutting:
 * "Surface failures with actionable recovery."
 */
internal class ConflictResolutionSnackbarRelay(
    private val logger: FoldioLogger,
    // Visible-for-test seam: tests pass a pre-closed channel to drive the
    // `trySend` failure branch deterministically across JVM + K-Native.
    // Production callers (Koin) never pass this argument.
    private val channel: Channel<ConflictSnackbarRelay.Event> =
        Channel(capacity = Channel.BUFFERED),
) : ConflictSnackbarRelay {

    override fun send(message: UiText, kind: FoldioSnackbarKind) {
        channel.trySend(ConflictSnackbarRelay.Event(message, kind))
            .onFailure { cause ->
                // Channel closed or buffer full (capacity 64 — would indicate a
                // stuck consumer). Either way the user just lost the only
                // outcome feedback for a conflict-resolution action; log so
                // we can correlate user reports against the drop event.
                logger.warn(
                    tag = TAG,
                    message = "Dropped conflict-resolution snackbar (kind=$kind): " +
                        (cause?.message ?: "buffer full or channel closed"),
                    throwable = cause,
                )
            }
    }

    override val events: Flow<ConflictSnackbarRelay.Event> = channel.receiveAsFlow()

    private companion object {
        const val TAG = "ConflictSnackbarRelay"
    }
}
