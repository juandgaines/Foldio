package com.plcoding.foldio.auth.presentation.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.notifications.NotificationsRationalePreferences
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * VM for [NotificationsRationaleScreen].
 *
 * The actual OS permission request is driven from the Composable layer via
 * MoKo Permissions — the controller needs to bind to the host Activity / view
 * lifecycle, which a ViewModel cannot do. The VM is responsible for:
 *  - tracking the in-flight state for the loading spinner on the CTA,
 *  - persisting the "rationale seen" pref so the screen shows once,
 *  - emitting a [NotificationsRationaleEvent.RequestPermission] one-shot so
 *    the Composable can call `controller.providePermission(...)`.
 *
 * On either CTA the VM marks the rationale seen and emits Dismissed; the
 * screen returns to the back stack via [NotificationsRationaleEvent.Dismissed].
 */
class NotificationsRationaleViewModel(
    private val preferences: NotificationsRationalePreferences,
) : ViewModel() {

    private val _state = MutableStateFlow(NotificationsRationaleState())
    val state = _state.asStateFlow()

    private val eventChannel = Channel<NotificationsRationaleEvent>()
    val events = eventChannel.receiveAsFlow()

    fun onAction(action: NotificationsRationaleAction) {
        when (action) {
            NotificationsRationaleAction.OnAllowClick -> {
                _state.update { it.copy(isRequesting = true) }
                viewModelScope.launch {
                    eventChannel.send(NotificationsRationaleEvent.RequestPermission)
                }
            }
            NotificationsRationaleAction.OnNotNowClick -> {
                viewModelScope.launch {
                    preferences.markRationaleSeen()
                    eventChannel.send(NotificationsRationaleEvent.Dismissed)
                }
            }
            is NotificationsRationaleAction.OnPermissionResult -> {
                viewModelScope.launch {
                    preferences.markRationaleSeen()
                    _state.update { it.copy(isRequesting = false) }
                    eventChannel.send(NotificationsRationaleEvent.Dismissed)
                }
            }
        }
    }
}
