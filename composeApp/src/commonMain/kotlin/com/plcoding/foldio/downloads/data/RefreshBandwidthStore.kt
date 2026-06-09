package com.plcoding.foldio.downloads.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import kotlinx.coroutines.flow.first
import kotlin.time.Clock

/**
 * Durable daily bandwidth counter backing the Phase J (issue #199) proactive
 * background refresh budget. Caps total bytes re-downloaded for offline-pin
 * refresh at 500 MB / day so an SSE burst (or an app-start reconcile of many
 * pins) can never silently drain a metered connection.
 *
 * Reuses the SAME shared session [DataStore] that [DataStoreSyncPreferences]
 * injects (keyed by String — `refresh_bw_*` keys can't collide with the auth
 * token / sync-cursor entries). Two keys:
 *  - `refresh_bw_day` — the epoch-day bucket the counter belongs to
 *    (`epochMillis / 86_400_000`). When the stored day != today the counter has
 *    rolled over and resets to 0.
 *  - `refresh_bw_bytes` — bytes counted within the current day bucket.
 *
 * The day computation goes through an injected [Clock] (default `Clock.System`,
 * matching the codebase convention) so a test can advance the clock across a
 * day boundary and assert the roll-over reset deterministically.
 *
 * Counts only ciphertext-envelope bytes the runner actually fetches; the gate
 * estimates the next refresh's cost from the cached `downloads.sizeBytes` BEFORE
 * enqueue (see `DownloadsAligner`), and the Slice 3/4 runner calls [add] AFTER a
 * successful `refreshDownload`.
 */
internal class RefreshBandwidthStore(
    private val dataStore: DataStore<Preferences>,
    private val clock: Clock = Clock.System,
) {

    /**
     * Bytes counted for proactive refresh so far TODAY. Returns 0 when the
     * stored bucket day != today (the counter has rolled over and the next
     * [add] will reset it), so the gate's `usedToday() + estimate > 500 MB`
     * check starts each day from a clean slate.
     */
    suspend fun usedToday(): Long {
        val prefs = dataStore.data.first()
        val storedDay = prefs[DAY_KEY] ?: return 0L
        return if (storedDay == today()) prefs[BYTES_KEY] ?: 0L else 0L
    }

    /**
     * Add [bytes] to today's counter, resetting the bucket to today first if it
     * had rolled over (or was never written). A no-op for a non-positive
     * [bytes] so a zero-size estimate can't churn the store.
     */
    suspend fun add(bytes: Long) {
        if (bytes <= 0L) return
        val today = today()
        dataStore.edit { prefs ->
            val rolled = prefs[DAY_KEY] != today
            val base = if (rolled) 0L else prefs[BYTES_KEY] ?: 0L
            prefs[DAY_KEY] = today
            prefs[BYTES_KEY] = base + bytes
        }
    }

    private fun today(): Long = clock.now().toEpochMilliseconds() / MILLIS_PER_DAY

    private companion object {
        const val MILLIS_PER_DAY = 86_400_000L
        val DAY_KEY = longPreferencesKey("refresh_bw_day")
        val BYTES_KEY = longPreferencesKey("refresh_bw_bytes")
    }
}
