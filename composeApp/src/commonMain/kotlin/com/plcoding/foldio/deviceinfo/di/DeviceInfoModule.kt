package com.plcoding.foldio.deviceinfo.di

import com.plcoding.foldio.deviceinfo.domain.DeviceInfoProvider
import com.plcoding.foldio.deviceinfo.presentation.DeviceInfoViewModel
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module

val deviceInfoModule = module {
    singleOf(::DeviceInfoProvider)
    factory { DeviceInfoViewModel(get()) }
}
