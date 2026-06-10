package com.plcoding.foldio.core.data.lifecycle

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationDidEnterBackgroundNotification
import platform.UIKit.UIApplicationState
import platform.UIKit.UIApplicationWillEnterForegroundNotification

/**
 * iOS [AppLifecycleObserver] driven by `UIApplication` state notifications.
 *
 * `didBecomeActive` / `willEnterForeground` → foreground; `didEnterBackground` → background.
 * The initial state is read from `UIApplication.applicationState` (Active **and** Inactive both
 * count as foreground — Inactive covers a pulled-down notification centre, Control Centre, or an
 * incoming-call overlay while the app itself is still on screen).
 *
 * Deliberately does NOT observe `willResignActive`: it fires on those same transient overlays
 * without the app actually backgrounding, which would tear down and re-establish the SSE socket on
 * every call banner / Siri sheet. `didEnterBackground` is the only confirmed-background signal.
 *
 * `UIApplication` access and observer registration must happen on the main thread, hence
 * `.flowOn(dispatchers.main)`.
 */
class AppLifecycleObserverImpl(
    dispatchers: DispatcherProvider,
) : AppLifecycleObserver {
    private val mainDispatcher = dispatchers.main

    override val isInForeground: Flow<Boolean> = callbackFlow {
        val state = UIApplication.sharedApplication.applicationState
        trySend(
            state == UIApplicationState.UIApplicationStateActive ||
                state == UIApplicationState.UIApplicationStateInactive,
        )

        val center = NSNotificationCenter.defaultCenter
        val mainQueue = NSOperationQueue.mainQueue

        // didBecomeActive + willEnterForeground both fire on a normal foreground return;
        // distinctUntilChanged below dedupes the double `true`.
        val foregroundNames = listOf(
            UIApplicationDidBecomeActiveNotification,
            UIApplicationWillEnterForegroundNotification,
        )

        val observers = foregroundNames.map { name ->
            center.addObserverForName(name, null, mainQueue) { trySend(true) }
        } + center.addObserverForName(
            UIApplicationDidEnterBackgroundNotification, null, mainQueue,
        ) { trySend(false) }

        awaitClose { observers.forEach { center.removeObserver(it) } }
    }
        .distinctUntilChanged()
        .flowOn(mainDispatcher)
}
