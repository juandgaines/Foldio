package com.plcoding.foldio.sync.data.fakes

import com.plcoding.foldio.sync.domain.SyncPreferences
import kotlinx.coroutines.flow.flowOf

/**
 * Minimal SyncPreferences fake. KtorSyncRepository only reads
 * `lastEventId` + `syncWifiOnly`, both as flat null-/false-emitting flows
 * for the default test setup. Writes are no-ops.
 */
internal class FakeSyncPreferences : SyncPreferences {
    override val lastEventId = flowOf<String?>(null)
    override val syncWifiOnly = flowOf(false)
    override val autoRefreshOffline = flowOf(true)
    override suspend fun setLastEventId(eventId: String) = Unit
    override suspend fun clearLastEventId() = Unit
    override suspend fun setSyncWifiOnly(enabled: Boolean) = Unit
    override suspend fun setAutoRefreshOffline(enabled: Boolean) = Unit
}
