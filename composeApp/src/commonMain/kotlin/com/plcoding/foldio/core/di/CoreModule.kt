package com.plcoding.foldio.core.di

import com.plcoding.foldio.core.data.coroutines.StandardDispatcherProvider
import com.plcoding.foldio.core.data.network.createHttpClient
import com.plcoding.foldio.core.database.DatabaseFactory
import com.plcoding.foldio.core.database.FoldioDatabase
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import org.koin.dsl.module

val coreModule = module {
    single<DispatcherProvider> { StandardDispatcherProvider }

    single<HttpClient> { createHttpClient() }

    single<FoldioDatabase> { get<DatabaseFactory>().create().build() }

    single { get<FoldioDatabase>().remoteKeysDao() }

    single<CoroutineScope> {
        val dispatchers = get<DispatcherProvider>()
        CoroutineScope(SupervisorJob() + dispatchers.io)
    }
}
