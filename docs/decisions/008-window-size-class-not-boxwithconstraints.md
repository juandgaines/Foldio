# ADR-008: Adaptive layouts read `WindowSizeClass`, not `BoxWithConstraints`

**Status:** Accepted
**Date:** 2026-05-13
**Context:** W4.5 — Home dashboard (PR #63 fix-loop-6)

## Context

Foldio's `DeviceConfiguration` enum (5 buckets: `MOBILE_PORTRAIT`, `MOBILE_LANDSCAPE`, `TABLET_PORTRAIT`, `TABLET_LANDSCAPE`, `DESKTOP`) drives every adaptive layout decision in the app — from bottom-bar-vs-nav-rail chrome to Home's mobile-landscape Row split to the storage card's Row-vs-Column variant selection. The initial implementation read the active viewport via `BoxWithConstraints`:

```kotlin
@Composable
@ReadOnlyComposable
fun BoxWithConstraintsScope.currentDeviceConfiguration(): DeviceConfiguration =
    DeviceConfiguration.fromDp(maxWidth, maxHeight)
```

Callers had to wrap their layout in `BoxWithConstraints { val config = currentDeviceConfiguration(); ... }`.

This shipped in fix-loop-2 and worked correctly in the screenshot-test previews. A live test on a Pixel 8 Pro in landscape (~915×412 dp window) revealed a regression that no preview could catch: the Home screen rendered the single-pane vertical-stack layout instead of the mobile-landscape two-pane Row split.

## Root cause

The `Row { FoldioNavigationRail; NavHost }` chrome in `App.kt` consumes 112 dp of horizontal space for the rail (plus a display-cutout inset on devices with a hole-punch camera). The `HomeScreen`'s inner `BoxWithConstraints` therefore saw a content area of ~779 × 412 dp — Material 3 MEDIUM width (600–840 dp) with COMPACT height (< 480 dp).

The old `DeviceConfiguration.fromDp(widthDp, heightDp)` had four positive rules and one fallback:

```kotlin
when {
    w < 600 && h >= 480 -> MOBILE_PORTRAIT
    w >= 840 && h < 480 -> MOBILE_LANDSCAPE       // ← phone landscape needs WIDE width
    w in 600..840 && h >= 900 -> TABLET_PORTRAIT
    w >= 840 && h in 480..900 -> TABLET_LANDSCAPE
    else -> DESKTOP                                // ← MEDIUM+SHORT falls here
}
```

MEDIUM width + COMPACT height matched no rule and fell through to `DESKTOP`. `DESKTOP` routed to `HomeSinglePane` (vertical column), not `HomeMobileLandscape` (the Row split). The user saw it as "you removed the landscape layout."

The bug is structural: **`BoxWithConstraints` reads the post-rail body width, but device-class decisions need the whole-window width.** Patching `fromDp` to add a "MEDIUM + COMPACT → MOBILE_LANDSCAPE" rule would fix this specific case but leave the broader pattern fragile (any future chrome that consumes horizontal space could re-introduce the misclassification).

## Decision

Adopt Material 3 Adaptive's `WindowSizeClass` as the source of truth for device-class decisions. `currentDeviceConfiguration()` becomes a plain `@Composable` function that reads the active window — not parent constraints:

```kotlin
@Composable
fun currentDeviceConfiguration(): DeviceConfiguration {
    val windowSizeClass = currentWindowAdaptiveInfo().windowSizeClass
    return DeviceConfiguration.fromWindowSizeClass(windowSizeClass)
}
```

The 5-bucket classifier `fromWindowSizeClass(WindowSizeClass)` keeps the same M3 breakpoints (600 / 840 / 480 / 900) but operates on `WindowSizeClass.minWidthDp` / `minHeightDp` — which always reflect the WHOLE window, regardless of how deep in the composition tree the call happens.

Dependency added: `org.jetbrains.compose.material3.adaptive:adaptive:1.2.0` (Compose Multiplatform port of Jetpack's `androidx.compose.material3.adaptive`).

`BoxWithConstraints` wrappers around `currentDeviceConfiguration()` are removed (callers no longer need them). Composables that still need viewport dimensions for OTHER reasons (e.g., `FoldioAuthAdaptiveLayout` uses `BoxWithConstraints.maxHeight` for `heightIn(min = ...)`) keep their wrapper — `currentDeviceConfiguration()` works fine inside but the receiver constraint is no longer required.

## Options considered

**Option A — Add a MEDIUM-width + COMPACT-height rule to `fromDp`.** Smallest diff. Fixes the Pixel 8 Pro symptom.
- ❌ Doesn't fix the structural cause. Any future chrome that consumes horizontal space (a wider rail, a sidebar, a multi-pane drawer) can still misclassify the body.
- ❌ Drifts further from M3 canonical breakpoints.

**Option B — Manual `LocalWindowInfo.containerSize` read.** Multiplatform, no new dep.
- ✅ Reads whole-window dimensions correctly.
- ❌ Bypasses the M3 adaptive primitive that already does this canonically + handles edge cases (foldables, multi-window, gesture-nav inset accounting). Re-implementing it is risky.

**Option C — Adopt M3 `WindowSizeClass` via `currentWindowAdaptiveInfo()`.** Adds the `material3.adaptive` dep.
- ✅ Canonical Material 3 API. Stays in sync with whatever Google ships next.
- ✅ Reads whole-window dimensions; no parent-constraint issue.
- ✅ Same 5-bucket mapping works (just receives the window size class as input instead of two `Dp`s).
- ✅ Caller boilerplate (`BoxWithConstraints` wrapping) disappears.
- ❌ One new dep — but it's a thin layer on top of `material3` we already use.

Option C wins.

## Consequences

**Positive**

- Wide-landscape phones, foldables (when opened), and multi-window contexts all classify correctly. The whole composition tree sees the same `DeviceConfiguration` regardless of where it's called from.
- `BoxWithConstraints` wrappers solely for device-class detection go away — cleaner call sites.
- Future chrome additions (sidebars, drawers, etc.) can't re-introduce the misclassification because the device class is window-level, not parent-scope.
- The M3 adaptive ecosystem (e.g., `ListDetailPaneScaffold`, `currentWindowAdaptiveInfo().windowPosture` for fold-state) is now available if future waves want it.

**Negative**

- One new dependency (`material3.adaptive:1.2.0`). The Compose Multiplatform port lags the AndroidX side slightly but is stable for our use case.
- `currentDeviceConfiguration()` previously had a `BoxWithConstraintsScope` receiver that documented the requirement at the type level. The new plain `@Composable fun` signature is friendlier but loses that hint — devs need to know via the docs / examples that it reads the WHOLE window.

**Neutral**

- All 124 screenshot goldens validated unchanged after the refactor. The new `fromWindowSizeClass` uses identical breakpoints; for the preview specs (360×800, 900×360, 600×1024, 1280×800) the classification is byte-identical.
- `BoxWithConstraints` is NOT deprecated in general — `FoldioAuthAdaptiveLayout` still needs it for `heightIn(min = maxHeight)` behavior. Only device-class detection moves off of it.

## Reference implementation

- `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/util/DeviceConfiguration.kt` — the rewrite.
- `gradle/libs.versions.toml` — `material3-adaptive = "1.2.0"` + `compose-material3-adaptive` library coordinate.
- `composeApp/build.gradle.kts` — `implementation(libs.compose.material3.adaptive)` in `commonMain.dependencies`.
- `App.kt` + `home/presentation/HomeScreen.kt` — `BoxWithConstraints` wrappers removed.

## Related

- [ADR-003](003-root-column-not-nested-scaffolds.md) — establishes the root `Column { NavHost + FoldioBottomBar }` pattern that the adaptive chrome (`Row { Rail + NavHost }` for wide screens) extends.
- W4.5 fix-loop-6 in `docs/reviews/w45-home-fix-loop-6-code-review.md` — the change that triggered this ADR.
