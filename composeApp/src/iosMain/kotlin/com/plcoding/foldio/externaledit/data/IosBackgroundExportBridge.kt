package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.auth.di.ApplicationScopeQualifier
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.koin.mp.KoinPlatformTools

/**
 * Swift → Kotlin entry point for the #298 export's FOREGROUND resume, called from
 * iOSApp.swift on `scenePhase == .active` (flat `IosBackgroundExportBridgeKt.resumeExports`
 * surface). The background-relaunch completion delivery
 * (`handleEventsForBackgroundURLSession`) now routes through the identifier-keyed
 * [com.plcoding.foldio.core.data.transfer.handleEvents] bridge instead.
 */

/** Foreground resume scan — finish interrupted exports. Fire-and-forget. */
fun resumeExports() {
    val koin = KoinPlatformTools.defaultContext().getOrNull() ?: return
    val engine = koin.get<IosExportEngine>()
    val dispatchers = koin.get<DispatcherProvider>()
    // Owned, cancellable application scope from Koin — never a floating GlobalScope.
    val scope = koin.get<CoroutineScope>(qualifier = ApplicationScopeQualifier)
    scope.launch(dispatchers.io) {
        engine.resumeInterrupted()
    }
}
