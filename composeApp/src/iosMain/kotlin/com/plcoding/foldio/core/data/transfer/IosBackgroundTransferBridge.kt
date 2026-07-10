package com.plcoding.foldio.core.data.transfer

import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.externaledit.data.IosExportUrlSession
import org.koin.core.Koin
import org.koin.mp.KoinPlatformTools

/**
 * Swift → Kotlin entry point for `application(_:handleEventsForBackgroundURLSession:)`,
 * called from iOSApp.swift's AppDelegate (flat `IosBackgroundTransferBridgeKt.handleEvents`
 * surface). ONE method routes a relaunch's background-session events to the owning
 * [IosTransferSession] by identifier, so adding the download / upload sessions later is a
 * single [ROUTES] entry — no second app-delegate method.
 *
 * Preserves the exact discipline the export bridge already implemented: verify the
 * identifier is ours, eagerly recreate the same-identifier session so its delegate is wired
 * BEFORE iOS delivers the queued callbacks, then stash the completion handler for
 * `URLSessionDidFinishEventsForBackgroundURLSession` to invoke.
 */

private const val BRIDGE_TAG = "TransferBridge"

/**
 * Static routing table: URLSession identifier → how to resolve its owning session from Koin.
 * Kept as a compile-time map (not a mutable registry) so identifier membership is answerable
 * even before the Koin graph is built on a cold background relaunch. PR1 wires only export;
 * download / upload add their entry here.
 */
private val ROUTES: Map<String, (Koin) -> IosTransferSession> = mapOf(
    IosExportUrlSession.SESSION_IDENTIFIER to { koin -> koin.get<IosExportUrlSession>() },
)

/**
 * Adopt a relaunch's background-URLSession events. Returns `true` if the [identifier] is one
 * of ours (the caller may still see the handler invoked later via the delegate); `false`
 * (and does nothing) if it belongs to no registered session — the Swift caller must then
 * invoke the handler itself so iOS never hangs.
 */
fun handleEvents(identifier: String, completionHandler: () -> Unit): Boolean {
    val resolver = ROUTES[identifier] ?: return false
    val koin = KoinPlatformTools.defaultContext().getOrNull() ?: run {
        // Graph not ready — invoke the handler so iOS doesn't hang waiting.
        completionHandler()
        return true
    }
    val session = resolver(koin)
    val logger = koin.get<FoldioLogger>()
    logger.info(tag = BRIDGE_TAG, message = "handleEvents: adopting background session $identifier")
    // Eager recreation: ensure the same-identifier session + its delegate exist BEFORE iOS
    // delivers the queued completion callbacks.
    session.ensureSession()
    session.setPendingCompletionHandler(completionHandler)
    return true
}
