package com.plcoding.foldio.deviceinfo.domain

import android.os.Build

actual class DeviceInfoProvider {
    actual fun getDeviceInfo(): DeviceInfo {
        val manufacturer = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        val deviceName = listOf(manufacturer, model)
            .filter { it.isNotEmpty() }
            .joinToString(" ")
            .ifEmpty { "Unknown" }

        val release = Build.VERSION.RELEASE.orEmpty().ifEmpty { "Unknown" }

        return DeviceInfo(
            deviceName = deviceName,
            osVersion = "Android $release (API ${Build.VERSION.SDK_INT})",
            platformName = "Android"
        )
    }
}
