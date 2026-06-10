package com.plcoding.foldio.core.data.network

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.transformLatest
import kotlin.time.Duration

/**
 * Debounces only the **falling edge** of a connectivity-style `Boolean` flow.
 *
 * - `false → true` (coming online) is surfaced **immediately** — reconnection must feel snappy.
 * - `true → false` (going offline) is **delayed** by [window]. If a `true` arrives again within
 *   the window, the pending `false` is cancelled and never emitted, collapsing a
 *   `true → false → true` flicker into a single sustained `true`.
 *
 * This absorbs the brief `INTERNET = false` window the OS reports while it swaps the active
 * network (Wi-Fi ↔ cellular, VPN connect/disconnect, wake-from-sleep) — the documented cause of
 * the spurious offline banner in issue #193 — without slowing down genuine recovery.
 *
 * Implemented with [transformLatest]: when a new upstream value arrives, the in-flight block
 * (including its [delay]) is cancelled, which is exactly the falling-edge cancellation we want.
 * The trailing [distinctUntilChanged] collapses the suppressed flicker so collectors see no change.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun Flow<Boolean>.debounceFallingEdge(window: Duration): Flow<Boolean> =
    // Leading distinctUntilChanged avoids cancelling the in-flight transformLatest block on equal
    // consecutive inputs (e.g. rapid identical OS capability pings).
    distinctUntilChanged()
        .transformLatest { connected ->
            if (connected) {
                emit(true)
            } else {
                delay(window)
                emit(false)
            }
        }
        // Collapses a suppressed true→false→true flicker to no downstream change.
        .distinctUntilChanged()
