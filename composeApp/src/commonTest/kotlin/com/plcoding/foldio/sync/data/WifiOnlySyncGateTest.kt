package com.plcoding.foldio.sync.data

import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.sync.domain.SyncPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Unit coverage for the iOS runtime Wi-Fi-only gate (#145). Pure decision logic —
 * no platform deps — so it runs on every KMP target.
 */
class WifiOnlySyncGateTest {

    @Test
    fun `allows sync when wifi-only is off regardless of link`() = runTest {
        val gate = WifiOnlySyncGate(
            syncPreferences = prefs(wifiOnly = false),
            networkObserver = networkObserver(onWifi = false),
        )
        assertTrue(gate.isSyncAllowed())
    }

    @Test
    fun `blocks sync when wifi-only is on and link is metered`() = runTest {
        val gate = WifiOnlySyncGate(
            syncPreferences = prefs(wifiOnly = true),
            networkObserver = networkObserver(onWifi = false),
        )
        assertFalse(gate.isSyncAllowed())
    }

    @Test
    fun `allows sync when wifi-only is on and link is wifi`() = runTest {
        val gate = WifiOnlySyncGate(
            syncPreferences = prefs(wifiOnly = true),
            networkObserver = networkObserver(onWifi = true),
        )
        assertTrue(gate.isSyncAllowed())
    }

    private fun prefs(wifiOnly: Boolean): SyncPreferences = object : SyncPreferences {
        override val lastEventId = flowOf<String?>(null)
        override val syncWifiOnly = flowOf(wifiOnly)
        override val autoRefreshOffline = flowOf(true)
        override suspend fun setLastEventId(eventId: String) = Unit
        override suspend fun clearLastEventId() = Unit
        override suspend fun setSyncWifiOnly(enabled: Boolean) = Unit
        override suspend fun setAutoRefreshOffline(enabled: Boolean) = Unit
    }

    private fun networkObserver(onWifi: Boolean): NetworkObserver = object : NetworkObserver {
        private val connected = MutableStateFlow(true)
        private val wifi = MutableStateFlow(onWifi)
        override val isConnected: StateFlow<Boolean> = connected.asStateFlow()
        override val isOnWifi: StateFlow<Boolean> = wifi.asStateFlow()
    }
}
