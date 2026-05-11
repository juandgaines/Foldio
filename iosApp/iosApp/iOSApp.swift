import SwiftUI
import ComposeApp

@main
struct iOSApp: App {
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
