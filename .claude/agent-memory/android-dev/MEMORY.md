# Android-Dev Agent Memory

- [Wave 2 Review Patterns](wave2_review_patterns.md) — Review findings from Wave 2 that touch android actual implementations (SQLCipher openHelperFactory wiring, System.loadLibrary placement, PlatformModule DI hygiene, passphrase persistence). Data-layer + coroutines patterns from the shared-dev memory apply here too.
- [Durable Upload Feed Classification](durable_upload_feed_classification.md) — observeActivity: surviving pending_uploads row + no WorkInfo = Failed (success deletes the row); no first-emission flush on the durable feed (list only, never snackbars).
