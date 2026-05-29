package com.plcoding.foldio.deviceinfo.domain

/**
 * Platform-specific device information provider.
 *
 * Contract:
 * - [getDeviceInfo] returns current device details from the OS
 * - Must be safe to call from any thread
 * - Never throws — returns best-effort values ("Unknown" if unavailable)
 *
 * Modelled as an interface (not `expect class`) so platform impls can be
 * faked in commonTest without an actual UIKit/Android runtime — the upload
 * repository depends on this contract directly to stamp `deviceName` onto
 * each completed upload (Fix-1, file-versioning device-test triage).
 *
 * Platform bindings:
 *  - Android — `AndroidDeviceInfoProvider` (Build.MANUFACTURER + MODEL).
 *  - iOS — `IosDeviceInfoProvider` (UIDevice.current.name).
 */
interface DeviceInfoProvider {
    fun getDeviceInfo(): DeviceInfo
}
