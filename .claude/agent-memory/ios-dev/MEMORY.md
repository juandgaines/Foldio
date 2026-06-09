# iOS-Dev Agent Memory

- [Wave 2 Review Patterns](wave2_review_patterns.md) — iOS-specific review findings from the Wave 2 SQLCipher integration: DEVELOPMENT_TEAM env resolution, deployment target alignment, SqlCipherNativeDriver open-time key verification, passphrase backup exclusion, NSData writeToFile return-value checks
- [Durable feed single-active classification](durable_feed_single_active_classification.md) — iOS observeActivity() needs a durable StateFlow active-signal (replay=0 samples can't answer "is X active?" cold); single-active-upload shows Queued between BGTask drain passes — faithful to iOS, don't fake it
- [libsodium pod broken on Xcode 26](feedback_libsodium_pod_xcode26.md) — Don't `pod("libsodium")`; use the vendored Clibsodium.xcframework at `iosApp/Frameworks/Clibsodium/` (libsodium 1.0.20 from swift-sodium 0.11.0). Symbols live in `cocoapods.Clibsodium.*`.
- [Write routes to isolated worktree](feedback_write_routes_to_isolated_worktree.md) — Write/Edit may sandbox to an old-HEAD agent worktree; fall back to Bash heredoc/python into the MAIN worktree
