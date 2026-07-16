package com.plcoding.foldio

import com.plcoding.foldio.core.data.IosAppDirectories
import com.plcoding.foldio.core.di.initKoin
import com.plcoding.foldio.core.logging.bgLog
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.Platform
import org.koin.mp.KoinPlatformTools
import platform.Foundation.NSBundle

/**
 * Idempotent Koin bootstrap callable from BOTH iOS entry points:
 *  - the Compose scene (`MainViewController`'s `configure {}`), and
 *  - the UIKit `AppDelegate.application(_:didFinishLaunchingWithOptions:)`.
 *
 * The AppDelegate call is the load-bearing one. iOS relaunches the app INTO THE BACKGROUND to
 * deliver background-`URLSession` completion events (`handleEventsForBackgroundURLSession`); on that
 * launch NO SwiftUI scene — and therefore no `MainViewController()` — is ever created. Previously
 * Koin was started only inside the scene's `configure {}`, so on a background relaunch the DI graph
 * did not exist: `IosBackgroundTransferBridge.handleEvents` hit its "graph not ready" early-return
 * and the finished download/upload was never promoted / marked COMPLETED / notified until the user
 * next foregrounded the app (which finally created the scene → started Koin → ran the resume scan).
 *
 * `didFinishLaunchingWithOptions` runs on EVERY launch (foreground and background), so starting Koin
 * here guarantees the graph — and the `createdAtStart` transfer engines that recreate the
 * same-identifier `URLSession` + delegate — exist before iOS delivers the queued callbacks.
 * `initKoin` is guarded by `GlobalContext.getOrNull()`, so the later foreground scene call is a
 * silent no-op (no double-start).
 */
@OptIn(ExperimentalNativeApi::class)
fun startKoinIfNeeded() {
    val alreadyStarted = KoinPlatformTools.defaultContext().getOrNull() != null
    bgLog("startKoinIfNeeded: alreadyStarted=$alreadyStarted")
    // BEFORE initKoin: the graph's DB / passphrase / DataStore singletons create files under
    // these roots, and `setResourceValue` throws if the node doesn't exist — so the dirs must
    // exist and be marked first (ADR-036). Idempotent + re-marks every launch, which is the
    // point: the backup xattr lives on the directory inode and vanishes silently if the dir
    // is ever deleted and recreated.
    IosAppDirectories.prepare()
    initKoin(
        isDebug = Platform.isDebugBinary,
        // TODO: wire an xcconfig / CI secret pipeline so prod iOS builds ship with a populated
        // `FoldioApiKey` plist entry.
        apiKey = (NSBundle.mainBundle.objectForInfoDictionaryKey("FoldioApiKey") as? String).orEmpty(),
    )
}
