package com.plcoding.foldio.deviceinfo.domain

import platform.UIKit.UIDevice

actual class DeviceInfoProvider {
    actual fun getDeviceInfo(): DeviceInfo {
        val device = UIDevice.currentDevice
        return DeviceInfo(
            deviceName = device.name,
            osVersion = "iOS ${device.systemVersion}",
            platformName = "iOS"
        )
    }
}
