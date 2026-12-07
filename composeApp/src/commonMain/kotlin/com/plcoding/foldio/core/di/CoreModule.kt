package com.plcoding.foldio.core.di

import com.plcoding.foldio.auth.data.AuthApiService
import com.plcoding.foldio.auth.data.token.ForcedSessionTeardown
import com.plcoding.foldio.auth.data.token.TokenRefresher
import com.plcoding.foldio.auth.data.token.installTokenInterceptor
import com.plcoding.foldio.auth.domain.SessionEventBus
import com.plcoding.foldio.auth.domain.SessionManager
import com.plcoding.foldio.core.database.migrations.MIGRATION_1_2
import com.plcoding.foldio.core.database.migrations.MIGRATION_10_11
import com.plcoding.foldio.core.database.migrations.MIGRATION_11_12
import com.plcoding.foldio.core.database.migrations.MIGRATION_12_13
import com.plcoding.foldio.core.database.migrations.MIGRATION_13_14
import com.plcoding.foldio.core.database.migrations.MIGRATION_14_15
import com.plcoding.foldio.core.database.migrations.MIGRATION_15_16
import com.plcoding.foldio.core.database.migrations.MIGRATION_16_17
import com.plcoding.foldio.core.database.migrations.MIGRATION_17_18
import com.plcoding.foldio.core.database.migrations.MIGRATION_18_19
import com.plcoding.foldio.core.database.migrations.MIGRATION_9_10
import com.plcoding.foldio.core.database.migrations.MIGRATION_2_3
import com.plcoding.foldio.core.database.migrations.MIGRATION_3_4
import com.plcoding.foldio.core.database.migrations.MIGRATION_4_5
import com.plcoding.foldio.core.database.migrations.MIGRATION_7_8
import com.plcoding.foldio.core.database.migrations.MIGRATION_5_6
import com.plcoding.foldio.core.database.migrations.MIGRATION_8_9
import com.plcoding.foldio.core.database.migrations.MIGRATION_6_7
import com.plcoding.foldio.core.domain.crypto.BackgroundDekPreparer
import com.plcoding.foldio.core.domain.crypto.MasterKeyStore
import com.plcoding.foldio.core.data.coroutines.StandardDispatcherProvider
import com.plcoding.foldio.core.data.crypto.LocalDekSessionCleanup
import com.plcoding.foldio.core.data.network.createHttpClient
import com.plcoding.foldio.core.database.DatabaseFactory
import com.plcoding.foldio.core.database.FoldioDatabase
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.time.TimeProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.core.logging.KermitFoldioLogger
import com.plcoding.foldio.upload.domain.UploadRepository
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import org.koin.core.qualifier.named
import org.koin.dsl.module

/** Koin qualifier for the platform-provided "is this a debug build" flag. */
val IsDebugBuildQualifier = named("isDebugBuild")

val coreModule = module {
    single<DispatcherProvider> { StandardDispatcherProvider }
    single<FoldioLogger> { KermitFoldioLogger() }

    // Wall-clock source for time-dependent logic (e.g. AutoLockController's
    // backgrounded-elapsed math). Injected so tests can control it.
    single<TimeProvider> { TimeProvider { kotlin.time.Clock.System.now().toEpochMilliseconds() } }

    // Shared kotlinx.serialization Json configuration. Used directly by callers
    // that need to parse raw payloads outside Ktor's ContentNegotiation pipeline
    // (e.g. `KtorSyncRepository.parseToDomain` reading SSE event `data` strings).
    // The HttpClient's ContentNegotiation has its own equivalent config — they
    // could be unified in a future refactor, but for now this is the only shared
    // binding consumers can inject.
    single<Json> {
        Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
    }

    // Shared refresh-token pipeline. Single source of truth for the
    // `POST /auth/refresh` -> persist -> emit-SessionEvent flow, called from
    // BOTH the REST 401 path (TokenInterceptor) and the SSE 401/403 path
    // (KtorSyncRepository).
    single {
        TokenRefresher(
            sessionManager = get<SessionManager>(),
            sessionEventBus = get<SessionEventBus>(),
            authApiServiceProvider = { get<AuthApiService>() },
            forcedSessionTeardown = get(),
        )
    }

    // ADR-038 — shared by the forced-logout routes (TokenRefresher, SSE SESSION_REVOKED,
    // terminal SSE 401/403) so every one of them invalidates localDeks.
    single {
        ForcedSessionTeardown(
            sessionManager = get<SessionManager>(),
            masterKeyStore = get<MasterKeyStore>(),
            // Lazy: breaks the HttpClient ↔ UploadApiService ↔ UploadRepository cycle;
            // resolved only on the rare forced-logout path.
            uploadRepository = lazy { get<UploadRepository>() },
            localDekCleanup = get<LocalDekSessionCleanup>(),
            logger = get(),
        )
    }

    // The shared authenticated HttpClient. The auth feature contributes SessionManager
    // and AuthApiService; the interceptor delegates token refresh to TokenRefresher
    // (which resolves AuthApiService lazily to break the
    // HttpClient -> AuthApiService -> HttpClient cycle).
    single<HttpClient> {
        createHttpClient(
            isDebug = get(IsDebugBuildQualifier),
            foldioLogger = get(),
            deviceIdProvider = get(),
            apiKeyProvider = get(),
        ) {
            installTokenInterceptor(
                sessionManager = get<SessionManager>(),
                tokenRefresher = get<TokenRefresher>(),
            )
        }
    }

    single<FoldioDatabase> {
        get<DatabaseFactory>().create()
            .addMigrations(
                MIGRATION_1_2,
                MIGRATION_2_3,
                MIGRATION_3_4,
                MIGRATION_4_5,
                MIGRATION_5_6,
                MIGRATION_6_7,
                MIGRATION_7_8,
                MIGRATION_8_9,
                MIGRATION_9_10,
                MIGRATION_10_11,
                MIGRATION_11_12,
                MIGRATION_12_13,
                MIGRATION_13_14,
                MIGRATION_14_15,
                MIGRATION_15_16,
                MIGRATION_16_17,
                MIGRATION_17_18,
                MIGRATION_18_19,
            )
            // NB: do NOT add `.fallbackToDestructiveMigration(...)` here. With
            // `items` and `conflicts` populated post-Wave 2/3, `recent_searches`
            // holding user-typed history (W6), and the R5.1 `pending_uploads`
            // table now carrying in-flight upload sessions (resume on cold
            // restart), a destructive fallback would silently drop synced user
            // data + an in-progress upload — contradicting CLAUDE.md
            // §Reliability ("Never show blank screen for previously loaded
            // data"). If a future build introduces a v1→vN skip path, write a
            // composite `MIGRATION_1_N` instead.
            .build()
    }

    single { get<FoldioDatabase>().remoteKeysDao() }

    // ADR-038: foreground half of export / save-back; LocalDekSealer is bound per platform.
    single { BackgroundDekPreparer(vault = get(), sealer = get(), chunkCipher = get()) }
    // Injected into AuthRepositoryImpl and ForcedSessionTeardown (not bound as a participant)
    // so it runs after Workers are cancelled.
    single { LocalDekSessionCleanup(sealer = get(), externalEditKeyDao = get(), logger = get()) }

    // Shared core storage API (Phase 6c, PR #125): single Ktor client for
    // GET /storage/usage used by Settings + Home + File Management. Replaces
    // the per-feature `singleOf(::StorageApiService)` that used to live in
    // FileManagementModule and forced Settings to import a sibling feature's
    // FileRepository to read storage usage.
    single { com.plcoding.foldio.core.data.storage.StorageApiService(httpClient = get()) }

    single<CoroutineScope> {
        val dispatchers = get<DispatcherProvider>()
        CoroutineScope(SupervisorJob() + dispatchers.io)
    }
}
