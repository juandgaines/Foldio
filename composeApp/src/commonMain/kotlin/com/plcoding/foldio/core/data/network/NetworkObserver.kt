package com.plcoding.foldio.core.data.network

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Observes network connectivity status.
 *
 * Platform implementations (see [NetworkObserverImpl]):
 * - Android: Uses [ConnectivityManager] + [NetworkCallback] to track connectivity changes.
 * - iOS: Uses [NWPathMonitor] from Network.framework on a dedicated dispatch queue.
 *
 * The [isConnected] flow emits true when the device has an active internet-capable
 * connection, and false otherwise. Collectors receive the current state immediately
 * upon subscription.
 *
 * Exposed as an interface so ViewModel / data-layer tests can substitute a fake
 * implementation backed by a [MutableStateFlow][kotlinx.coroutines.flow.MutableStateFlow]
 * without needing a platform context.
 */
interface NetworkObserver {
    val isConnected: StateFlow<Boolean>

    /**
     * True when the active network is Wi-Fi (or another unmetered transport such as
     * Ethernet); false when the only connectivity is cellular / metered. Consumed by
     * the Wi-Fi-only sync gate (AC-006-110..114 / spec 006 §6.3).
     *
     * **Wave 3 Step 3.1 note:** This property has a default implementation that always
     * reports `true` (i.e. "assume Wi-Fi") so the existing platform impls keep
     * compiling without changes. Step 3.2 is expected to override this in
     * `NetworkObserverImpl` on Android (via `NetworkCapabilities.TRANSPORT_WIFI`) and
     * on iOS (via `NWPath.usesInterfaceType(.wifi)`). Until those overrides land the
     * Wi-Fi gate conservatively never pauses sync on the assumption the user is on
     * Wi-Fi — matching the "no regression" safe default.
     */
    val isOnWifi: StateFlow<Boolean>
        get() = DEFAULT_IS_ON_WIFI

    private companion object {
        private val DEFAULT_IS_ON_WIFI: StateFlow<Boolean> = MutableStateFlow(true)
    }
}
