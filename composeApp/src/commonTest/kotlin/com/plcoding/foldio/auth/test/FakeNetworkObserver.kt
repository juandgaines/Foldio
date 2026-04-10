package com.plcoding.foldio.auth.test

import com.plcoding.foldio.core.data.network.NetworkObserver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Test fake for [NetworkObserver] backed by a [MutableStateFlow].
 *
 * Tests flip [setConnected] to simulate network transitions and assert that
 * dependent ViewModels react accordingly (e.g. disabling the submit button when
 * the device goes offline per AC-001-053 / AC-001-054).
 *
 * Lives alongside the rest of the auth test doubles in [TestFakes.kt] — declared
 * in its own file only because it did not exist when that file was authored.
 */
class FakeNetworkObserver(
    initial: Boolean = true,
) : NetworkObserver {

    private val _isConnected = MutableStateFlow(initial)
    override val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    fun setConnected(connected: Boolean) {
        _isConnected.value = connected
    }
}
