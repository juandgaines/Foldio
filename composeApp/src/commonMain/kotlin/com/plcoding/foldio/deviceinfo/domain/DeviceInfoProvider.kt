package com.plcoding.foldio.deviceinfo.domain

/**
 * Platform-specific device information provider.
 *
 * Contract:
 * - getDeviceInfo() returns current device details from the OS
 * - Must be safe to call from any thread
 * - Never throws -- returns best-effort values ("Unknown" if unavailable)
 */
expect class DeviceInfoProvider() {
    fun getDeviceInfo(): DeviceInfo
}
