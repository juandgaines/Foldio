package com.plcoding.foldio.core.di

import com.plcoding.foldio.auth.di.authModule
import com.plcoding.foldio.deviceinfo.di.deviceInfoModule
import com.plcoding.foldio.filemanagement.di.fileManagementModule
import com.plcoding.foldio.sync.data.SyncEventDispatcher
import com.plcoding.foldio.sync.di.syncModule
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
    config: KoinAppDeclaration? = null,
) {
    // Defensive guard: never double-start Koin. iOS in particular can call this more
    // than once when the Compose view controller is recreated. `KoinPlatformTools` is
    // the commonMain-accessible entry point in Koin 4.x (`GlobalContext` is JVM-only).
    if (KoinPlatformTools.defaultContext().getOrNull() != null) return

    val koinApp = startKoin {
        config?.invoke(this)
        modules(
            // Platform-provided flags that are available to every other module via Koin.
            module {
                single(IsDebugBuildQualifier) { isDebug }
            },
            coreModule,
            platformModule,
            deviceInfoModule,
            authModule,
            fileManagementModule,
            syncModule,
        )
    }

    // Start the Wave 3 SSE event dispatcher. It binds `SyncRepository.events` to
    // cache invalidation + session-revoke handling for the lifetime of the process.
    // Doing this in `initKoin` (and not lazily from a ViewModel) is deliberate:
    //   - the dispatcher must survive every screen transition and VM teardown so
    //     SSE bursts can't be dropped between navigations (AC-006-030..053)
    // `start()` is idempotent; the guard at the top makes iOS double-init a no-op.
    koinApp.koin.get<SyncEventDispatcher>().start()
}
