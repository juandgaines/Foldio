package com.plcoding.foldio.core.data.lifecycle

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn

/**
 * Android [AppLifecycleObserver] backed by [ProcessLifecycleOwner] — the app-wide (not Activity)
 * lifecycle, so configuration changes and Activity hops do not register as background.
 * (`ProcessLifecycleOwner` is auto-initialised by the `lifecycle-process` androidx.startup
 * initializer — no manual wiring in the Application class.)
 *
 * `ON_START` → foreground, `ON_STOP` → background. The observer must be added/removed and the
 * current state read on the **main thread**, hence `.flowOn(dispatchers.main)`.
 */
class AppLifecycleObserverImpl(
    dispatchers: DispatcherProvider,
) : AppLifecycleObserver {
    private val mainDispatcher = dispatchers.main

    override val isInForeground: Flow<Boolean> = callbackFlow {
        val lifecycle = ProcessLifecycleOwner.get().lifecycle
        trySend(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> trySend(true)
                Lifecycle.Event.ON_STOP -> trySend(false)
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        awaitClose { lifecycle.removeObserver(observer) }
    }
        .distinctUntilChanged()
        .flowOn(mainDispatcher)
}
