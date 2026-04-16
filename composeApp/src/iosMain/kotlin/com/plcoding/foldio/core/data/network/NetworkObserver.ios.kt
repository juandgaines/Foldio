@file:OptIn(ExperimentalForeignApi::class)

package com.plcoding.foldio.core.data.network

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import platform.Network.nw_interface_type_wifi
import platform.Network.nw_path_get_status
import platform.Network.nw_path_monitor_create
import platform.Network.nw_path_monitor_set_queue
import platform.Network.nw_path_monitor_set_update_handler
import platform.Network.nw_path_monitor_start
import platform.Network.nw_path_status_satisfied
import platform.Network.nw_path_uses_interface_type
import platform.darwin.dispatch_get_global_queue
import platform.darwin.DISPATCH_QUEUE_PRIORITY_DEFAULT

/**
 * iOS implementation of [NetworkObserver] using [NWPathMonitor].
 *
 * Both [isConnected] and [isOnWifi] are driven off a single nw_path_monitor —
 * the monitor's update handler fires on every path change and we derive both
 * flows from the same path snapshot.
 */
class NetworkObserverImpl : NetworkObserver {
    private val _isConnected = MutableStateFlow(true)
    override val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _isOnWifi = MutableStateFlow(false)
    override val isOnWifi: StateFlow<Boolean> = _isOnWifi.asStateFlow()

    private val monitor = nw_path_monitor_create()

    init {
        nw_path_monitor_set_update_handler(monitor) { path ->
            _isConnected.value = nw_path_get_status(path) == nw_path_status_satisfied
            _isOnWifi.value = nw_path_uses_interface_type(path, nw_interface_type_wifi)
        }
        val queue = dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)
        nw_path_monitor_set_queue(monitor, queue)
        nw_path_monitor_start(monitor)
    }
}
