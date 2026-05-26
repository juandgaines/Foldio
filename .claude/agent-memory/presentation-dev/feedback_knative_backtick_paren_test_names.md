---
name: knative-backtick-paren-test-names
description: Kotlin/Native rejects parens in backtick test-fun names; commonTest names must not contain "()" or iOS test compile fails
metadata:
  type: feedback
---

commonTest function names with backticks may contain spaces but MUST NOT contain parentheses `()` — Kotlin/Native (`:composeApp:compileTestKotlinIosSimulatorArm64`) fails with `Name contains illegal characters: "()"`, even though the same name compiles fine on Android/JVM.

**Why:** This is a KMP-only constraint. The Android JVM target tolerates `fun \`does X (BUG-2)\`()` but K/Native treats the backtick name as a native symbol and rejects parens. A test authored against the JVM target alone passes review, then breaks the iOS test-compile gate later.

**How to apply:** When writing/reviewing commonTest in this repo, use a dash or word instead of parens in the backtick name (`... - BUG-2`, `... case 2`). When the iOS test-compile gate is red with "Name contains illegal characters", grep `fun \`[^\`]*(` in the touched test files. Note: `:composeApp:compileTestKotlinIosSimulatorArm64` is the ONLY test-compile path that exercises this — the Android-library module has no JVM host unit-test task (see [[screenshot_chip_row_golden_churn]]), and the iOS test RUN is blocked by `Clibsodium framework not found` at link, so compile is the bar.
