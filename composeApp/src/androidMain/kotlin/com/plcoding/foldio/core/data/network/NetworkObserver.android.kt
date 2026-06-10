package com.plcoding.foldio.core.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.core.content.getSystemService
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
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
 * [isConnected] is the raw OS signal passed through [debounceFallingEdge]: going offline is
 * delayed ~2s to absorb the brief `INTERNET = false` window the OS reports while swapping the
 * active network (Wi-Fi ↔ cellular, VPN, wake-from-sleep) — the cause of issue #193's spurious
 * banner — while coming back online is surfaced immediately.
 *
 * Note: connectivity is derived from [NetworkCapabilities.NET_CAPABILITY_INTERNET] (the network's
 * claimed capability), not `NET_CAPABILITY_VALIDATED`. Adopting VALIDATED was deliberately deferred
 * (issue #193 option B) — it would correctly report captive-portal networks as offline but changes
 * rising-edge timing; the falling-edge debounce alone resolves the reported flicker.
 */
class NetworkObserverImpl(
    context: Context,
    dispatchers: DispatcherProvider,
) : NetworkObserver {
    private val connectivityManager = context.getSystemService<ConnectivityManager>()

    // Process-lifetime scope: NetworkObserver is a singleton bound for the whole app, so this
    // scope is never cancelled. SupervisorJob keeps the debounce pipeline alive across errors.
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.default)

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
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        connectivityManager?.registerNetworkCallback(request, networkCallback)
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
