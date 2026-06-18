import SwiftUI
import BackgroundTasks
import ComposeApp

@main
struct iOSApp: App {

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
    }
}
