package com.plcoding.foldio.sync.data.fakes

import com.plcoding.foldio.sync.domain.SyncPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

/**
 * Minimal SyncPreferences fake. KtorSyncRepository only reads
 * `lastEventId` + `syncWifiOnly`.
 *
 * `syncWifiOnly` is backed by a [MutableStateFlow] (default `false`) so a test
 * can flip the Wi-Fi-only preference and assert downstream reactions (#145).
 * [setSyncWifiOnly] writes through to that flow; the other writes are no-ops.
 */
internal class FakeSyncPreferences(
    initialWifiOnly: Boolean = false,
) : SyncPreferences {
    val wifiOnly = MutableStateFlow(initialWifiOnly)

    override val lastEventId = flowOf<String?>(null)
    override val syncWifiOnly = wifiOnly
    override val autoRefreshOffline = flowOf(true)
    override suspend fun setLastEventId(eventId: String) = Unit
    override suspend fun clearLastEventId() = Unit
    override suspend fun setSyncWifiOnly(enabled: Boolean) {
        wifiOnly.value = enabled
    }
    override suspend fun setAutoRefreshOffline(enabled: Boolean) = Unit
}
