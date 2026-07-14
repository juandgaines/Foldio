package com.plcoding.foldio.core.data.transfer

import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.core.logging.bgLog
import org.koin.mp.KoinPlatformTools

/**
 * Swift → Kotlin entry point for `application(_:handleEventsForBackgroundURLSession:)` (from the
 * AppDelegate). ONE method routes a relaunch's background-session events to the owning
 * [IosTransferSession] by identifier, so adding the download / upload sessions is zero bridge
 * change — each feature just registers its session in the DI graph.
 *
 * ARCH-001 (PR1 reviewer): the bridge used to hold a compile-time map keyed on the concrete
 * `externaledit...IosExportUrlSession` — a `core.data.transfer` → feature edge. Now it resolves the
 * owning session GENERICALLY via `koin.getAll<IosTransferSession>()` filtered on `sessionIdentifier`,
 * so core names no concrete feature type. Each feature binds its session `bind IosTransferSession::class`.
 * Eagerly recreates the same-identifier session (delegate wired) BEFORE iOS delivers the queued
 * callbacks, then stashes the completion handler.
 */

private const val BRIDGE_TAG = "TransferBridge"

/**
 * Adopt a relaunch's background-URLSession events. Returns `true` if the [identifier] is one
 * of ours (the caller may still see the handler invoked later via the delegate); `false`
 * (and does nothing) if it belongs to no registered session — the Swift caller must then
 * invoke the handler itself so iOS never hangs.
 */
fun handleEvents(identifier: String, completionHandler: () -> Unit): Boolean {
    bgLog("handleEvents ENTER identifier=$identifier")
    // Graph not ready — we can't route generically, so satisfy iOS directly. Since the AppDelegate
    // now starts Koin in `didFinishLaunchingWithOptions` (which precedes this callback on EVERY
    // launch, including a background relaunch), this branch should no longer be hit on device; it
    // stays as a defensive fallback. When hit, the row stays DOWNLOADING and the foreground resume
    // scan restarts it once the graph exists.
    val koin = KoinPlatformTools.defaultContext().getOrNull() ?: run {
        bgLog("handleEvents KOIN-NOT-READY identifier=$identifier -> invoke handler + defer to foreground scan")
        completionHandler()
        return true
    }
    bgLog("handleEvents KOIN-READY identifier=$identifier")
    val sessions = koin.getAll<IosTransferSession>().filter { it.sessionIdentifier == identifier }
    val session = sessions.firstOrNull() ?: return false
    val logger = koin.get<FoldioLogger>()
    // NOTE-001 (PR1 reviewer): a duplicate identifier means two features fight over the same
    // background session — a wiring bug. Surface it loudly; the first still wins so iOS never hangs.
    if (sessions.size > 1) {
        logger.error(
            tag = BRIDGE_TAG,
            message = "duplicate sessionIdentifier '$identifier' resolves to ${sessions.size} sessions — using first",
        )
    }
    logger.info(tag = BRIDGE_TAG, message = "handleEvents: adopting background session $identifier")
    // Eager recreation: ensure the same-identifier session + its delegate exist BEFORE iOS
    // delivers the queued completion callbacks.
    session.ensureSession()
    session.setPendingCompletionHandler(completionHandler)
    bgLog("handleEvents SESSION-REBUILT identifier=$identifier delegate wired, awaiting callbacks")
    return true
}
