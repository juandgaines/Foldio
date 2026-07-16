@file:OptIn(ExperimentalForeignApi::class)

package com.plcoding.foldio.core.data.network

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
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
import kotlin.time.Duration.Companion.seconds

/**
 * iOS implementation of [NetworkObserver] using [NWPathMonitor].
 *
 * Both [isConnected] and [isOnWifi] are driven off a single nw_path_monitor —
 * the monitor's update handler fires on every path change and we derive both
 * flows from the same path snapshot.
 *
 * [isConnected] passes the raw `nw_path_status_satisfied` signal through [debounceFallingEdge]:
 * going offline is delayed ~2s to absorb the brief unsatisfied window the OS reports while
 * swapping the active path (Wi-Fi ↔ cellular, VPN) — the iOS analog of issue #193's spurious
 * banner — while coming back online is surfaced immediately.
 */
class NetworkObserverImpl(
    // Process-lifetime application scope (SupervisorJob + Dispatchers.Default), injected so the
    // debounce pipeline shares the same never-cancelled scope as the rest of the app's
    // fire-and-forget work rather than spinning up its own.
    private val scope: CoroutineScope,
) : NetworkObserver {

    // Seeds `true`: the K/N nw_path bindings expose no synchronous path-check API (unlike Swift's
    // NWPathMonitor.currentPath), so the monitor fires its first update asynchronously. We
    // optimistically treat the app as online for up to FALLING_EDGE_WINDOW after boot rather than
    // flash a spurious offline banner on every cold start for the common (online) case.
    private val _rawConnected = MutableStateFlow(true)
    override val isConnected: StateFlow<Boolean> = _rawConnected
        .debounceFallingEdge(FALLING_EDGE_WINDOW)
        .stateIn(scope, SharingStarted.Eagerly, _rawConnected.value)

    // Seed true (same cold-start rationale as _rawConnected): NWPathMonitor's first
    // callback is async, so a BGTask waking a fresh process must read fail-open or it
    // would defer a Wi-Fi-only drain on a genuine Wi-Fi link (#336 review).
    private val _isOnWifi = MutableStateFlow(true)
    override val isOnWifi: StateFlow<Boolean> = _isOnWifi.asStateFlow()

    private val monitor = nw_path_monitor_create()

    init {
        nw_path_monitor_set_update_handler(monitor) { path ->
            _rawConnected.value = nw_path_get_status(path) == nw_path_status_satisfied
            _isOnWifi.value = nw_path_uses_interface_type(path, nw_interface_type_wifi)
        }
        val queue = dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)
        nw_path_monitor_set_queue(monitor, queue)
        nw_path_monitor_start(monitor)
    }

    private companion object {
        private val FALLING_EDGE_WINDOW = 2.seconds
    }
}
