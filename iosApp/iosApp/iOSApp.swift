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
