---
name: screenshot-chip-row-golden-churn
description: Adding a scope-chip / list-item to a shared row re-renders ALL goldens for that screen; re-record them all, don't try to keep the diff minimal
metadata:
  type: feedback
---

When you add an entry to a horizontally-scrolling chip row (e.g. `SyncScopeChip`) or otherwise change a shared row that every preview of a screen renders, EVERY `@PreviewTest` golden for that screen changes — even the "empty body" ones — because the chip row is part of the common chrome.

**Why:** `updateDebugScreenshotTest` re-renders the whole screen per preview; the new chip shifts/extends the chip row in all of them. `validateDebugScreenshotTest` is a strict byte/pixel compare, so the old goldens fail.

**How to apply:** Don't `git checkout` the "unrelated-looking" goldens to keep the PR minimal — they legitimately changed (the new chip is now visible, e.g. the "F" of "Failed" peeking at the right edge). Re-record ALL of them with `:androidApp:updateDebugScreenshotTest` and commit them together. Verify visually (Read the PNG) that the only delta is the intended chip/row addition and no empty-state regressed.

Note: this `:composeApp` KMP-android-library module has no JVM host unit-test task; commonTest runs on `iosSimulatorArm64Test`, whose runtime LINK is blocked by the Clibsodium `framework not found` issue (compile passes — that's the acceptance bar). Build verification is `:androidApp:assembleDebug` + `:composeApp:compileTestKotlinIosSimulatorArm64`, NOT `:composeApp:testDebugUnitTest` (that task doesn't exist). See [[root-column-not-scaffold]].
