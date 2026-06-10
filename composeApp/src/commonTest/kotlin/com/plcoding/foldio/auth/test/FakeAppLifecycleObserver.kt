package com.plcoding.foldio.auth.test

import com.plcoding.foldio.core.data.lifecycle.AppLifecycleObserver
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Test fake for [AppLifecycleObserver] backed by a [MutableStateFlow].
 *
 * Tests flip [setInForeground] to simulate the app moving to the background / returning to the
 * foreground and assert that the realtime sync gate tears down / re-establishes the SSE connection.
 * Mirrors [FakeNetworkObserver].
 */
class FakeAppLifecycleObserver(
    initial: Boolean = true,
) : AppLifecycleObserver {

    private val _isInForeground = MutableStateFlow(initial)
    override val isInForeground: Flow<Boolean> = _isInForeground

    fun setInForeground(inForeground: Boolean) {
        _isInForeground.value = inForeground
    }
}
