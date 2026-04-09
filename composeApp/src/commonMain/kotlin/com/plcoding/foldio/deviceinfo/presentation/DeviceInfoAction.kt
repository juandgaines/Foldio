package com.plcoding.foldio.deviceinfo.presentation

sealed interface DeviceInfoAction {
    data object LoadDeviceInfo : DeviceInfoAction
}
