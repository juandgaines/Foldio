package com.plcoding.foldio.core.di

import com.plcoding.foldio.deviceinfo.di.deviceInfoModule
import org.koin.core.context.startKoin
import org.koin.dsl.KoinAppDeclaration

/**
 * Initializes the Koin dependency injection graph for the entire application.
 *
 * Called once from each platform's entry point:
 * - Android: [com.plcoding.foldio.FoldioApplication.onCreate]
 * - iOS: MainViewController before creating the Compose UI
 *
 * @param config Optional platform-specific Koin configuration (e.g., androidContext on Android).
 */
fun initKoin(config: KoinAppDeclaration? = null) {
    startKoin {
        config?.invoke(this)
        modules(
            coreModule,
            platformModule,
            deviceInfoModule,
        )
    }
}
