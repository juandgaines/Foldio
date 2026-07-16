import SwiftUI
import BackgroundTasks
import UserNotifications
import ComposeApp

/**
 * AppDelegate for UIKit lifecycle hooks SwiftUI's `App` can't express (#298):
 *
 *  - `application(_:handleEventsForBackgroundURLSession:completionHandler:)` —
 *    iOS relaunches the app (possibly into the background) when a Foldio background
 *    URLSession finishes. We forward to Kotlin's identifier-routed bridge
 *    (`IosBackgroundTransferBridgeKt.handleEvents`) which dispatches by identifier to the
 *    owning session, eagerly recreates the same-identifier session (so its delegate is
 *    wired before the queued completion callbacks arrive), and stashes `completionHandler`
 *    to call from `urlSessionDidFinishEventsForBackgroundURLSession`.
 *  - `UNUserNotificationCenter` delegate set in `didFinishLaunching` so the
 *    export's completion banner can show even while the app is foregrounded.
 */
class AppDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {

    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        // Start the Koin DI graph on EVERY launch — including a BACKGROUND relaunch, where iOS
        // wakes the app to deliver background-URLSession completion events and NO SwiftUI scene (hence
        // no MainViewController) is ever created. Without this, the graph existed only after the user
        // foregrounded, so handleEventsForBackgroundURLSession below early-returned and the finished
        // transfer was never promoted/COMPLETED/notified until the next foreground resume scan.
        // `startKoinIfNeeded` is idempotent (guarded by GlobalContext.getOrNull), so the scene's
        // configure {} call remains a safe no-op.
        NSLog("[FoldioBG] AppDelegate didFinishLaunching -> startKoinIfNeeded (state=\(application.applicationState.rawValue))")
        IosKoinBootstrapKt.startKoinIfNeeded()

        // Must be set before launch finishes so foreground banners present.
        UNUserNotificationCenter.current().delegate = self
        return true
    }

    func application(
        _ application: UIApplication,
        handleEventsForBackgroundURLSession identifier: String,
        completionHandler: @escaping () -> Void
    ) {
        // Hand the relaunch's background-session events to Kotlin's identifier-routed
        // bridge. If the identifier matches no registered session, Kotlin returns false
        // and we must still satisfy iOS by calling the handler ourselves.
        NSLog("[FoldioBG] AppDelegate handleEventsForBackgroundURLSession identifier=\(identifier)")
        // Defensive: guarantee the graph exists before routing (didFinishLaunching normally runs
        // first, but the ordering guarantee is worth belt-and-suspenders here — it's idempotent).
        IosKoinBootstrapKt.startKoinIfNeeded()
        let adopted = IosBackgroundTransferBridgeKt.handleEvents(
            identifier: identifier,
            completionHandler: completionHandler
        )
        NSLog("[FoldioBG] AppDelegate handleEvents adopted=\(adopted) identifier=\(identifier)")
        if !adopted {
            completionHandler()
        }
    }

    // Show the export completion banner even when the app is in the foreground.
    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification,
        withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void
    ) {
        completionHandler([.banner, .sound])
    }
}

@main
struct iOSApp: App {

    @UIApplicationDelegateAdaptor(AppDelegate.self) var appDelegate
    @Environment(\.scenePhase) private var scenePhase

    // BGTaskScheduler requires identifiers to be registered BEFORE
    // application:didFinishLaunchingWithOptions: returns (Apple BGTask
    // contract). SwiftUI's App initializer runs at that point — registering
    // here, rather than in a `.task` modifier on the scene, guarantees we
    // beat the cutoff. Identifier MUST match `Info.plist`'s
    // `BGTaskSchedulerPermittedIdentifiers` entry and the Kotlin-side
    // `IosBackgroundUploadScheduler.TASK_IDENTIFIER`.
    //
    // Upgraded to BGContinuedProcessingTask (iOS 26+) after the minSdk
    // bump from 18.2 → 26.0. The new task type surfaces upload progress
    // in Control Center / the Live Activity rail via title + subtitle the
    // Kotlin handler sets on the task, replacing the silent
    // BGProcessingTask we shipped in R5.2c.
    init() {
        BGTaskScheduler.shared.register(
            forTaskWithIdentifier: "com.plcoding.foldio.upload",
            using: nil
        ) { task in
            guard let continuedTask = task as? BGContinuedProcessingTask else {
                task.setTaskCompleted(success: false)
                return
            }
            UploadBGTaskHandlerKt.handleUploadBackgroundTask(task: continuedTask)
        }

        // ADR-026 §7 — daily warm-cache sweep BGAppRefreshTask. Same
        // contract as the upload registration above (identifiers MUST
        // match Info.plist and the Kotlin-side
        // `EditEnvelopeBGTaskHandler.TASK_IDENTIFIER`). Unlike the upload
        // task, this one is silent — no Control Center surface, no Live
        // Activity — because periodic cache cleanup is not a user-facing
        // operation.
        BGTaskScheduler.shared.register(
            forTaskWithIdentifier: "com.plcoding.foldio.editEnvelopeSweep",
            using: nil
        ) { task in
            guard let refreshTask = task as? BGAppRefreshTask else {
                task.setTaskCompleted(success: false)
                return
            }
            EditEnvelopeBGTaskHandler.shared.handle(task: refreshTask)
        }

        // W5b PR4 — silent offline-download drain BGProcessingTask. Like the
        // editEnvelope sweep above (and unlike the upload task), this is a
        // silent BGProcessingTask — no Control Center surface — because
        // "Available offline" is a fire-and-forget pre-fetch. Identifiers MUST
        // match Info.plist's `BGTaskSchedulerPermittedIdentifiers` and the
        // Kotlin-side `IosBackgroundDownloadScheduler.TASK_IDENTIFIER`.
        BGTaskScheduler.shared.register(
            forTaskWithIdentifier: "com.plcoding.foldio.downloadFetch",
            using: nil
        ) { task in
            guard let processingTask = task as? BGProcessingTask else {
                task.setTaskCompleted(success: false)
                return
            }
            IosDownloadBGTaskHandlerKt.handleDownloadBackgroundTask(task: processingTask)
        }

        // Download progress PILL — BGContinuedProcessingTask (iOS 26+). Unlike the
        // silent downloadFetch wake above, this one surfaces a Control Center /
        // Dynamic Island pill while an "Available offline" transfer runs. It is a
        // progress OBSERVER: the bytes are carried by the background URLSession
        // (nsurlsessiond); the Kotlin handler only reflects that transfer's live
        // progress into task.progress + updateTitle. Submitted from the foreground
        // enqueue path in IosBackgroundDownloadScheduler. Identifier MUST match
        // Info.plist and IosBackgroundDownloadScheduler.PILL_TASK_IDENTIFIER.
        BGTaskScheduler.shared.register(
            forTaskWithIdentifier: "com.plcoding.foldio.downloadPill",
            using: nil
        ) { task in
            guard let continuedTask = task as? BGContinuedProcessingTask else {
                task.setTaskCompleted(success: false)
                return
            }
            IosDownloadPillBGTaskHandlerKt.handleDownloadPillBackgroundTask(task: continuedTask)
        }

        // #298 export progress PILL — BGContinuedProcessingTask (iOS 26+). Parity with
        // the downloadPill above: a Control Center / Dynamic Island pill while a
        // "Download" (save-to-Files) export transfer runs. Progress OBSERVER only —
        // the ciphertext bytes are carried by the export background URLSession
        // (nsurlsessiond); the Kotlin handler only reflects that transfer's live
        // progress into task.progress + updateTitle. Submitted from the foreground
        // enqueue path in IosBackgroundExportScheduler. Identifier MUST match
        // Info.plist and IosBackgroundExportScheduler.PILL_TASK_IDENTIFIER.
        BGTaskScheduler.shared.register(
            forTaskWithIdentifier: "com.plcoding.foldio.exportPill",
            using: nil
        ) { task in
            guard let continuedTask = task as? BGContinuedProcessingTask else {
                task.setTaskCompleted(success: false)
                return
            }
            IosExportPillBGTaskHandlerKt.handleExportPillBackgroundTask(task: continuedTask)
        }

        // Phase J (issue #199) — silent proactive offline-refresh drain
        // BGProcessingTask. Like the downloadFetch drain above, this is a
        // silent BGProcessingTask (no Control Center surface) because
        // refreshing pinned offline files to the server's current version is
        // fire-and-forget housekeeping the user never asked for. Identifiers
        // MUST match Info.plist's `BGTaskSchedulerPermittedIdentifiers` and the
        // Kotlin-side `IosBackgroundRefreshScheduler.TASK_IDENTIFIER`. Distinct
        // from the downloadFetch identifier so a refresh can never collide with
        // a live W5b download.
        BGTaskScheduler.shared.register(
            forTaskWithIdentifier: "com.plcoding.foldio.downloadRefresh",
            using: nil
        ) { task in
            guard let processingTask = task as? BGProcessingTask else {
                task.setTaskCompleted(success: false)
                return
            }
            IosDownloadRefreshBGTaskHandlerKt.handleDownloadRefreshBackgroundTask(task: processingTask)
        }

        // ADR-030 Track B — silent File Provider edit-capture drain
        // BGProcessingTask. Backstop for "user edited a doc in another app via the
        // FoldioFileProvider extension and didn't return to Foldio": the OS runs
        // this to mint the new version from the DIRTY App-Group exchange item. The
        // foreground didBecomeActive drain (IosEditCaptureReconciler) is primary.
        // Identifier MUST match Info.plist + EDIT_CAPTURE_TASK_IDENTIFIER.
        BGTaskScheduler.shared.register(
            forTaskWithIdentifier: "com.plcoding.foldio.fileProviderCapture",
            using: nil
        ) { task in
            guard let processingTask = task as? BGProcessingTask else {
                task.setTaskCompleted(success: false)
                return
            }
            IosEditCaptureBGTaskHandlerKt.handleFileProviderCaptureBackgroundTask(task: processingTask)
        }
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
                // Custom URL scheme: foldio://auth/{verify,password-change/confirm}?token=...
                // Registered under CFBundleURLTypes in Info.plist.
                .onOpenURL { url in
                    _ = IOSDeepLinkBridgeKt.handleAuthDeepLink(urlString: url.absoluteString)
                }
                // Universal Links: https://foldio.app/auth/...
                // Delivered via NSUserActivity once the AASA file is published
                // (see iosApp.entitlements TODO).
                .onContinueUserActivity(NSUserActivityTypeBrowsingWeb) { userActivity in
                    guard let url = userActivity.webpageURL else { return }
                    _ = IOSDeepLinkBridgeKt.handleAuthDeepLink(urlString: url.absoluteString)
                }
        }
        // On returning to the foreground, finish transfers the background relaunch couldn't:
        //  - #298 export — decrypt-resume + re-enqueue interrupted transfers.
        //  - download — resume-from-offset (persisted URLSession resume-data) any transfer a USER
        //    force-quit killed + start QUEUED orphans; OS suspend/terminate is carried by
        //    nsurlsessiond + handleEventsForBackgroundURLSession. Cheap no-op when nothing is pending.
        .onChange(of: scenePhase) { newPhase in
            if newPhase == .active {
                IosBackgroundExportBridgeKt.resumeExports()
                IosBackgroundDownloadBridgeKt.resumeDownloads()
                // PR4b — re-enqueue any IN_FLIGHT upload chunk from its durable lastSuccessfulChunk
                // (refreshes the token first for the background-401 recovery). Cheap no-op when there
                // are no pending_uploads rows.
                IosUploadResumeBridgeKt.resumeUploads()
            } else if newPhase == .background {
                // INVERSE edge of the .active resume above: the app is confirmed-backgrounding, so post
                // each active transfer's ongoing notification ONCE. This is the FIRST genuine (alerting)
                // delivery of the "Uploading… N%" / "Downloading… / Saving for offline access" banner —
                // per-chunk/progress callbacks don't fire while suspended, so this is the only moment it
                // both appears on the lock screen AND is actually useful. Gated on .background (not
                // .inactive) so a transient Control-Centre pulldown / call overlay doesn't fire it.
                IosBackgroundDownloadBridgeKt.postDownloadOngoingForBackground()
                IosUploadResumeBridgeKt.postUploadOngoingForBackground()
            }
        }
    }
}
