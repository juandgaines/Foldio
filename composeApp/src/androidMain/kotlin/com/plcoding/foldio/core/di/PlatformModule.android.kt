package com.plcoding.foldio.core.di

import com.plcoding.foldio.core.data.encryption.CryptoProvider
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.data.network.NetworkObserverImpl
import com.plcoding.foldio.core.database.DatabaseFactory
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module

actual val platformModule: Module = module {
    single { DatabaseFactory(androidContext()) }
    single { NetworkObserverImpl(androidContext()) } bind NetworkObserver::class
    single { CryptoProvider() }
}
