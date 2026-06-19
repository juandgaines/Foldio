package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.auth.di.ApplicationScopeQualifier
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.koin.mp.KoinPlatformTools

/**
 * Swift → Kotlin entry points for the #298 background-URLSession export, called from
 * iOSApp.swift's AppDelegate (flat `IosBackgroundExportBridgeKt.*` surface):
 * [handleEvents] adopts a relaunch's background-download events (verify our identifier,
 * eagerly recreate the same-identifier session so its delegate is wired before iOS
 * delivers the queued callbacks, stash the completion handler); [resumeExports] finishes
 * interrupted exports on foreground.
 */

private const val BRIDGE_TAG = "ExportBridge"

/**
 * Adopt a relaunch's background-URLSession events. Returns `true` if the
 * [identifier] is ours (the caller may still call the handler later via the
 * delegate); `false` (and does nothing) if it belongs to another session.
 */
fun handleEvents(identifier: String, completionHandler: () -> Unit): Boolean {
    if (identifier != IosExportUrlSession.SESSION_IDENTIFIER) return false
    val koin = KoinPlatformTools.defaultContext().getOrNull() ?: run {
        // Graph not ready — invoke the handler so iOS doesn't hang waiting.
        completionHandler()
        return true
    }
    val urlSession = koin.get<IosExportUrlSession>()
    val logger = koin.get<FoldioLogger>()
    logger.info(tag = BRIDGE_TAG, message = "handleEvents: adopting background export session")
    // Eager recreation: ensure the same-identifier session + its delegate exist
    // BEFORE iOS delivers the queued completion callbacks.
    urlSession.ensureSession()
    urlSession.setPendingCompletionHandler(completionHandler)
    return true
}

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
