package com.plcoding.foldio.core.data.lifecycle

import kotlinx.coroutines.flow.Flow

/**
 * Observes whether the application process is in the foreground.
 *
 * Platform implementations (see `AppLifecycleObserverImpl`):
 * - Android: [androidx.lifecycle.ProcessLifecycleOwner] + `LifecycleEventObserver` (ON_START / ON_STOP).
 * - iOS: `UIApplication` state + `NSNotificationCenter` (didBecomeActive / didEnterBackground …).
 *
 * [isInForeground] emits `true` while the app is at least visible/active and `false` once it has
 * fully backgrounded. Consumed by the realtime sync gate so the SSE socket is proactively closed in
 * the background and re-established (resuming via `Last-Event-ID`) when the app returns to the
 * foreground.
 *
 * Exposed as an interface so tests can substitute a fake backed by a
 * [MutableStateFlow][kotlinx.coroutines.flow.MutableStateFlow] without a platform context — mirrors
 * [com.plcoding.foldio.core.data.network.NetworkObserver].
 */
interface AppLifecycleObserver {
    val isInForeground: Flow<Boolean>
}
