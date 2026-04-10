package com.plcoding.foldio.core.data.network

import kotlinx.coroutines.flow.StateFlow

/**
 * Observes network connectivity status.
 *
 * Platform implementations:
 * - Android: Uses [ConnectivityManager] + [NetworkCallback] to track connectivity changes.
 * - iOS: Uses [NWPathMonitor] from Network.framework on a dedicated dispatch queue.
 *
 * The [isConnected] flow emits true when the device has an active internet-capable connection,
 * and false otherwise. Collectors receive the current state immediately upon subscription.
 */
expect class NetworkObserver {
    val isConnected: StateFlow<Boolean>
}
