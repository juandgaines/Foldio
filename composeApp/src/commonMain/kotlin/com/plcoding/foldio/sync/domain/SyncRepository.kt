package com.plcoding.foldio.sync.domain

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Single entry point for the multi-device sync feature. The implementation manages the
 * SSE connection lifecycle (open, heartbeat monitoring, reconnect with `Last-Event-ID`
 * replay, Wi-Fi gate, token refresh) and exposes a hot event stream plus an
 * always-present status signal for the UI indicator.
 *
 * ### Lifecycle is subscription-driven
 * The connection is opened automatically when [events] gains its first subscriber and
 * closed when the last subscriber goes away (after a brief grace period). The auth
 * gate, network gate, and Wi-Fi-only gate are part of the same upstream flow so the
 * connection pauses and resumes without any imperative call from consumers.
 *
 * Logout is observed from `SessionManager.isLoggedIn` inside the implementation —
 * flipping it to `false` tears the connection down. Same for `SESSION_REVOKED`,
 * which sets an internal flag that the upstream gate observes.
 */
interface SyncRepository {

    /**
     * Hot stream of parsed [SyncEvent]s. Subscribing opens the SSE connection (if the
     * auth/network/Wi-Fi gates allow); the last unsubscribe closes it. Replay buffer
     * is intentionally zero — missed events across collector gaps are recovered via
     * `Last-Event-ID` replay on reconnect, not by buffering here.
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
     * User-driven retry. Resets the backoff counter and the internal session-revoked
     * flag, then re-evaluates the connection gate so the SSE flow re-opens
     * immediately if the auth/network/Wi-Fi conditions allow. Safe to call when the
     * connection is healthy (no-op).
     *
     * Wired to the `Retry` action in the sync error banner (AC-006-105) and to a
     * fresh re-login after `SESSION_REVOKED`.
     */
    fun retry()
}
