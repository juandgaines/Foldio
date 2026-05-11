# iOS-Dev Agent Memory

- [Wave 2 Review Patterns](wave2_review_patterns.md) — iOS-specific review findings from the Wave 2 SQLCipher integration: DEVELOPMENT_TEAM env resolution, deployment target alignment, SqlCipherNativeDriver open-time key verification, passphrase backup exclusion, NSData writeToFile return-value checks
- [libsodium pod broken on Xcode 26](feedback_libsodium_pod_xcode26.md) — Don't `pod("libsodium")`; use the vendored Clibsodium.xcframework at `iosApp/Frameworks/Clibsodium/` (libsodium 1.0.20 from swift-sodium 0.11.0). Symbols live in `cocoapods.Clibsodium.*`.
