package com.plcoding.foldio.deviceinfo.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.deviceinfo.domain.DeviceInfoProvider
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class DeviceInfoViewModel(
    private val deviceInfoProvider: DeviceInfoProvider
) : ViewModel() {

    private val eventChannel = Channel<DeviceInfoEvent>()
    val events = eventChannel.receiveAsFlow()

    private val _state = MutableStateFlow(DeviceInfoState())
    val state = _state
        .onStart { loadDeviceInfo() }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000L),
            DeviceInfoState()
        )

    fun onAction(action: DeviceInfoAction) {
        when (action) {
            DeviceInfoAction.LoadDeviceInfo -> loadDeviceInfo()
        }
    }

    private fun loadDeviceInfo() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            val info = deviceInfoProvider.getDeviceInfo()
            _state.update {
                it.copy(
                    deviceInfo = info,
                    isLoading = false
                )
            }
        }
    }
}
