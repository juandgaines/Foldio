package com.plcoding.foldio.deviceinfo.presentation

import com.plcoding.foldio.deviceinfo.domain.DeviceInfo

data class DeviceInfoState(
    val deviceInfo: DeviceInfo? = null,
    val isLoading: Boolean = false
)
