package com.plcoding.foldio.deviceinfo.domain

import android.os.Build
import java.util.Locale

class AndroidDeviceInfoProvider : DeviceInfoProvider {
    override fun getDeviceInfo(): DeviceInfo {
        // Build.MANUFACTURER ships lowercase on many OEM images
        // ("samsung", "xiaomi"). Title-case it so the file-versioning row
        // reads "Samsung SM-G998B" rather than "samsung SM-G998B" — the
        // model itself is OEM-supplied and we leave its casing intact.
        val rawManufacturer = Build.MANUFACTURER.orEmpty().trim()
        val manufacturer = rawManufacturer.replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString()
        }
        val model = Build.MODEL.orEmpty().trim()
        val deviceName = when {
            manufacturer.isEmpty() && model.isEmpty() -> "Unknown"
            manufacturer.isEmpty() -> model
            model.isEmpty() -> manufacturer
            // Many OEMs already prefix the model with the brand
            // ("Google Pixel 8 Pro"); avoid doubling it.
            model.startsWith(manufacturer, ignoreCase = true) -> model
            else -> "$manufacturer $model"
        }

        val release = Build.VERSION.RELEASE.orEmpty().ifEmpty { "Unknown" }

        return DeviceInfo(
            deviceName = deviceName,
            osVersion = "Android $release (API ${Build.VERSION.SDK_INT})",
            platformName = "Android",
        )
    }
}
