package com.plcoding.foldio.core.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.core.content.getSystemService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlin.time.Duration.Companion.seconds

/**
 * Android implementation of [NetworkObserver] backed by [ConnectivityManager] and a
 * [ConnectivityManager.NetworkCallback].
 *
 * Wired in [com.plcoding.foldio.core.di.platformModule]; call sites depend on the
 * [NetworkObserver] interface so they can be tested without a platform [Context].
 *
 * ## Why [ConnectivityManager.registerDefaultNetworkCallback] (NOT `registerNetworkCallback(request)`)
 *
 * We track ONLY the single **default (active)** network. The earlier
 * `registerNetworkCallback(NetworkRequest{INTERNET})` form fired for EVERY network
 * matching the request, so during a cellular ↔ Wi-Fi handoff (when both networks
 * exist briefly) `onLost(cellular)` flipped [_rawConnected] to `false` even though
 * Wi-Fi was up and serving traffic — issue #193's spurious "offline" banner.
 * The default-network callback never sees that: Android does a make-before-break
 * switch (`onAvailable(wifi)`/`onCapabilitiesChanged(wifi)` fire before the old
 * default is torn down), so the active-network handoff is seamless and `onLost`
 * fires only when there is genuinely no default network left.
 *
 * [isConnected] is still passed through [debounceFallingEdge] as defence-in-depth:
 * going offline is delayed ~2s to absorb any brief window during wake-from-sleep /
 * VPN bring-up, while coming back online is surfaced immediately.
 *
 * Note: connectivity is derived from [NetworkCapabilities.NET_CAPABILITY_INTERNET] (the network's
 * claimed capability), NOT `NET_CAPABILITY_VALIDATED`. VALIDATED is deliberately avoided — it goes
 * `false` during the post-connect validation lag and on captive-portal networks, which would make
 * the spurious-offline-during-handoff symptom WORSE, not better (issue #193 option B).
 */
class NetworkObserverImpl(
    context: Context,
    // Process-lifetime application scope (SupervisorJob + Dispatchers.Default), injected so the
    // debounce pipeline shares the same never-cancelled scope as the rest of the app's
    // fire-and-forget work rather than spinning up its own.
    private val scope: CoroutineScope,
) : NetworkObserver {
    private val connectivityManager = context.getSystemService<ConnectivityManager>()

    private val _rawConnected = MutableStateFlow(getCurrentConnectivity())
    override val isConnected: StateFlow<Boolean> = _rawConnected
        .debounceFallingEdge(FALLING_EDGE_WINDOW)
        .stateIn(scope, SharingStarted.Eagerly, _rawConnected.value)

    private val _isOnWifi = MutableStateFlow(getCurrentOnWifi())
    override val isOnWifi: StateFlow<Boolean> = _isOnWifi.asStateFlow()

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            _rawConnected.value = true
        }

        override fun onLost(network: Network) {
            _rawConnected.value = false
            // Capabilities callback does not fire on loss, so clear the Wi-Fi
            // flag here to avoid reporting stale transport state.
            _isOnWifi.value = false
        }

        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities
        ) {
            _rawConnected.value = networkCapabilities.hasCapability(
                NetworkCapabilities.NET_CAPABILITY_INTERNET
            )
            _isOnWifi.value = networkCapabilities.hasTransport(
                NetworkCapabilities.TRANSPORT_WIFI
            )
        }
    }

    init {
        // Default-network callback: tracks ONLY the active network, so a
        // cellular ↔ Wi-Fi handoff can't surface a transient offline (see KDoc).
        connectivityManager?.registerDefaultNetworkCallback(networkCallback)
    }

    private fun getCurrentConnectivity(): Boolean {
        val network = connectivityManager?.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun getCurrentOnWifi(): Boolean {
        val network = connectivityManager?.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    private companion object {
        private val FALLING_EDGE_WINDOW = 2.seconds
    }
}
