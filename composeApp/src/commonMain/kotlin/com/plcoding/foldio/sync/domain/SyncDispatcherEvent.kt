package com.plcoding.foldio.sync.domain

/**
 * One-shot events emitted by `SyncEventDispatcher` for presentation layer consumption.
 *
 * Kept separate from [SyncEvent] because these are NOT raw SSE frames — they are
 * domain-level signals the dispatcher synthesizes after processing a raw event
 * (e.g. after calling `SyncApiService.getStatus()` on a `FULL_SYNC_REQUIRED` it
 * surfaces a [FullSync] event; after clearing auth state on `SESSION_REVOKED` it
 * surfaces [SessionRevoked] for the navigation layer to route back to login).
 *
 * Delivered via a `Channel.receiveAsFlow()` so the presentation layer consumes
 * each event exactly once and no UI state is missed across config changes (the
 * `ObserveAsEvents` pattern — see `kmp-observe-events` skill).
 */
sealed interface SyncDispatcherEvent {

    /**
     * Full-sync completed (or attempted). [success] is `false` when
     * `GET /sync/status` failed and the tree could not be re-anchored — the UI
     * should surface an error and offer a manual retry (AC-006-104..105, AC-006-123).
     * When `true`, the UI may show a brief "synced" snackbar.
     */
    data class FullSync(val success: Boolean) : SyncDispatcherEvent

    /**
     * Server revoked the session (AC-006-090..094). Auth state has already been
     * cleared by the dispatcher; the UI should pop to the login graph.
     */
    data object SessionRevoked : SyncDispatcherEvent
}
