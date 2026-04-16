package com.plcoding.foldio.sync.domain

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Single entry point for the multi-device sync feature. The implementation manages the
 * SSE connection lifecycle (open, heartbeat monitoring, reconnect with `Last-Event-ID`
 * replay, Wi-Fi gate, token refresh) and exposes a cold-ish event stream plus an
 * always-present status signal for the UI indicator.
 *
 * Wiring (Step 3.3): `SyncRepository.connect()` is invoked once the session becomes
 * authenticated (observed from `SessionManager.isLoggedIn`) and `disconnect()` on
 * logout. The default shared-flow-backed implementation survives app-foreground
 * transitions; platform lifecycle hooks from Step 3.2 decide when to pause.
 */
interface SyncRepository {

    /**
     * Hot stream of parsed [SyncEvent]s. Replay buffer is intentionally small — missed
     * events across collector gaps are recovered via `Last-Event-ID` replay on
     * reconnect, not by buffering here.
     */
    val events: Flow<SyncEvent>

    /**
     * Latest user-facing sync state. Starts [SyncStatus.CONNECTING] and transitions
     * through [SyncStatus.SYNCED] / [SyncStatus.PAUSED] / [SyncStatus.ERROR] /
     * [SyncStatus.OFFLINE] per spec 006 §6.3 (AC-006-100..107). Observed by the
     * sync-status badge in the top bar.
     */
    val status: StateFlow<SyncStatus>

    /**
     * The last `eventId` successfully received and persisted. Hot cold flow of the
     * DataStore value so any component that cares (unit tests, devtools) can observe
     * durable progress; the repository itself reads this internally on every
     * reconnect attempt (AC-006-010..012).
     *
     * Emits `null` on a first-ever launch (no replay requested — AC-006-014).
     */
    val lastEventId: Flow<String?>

    /**
     * Opens the SSE connection if it is not already open. Idempotent — calling twice
     * does not open a second connection. Returns immediately; connection state is
     * observed via [status].
     */
    suspend fun connect()

    /**
     * Closes the SSE connection and cancels the background collection coroutine.
     * Idempotent. Called on logout, on `SESSION_REVOKED`, and when the Wi-Fi-only
     * gate requires pausing.
     */
    suspend fun disconnect()
}
