package com.plcoding.foldio.sync.domain

import kotlinx.coroutines.flow.Flow

/**
 * Durable, user-facing sync preferences plus the SSE resume cursor. Stored in
 * DataStore so both survive app kill / device restart (AC-006-012, AC-006-113).
 *
 * Kept in the domain layer as an interface so the repository has no direct
 * dependency on AndroidX DataStore. The commonMain DataStore-backed
 * implementation lives in `sync/data/` and is registered in `syncModule`.
 */
interface SyncPreferences {

    /**
     * The last SSE `eventId` acknowledged by the client. Reactive so observers
     * (tests, the devtools panel) see updates without polling. Emits `null` if
     * the client has never received an event (first-ever launch — AC-006-014).
     */
    val lastEventId: Flow<String?>

    /**
     * User preference: when `true`, the SSE connection is only maintained on Wi-Fi
     * (AC-006-110..114). Defaults to `false` so sync works out of the box; the
     * Settings screen (Wave 6) will expose a toggle to flip it. Reactive so a
     * change in Settings takes effect on the active SSE connection without an app
     * restart (AC-006-113).
     */
    val syncWifiOnly: Flow<Boolean>

    /**
     * User preference: when `true` (the default), pinned (offline) files are
     * proactively refreshed in the background as the server advances their
     * version — live via SSE plus an app-start reconcile (Phase J / issue #199).
     * Defaults ON so "Available offline" tracks the server's current version out
     * of the box, matching Drive / Dropbox / OneDrive. When `false`, only the
     * Phase I lazy refresh (refresh-on-Edit-tap) runs. Reactive so a Settings
     * toggle takes effect without an app restart; the visible toggle ships with
     * a future sync-settings screen (Slice 5, deferred).
     */
    val autoRefreshOffline: Flow<Boolean>

    /** Writes [eventId] atomically; called after every processed SSE event. */
    suspend fun setLastEventId(eventId: String)

    /** Clears the resume cursor (called on logout). */
    suspend fun clearLastEventId()

    /** Sets the Wi-Fi-only preference (Settings screen — Wave 6). */
    suspend fun setSyncWifiOnly(enabled: Boolean)

    /** Sets the proactive-offline-refresh preference (Settings screen — Slice 5, deferred). */
    suspend fun setAutoRefreshOffline(enabled: Boolean)
}
