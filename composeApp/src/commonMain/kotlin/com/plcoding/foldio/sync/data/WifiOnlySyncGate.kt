package com.plcoding.foldio.sync.data

import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.sync.domain.SyncPreferences
import kotlinx.coroutines.flow.first

/**
 * Runtime "is sync allowed on the current link?" check (#145).
 *
 * Android enforces Wi-Fi-only at the WorkManager constraint level (a Worker with
 * `NetworkType.UNMETERED` stays ENQUEUED until Wi-Fi returns), so it never needs
 * this. iOS `BGProcessingTaskRequest` / `BGContinuedProcessingTaskRequest` expose
 * NO metered flag — they only gate on connectivity — so the iOS BGTask drain must
 * enforce the preference itself at RUNTIME before spending bytes: if the user
 * enabled Wi-Fi-only and the active link is metered (cellular), skip the drain and
 * let the handler reschedule for a later (hopefully Wi-Fi) wake.
 *
 * Reuses [NetworkObserver.isOnWifi], which on iOS is driven off the same
 * `NWPathMonitor` (`nw_path_uses_interface_type(.wifi)`) the connectivity banner
 * uses — no new probe.
 *
 * **Fail-open:** when [NetworkObserver.isOnWifi] cannot determine the link type it
 * reports `true` (the platform default), so an indeterminate link never strands an
 * upload/download. Wi-Fi-only is a cost-saving preference, not a security control —
 * proceeding on an unknown link is the safe default.
 */
class WifiOnlySyncGate(
    private val syncPreferences: SyncPreferences,
    private val networkObserver: NetworkObserver,
) {
    /**
     * Returns `true` when the background drain may proceed: either the user did not
     * opt into Wi-Fi-only, or the active link is (reported as) Wi-Fi / unmetered.
     * Returns `false` only when Wi-Fi-only is ON and the link is metered.
     */
    suspend fun isSyncAllowed(): Boolean {
        if (!syncPreferences.syncWifiOnly.first()) return true
        return networkObserver.isOnWifi.value
    }
}
