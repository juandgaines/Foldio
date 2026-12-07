package com.plcoding.foldio.sync.domain

import kotlinx.coroutines.flow.Flow

/**
 * Domain interface for the SSE event dispatcher. Exposes only the signals the
 * presentation layer needs — keeps presentation from depending on the `sync.data`
 * implementation class directly (layer boundary rule).
 *
 * Implemented by `SyncEventDispatcher` in `sync.data`, bound in `syncModule`.
 *
 * Current consumers:
 * - [SyncDispatcherEvent.SessionRevoked] is handled implicitly: the dispatcher runs the
 *   forced-logout teardown (which also invalidates every `localDek`, ADR-038), whose
 *   `SessionManager.clearSession()` → `MainViewModel.uiState` → `App.kt` navigation.
 *   No direct presentation observer is needed today.
 * - [SyncDispatcherEvent.FullSync] with `success=false` is a future consumer (Wave 6
 *   settings / snackbar): inject this interface rather than `SyncEventDispatcher`.
 */
interface SyncDispatcher {
    /**
     * One-shot domain-level signals synthesized by the dispatcher from raw SSE events.
     * Each emission is consumed exactly once (Channel-backed flow).
     */
    val dispatcherEvents: Flow<SyncDispatcherEvent>
}
