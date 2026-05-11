package com.plcoding.foldio.core.di

import com.plcoding.foldio.auth.data.AuthApiService
import com.plcoding.foldio.auth.data.token.installTokenInterceptor
import com.plcoding.foldio.auth.domain.SessionEventBus
import com.plcoding.foldio.auth.domain.SessionManager
import com.plcoding.foldio.core.domain.crypto.MasterKeyStore
import com.plcoding.foldio.core.data.coroutines.StandardDispatcherProvider
import com.plcoding.foldio.core.data.network.createHttpClient
import com.plcoding.foldio.core.database.DatabaseFactory
import com.plcoding.foldio.core.database.FoldioDatabase
import com.plcoding.foldio.core.database.MIGRATION_1_2
import com.plcoding.foldio.core.database.MIGRATION_2_3
import com.plcoding.foldio.core.database.MIGRATION_3_4
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.core.logging.KermitFoldioLogger
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import org.koin.core.qualifier.named
import org.koin.dsl.module

/** Koin qualifier for the platform-provided "is this a debug build" flag. */
val IsDebugBuildQualifier = named("isDebugBuild")

val coreModule = module {
    single<DispatcherProvider> { StandardDispatcherProvider }
    single<FoldioLogger> { KermitFoldioLogger() }

    // The shared authenticated HttpClient. The auth feature contributes SessionManager
    // and AuthApiService; the interceptor resolves AuthApiService lazily to break the
    // HttpClient -> AuthApiService -> HttpClient cycle.
    single<HttpClient> {
        createHttpClient(
            isDebug = get(IsDebugBuildQualifier),
            foldioLogger = get(),
        ) {
            installTokenInterceptor(
                sessionManager = get<SessionManager>(),
                sessionEventBus = get<SessionEventBus>(),
                masterKeyStore = get<MasterKeyStore>(),
                authApiServiceProvider = { get<AuthApiService>() },
            )
        }
    }

    single<FoldioDatabase> {
        get<DatabaseFactory>().create()
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
            .build()
    }

    single { get<FoldioDatabase>().remoteKeysDao() }

    single<CoroutineScope> {
        val dispatchers = get<DispatcherProvider>()
        CoroutineScope(SupervisorJob() + dispatchers.io)
    }
}
