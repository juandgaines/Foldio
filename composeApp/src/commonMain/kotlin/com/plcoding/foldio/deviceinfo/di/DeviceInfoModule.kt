package com.plcoding.foldio.deviceinfo.di

import com.plcoding.foldio.deviceinfo.presentation.DeviceInfoViewModel
import org.koin.dsl.module

/**
 * `DeviceInfoProvider` itself is bound platform-side:
 *  - `PlatformModule.android.kt` → `AndroidDeviceInfoProvider`
 *  - `PlatformModule.ios.kt` → `IosDeviceInfoProvider`
 *
 * Modelled as an interface (rather than `expect class`) so commonTest can
 * fake it; see `UploadRepositoryImplTest.FakeDeviceInfoProvider`.
 */
val deviceInfoModule = module {
    factory { DeviceInfoViewModel(get()) }
}
