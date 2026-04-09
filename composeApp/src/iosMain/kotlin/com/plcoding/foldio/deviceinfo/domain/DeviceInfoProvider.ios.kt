package com.plcoding.foldio.deviceinfo.domain

import platform.UIKit.UIDevice

actual class DeviceInfoProvider {
    actual fun getDeviceInfo(): DeviceInfo {
        return try {
            val device = UIDevice.currentDevice
            DeviceInfo(
                deviceName = device.name,
                osVersion = "iOS ${device.systemVersion}",
                platformName = "iOS"
            )
        } catch (_: Exception) {
            DeviceInfo(
                deviceName = "Unknown",
                osVersion = "Unknown",
                platformName = "iOS"
            )
        }
    }
}
