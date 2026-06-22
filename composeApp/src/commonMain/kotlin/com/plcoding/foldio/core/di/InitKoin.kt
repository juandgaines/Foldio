package com.plcoding.foldio.core.di

import com.plcoding.foldio.auth.di.authModule
import com.plcoding.foldio.conflicts.di.conflictsModule
import com.plcoding.foldio.core.data.network.ApiKeyProvider
import com.plcoding.foldio.core.data.network.DeviceIdProvider
import com.plcoding.foldio.core.data.network.StaticApiKeyProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.deviceinfo.di.deviceInfoModule
import com.plcoding.foldio.downloads.di.downloadsModule
import com.plcoding.foldio.externaledit.di.externalEditModule
import com.plcoding.foldio.filemanagement.di.fileManagementModule
import com.plcoding.foldio.home.di.homeModule
import com.plcoding.foldio.settings.di.settingsModule
import com.plcoding.foldio.sync.di.syncModule
import com.plcoding.foldio.upload.di.uploadModule
import com.plcoding.foldio.quotarecovery.di.quotaRecoveryModule
import com.plcoding.foldio.versioning.di.versioningModule
import org.koin.core.context.startKoin
import org.koin.dsl.KoinAppDeclaration
import org.koin.dsl.module
import org.koin.mp.KoinPlatformTools

/**
 * Initializes the Koin dependency injection graph for the entire application.
 *
 * Called once from each platform's entry point:
 * - Android: [com.plcoding.foldio.FoldioApplication.onCreate] passes `BuildConfig.DEBUG`
 * - iOS: MainViewController passes `Platform.isDebugBinary`
 *
 * iOS can re-invoke `MainViewController()` (e.g., during hot reload or when the scene
 * is recreated), which would cause `startKoin` to throw
 * `KoinApplicationAlreadyStartedException`. The `GlobalContext.getOrNull()` guard below
 * makes a second call a silent no-op instead of a crash.
 *
 * @param isDebug Whether this is a debug build. Drives verbose logging (HTTP bodies
 *                visible, chatty Kermit severity) vs release defaults (headers only,
 *                respecting AC-001-042). Defaults to false so release ships cleanly
 *                if somebody forgets to pass the flag.
 * @param config Optional platform-specific Koin configuration (e.g., androidContext on
 *               Android).
 */
fun initKoin(
    isDebug: Boolean = false,
    apiKey: String = "",
    config: KoinAppDeclaration? = null,
) {
    // Defensive guard: never double-start Koin. iOS in particular can call this more
    // than once when the Compose view controller is recreated. `KoinPlatformTools` is
    // the commonMain-accessible entry point in Koin 4.x (`GlobalContext` is JVM-only).
    if (KoinPlatformTools.defaultContext().getOrNull() != null) return

    startKoin {
        config?.invoke(this)
        modules(
            // Platform-provided flags that are available to every other module via Koin.
            module {
                single(IsDebugBuildQualifier) { isDebug }
                // feature/api-key-auth — the build-time API key threaded in from each
                // platform's entry point. The shared HTTP client reads it once per
                // request via the `defaultRequest` block.
                single<ApiKeyProvider> { StaticApiKeyProvider(apiKey) }
            },
            coreModule,
            platformModule,
            deviceInfoModule,
            authModule,
            fileManagementModule,
            homeModule,
            conflictsModule,
            syncModule,
            uploadModule,
            // Program scaffold (ADR-018/019/020) — empty until each feature fills it.
            settingsModule,
            downloadsModule,
            externalEditModule,
            // [FUTURE-PHASE] STUB — empty scaffold registered so DI compiles
            // today. Filled in by the Versioning feature pipeline run.
            versioningModule,
            // #299 — quota-exceeded upload recovery (storage-full dialog +
            // active-uploads sheet over the file browser).
            quotaRecoveryModule,
        )
    }
    // Wave 3: the SSE event dispatcher binds `SyncRepository.events` to cache
    // invalidation + session-revoke handling for the lifetime of the process. Its
    // collector launches in the dispatcher's `init {}` block; the `createdAtStart`
    // flag on the Koin definition (see `syncModule`) ensures the dispatcher is
    // constructed during module loading — before any UI appears — so events are
    // never dropped between navigations (AC-006-030..053).

    // Boot log for multi-device test correlation. Mirrors the same
    // device identity the backend will receive on every request via the
    // X-Device-Id / X-App-Platform headers. With this one line in the
    // client log, the developer can read off the deviceId once at boot
    // and grep both client + backend logs for the same prefix.
    runCatching {
        val koin = KoinPlatformTools.defaultContext().get()
        val provider = koin.get<DeviceIdProvider>()
        val logger = koin.get<FoldioLogger>()
        logger.info(
            tag = "Foldio",
            message = "boot deviceId=${provider.deviceId().take(8)} platform=${provider.platform.wireValue} isDebug=$isDebug",
        )
    }
}
