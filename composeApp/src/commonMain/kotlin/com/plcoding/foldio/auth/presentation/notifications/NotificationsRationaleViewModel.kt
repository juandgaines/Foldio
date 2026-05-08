package com.plcoding.foldio.auth.presentation.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.notifications.NotificationsPermission
import com.plcoding.foldio.notifications.NotificationsRationalePreferences
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * ViewModel for [NotificationsRationaleScreen]. Routes both CTAs through
 * `markRationaleSeen()` so the screen never shows again, and on Allow also
 * fires the platform permission request.
 */
class NotificationsRationaleViewModel(
    private val permission: NotificationsPermission,
    private val preferences: NotificationsRationalePreferences,
) : ViewModel() {

    private val _state = MutableStateFlow(NotificationsRationaleState())
    val state = _state.asStateFlow()

    private val eventChannel = Channel<NotificationsRationaleEvent>()
    val events = eventChannel.receiveAsFlow()

    fun onStart() {
        // Skip the rationale entirely if the OS already says permission is
        // granted (e.g. user re-installed and the OS-level setting is still
        // active). This is a single-shot screen so we just dismiss.
        viewModelScope.launch {
            if (permission.isGranted()) {
                preferences.markRationaleSeen()
                eventChannel.send(NotificationsRationaleEvent.Dismissed)
            }
        }
    }

    fun onAction(action: NotificationsRationaleAction) {
        when (action) {
            NotificationsRationaleAction.OnAllowClick -> {
                viewModelScope.launch {
                    _state.update { it.copy(isRequesting = true) }
                    runCatching { permission.request() }
                    preferences.markRationaleSeen()
                    _state.update { it.copy(isRequesting = false) }
                    eventChannel.send(NotificationsRationaleEvent.Dismissed)
                }
            }
            NotificationsRationaleAction.OnNotNowClick -> {
                viewModelScope.launch {
                    preferences.markRationaleSeen()
                    eventChannel.send(NotificationsRationaleEvent.Dismissed)
                }
            }
        }
    }
}
