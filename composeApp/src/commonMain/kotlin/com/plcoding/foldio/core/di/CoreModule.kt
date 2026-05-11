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
            // Schema reset to v1 (2026-05-11). Any existing v2/v3/v4 install gets its
            // local cache wiped — fresh download from /files on next launch. This is
            // intentional: pre-R3 builds shipped with diverging schema chains and a
            // partially-applied v4 from the in-flight R3 branch was crashing real devices.
            // Re-enable migrations starting with v1 → v2 the next time a schema change ships.
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()
    }

    single { get<FoldioDatabase>().remoteKeysDao() }

    single<CoroutineScope> {
        val dispatchers = get<DispatcherProvider>()
        CoroutineScope(SupervisorJob() + dispatchers.io)
    }
}
