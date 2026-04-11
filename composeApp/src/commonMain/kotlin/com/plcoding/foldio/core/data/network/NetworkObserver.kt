package com.plcoding.foldio.core.data.network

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
}
