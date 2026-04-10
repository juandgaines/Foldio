package com.plcoding.foldio.core.di

import com.plcoding.foldio.deviceinfo.di.deviceInfoModule
import org.koin.core.context.startKoin
import org.koin.dsl.KoinAppDeclaration
import org.koin.mp.KoinPlatformTools

/**
 * Initializes the Koin dependency injection graph for the entire application.
 *
 * Called once from each platform's entry point:
 * - Android: [com.plcoding.foldio.FoldioApplication.onCreate]
 * - iOS: MainViewController before creating the Compose UI
 *
 * iOS can re-invoke `MainViewController()` (e.g., during hot reload or when the scene
 * is recreated), which would cause `startKoin` to throw
 * `KoinApplicationAlreadyStartedException`. The [KoinPlatformTools] guard below makes
 * a second call a silent no-op instead of a crash. `KoinPlatformTools` is the
 * commonMain-accessible entry point in Koin 4.x (`GlobalContext` is JVM-only).
 *
 * @param config Optional platform-specific Koin configuration (e.g., androidContext on
 *               Android).
 */
fun initKoin(config: KoinAppDeclaration? = null) {
    // Defensive guard: never double-start Koin.
    if (KoinPlatformTools.defaultContext().getOrNull() != null) return

    startKoin {
        config?.invoke(this)
        modules(
            coreModule,
            platformModule,
            deviceInfoModule,
        )
    }
}
