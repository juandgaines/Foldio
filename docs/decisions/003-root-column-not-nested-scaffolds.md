# ADR-003: Root layout uses Column, not nested Scaffolds

**Status:** Accepted
**Date:** 2026-04-14
**Context:** Wave 2 — File Management

## Context

The app needs a persistent bottom navigation bar on the home graph (Files, Recents, Settings) and a per-screen top app bar / FAB / snackbar host. The initial implementation in Wave 1 wrapped the `NavHost` in a root `Scaffold` whose `bottomBar` slot held `FoldioBottomBar`, and each screen also wrapped itself in a `FoldioScaffold` (which is itself a Material3 `Scaffold`).

This produced two visible bugs in Wave 2:

1. **Double bottom bar.** Each home screen passed its own `bottomBar` parameter to its inner `FoldioScaffold`, so two `FoldioBottomBar` instances stacked vertically.
2. **Double status-bar padding.** The root `Scaffold`'s `innerPadding` already included the status bar inset, AND each inner `CenterAlignedTopAppBar` independently consumed `WindowInsets.statusBars`. Result: roughly 2× the status-bar height of empty space at the top of every screen.

The first quick-fix attempt was to set `windowInsets = WindowInsets(0)` on every inner `TopAppBar`. This worked visually but is a known anti-pattern: it bypasses Compose's automatic inset-consumption mechanism (`windowInsetsPadding` modifiers track which portions of the system insets have already been padded out, and child modifiers automatically avoid double-consuming them). Hard-zeroing the inset means the inner component cannot adapt if the outer chain ever changes — e.g. if we later support edge-to-edge with a transparent status bar, the inner bar would underflow into the status bar with no way to re-claim the inset.

## Options considered

**Option A — Single root Scaffold.** Move `topBar`, `bottomBar`, `floatingActionButton`, and `snackbarHost` all to the root `Scaffold` in `App.kt`, driven by `currentDestination`. Screens become plain content composables.

- ❌ The `topBar` lambda becomes a `when (currentRoute)` switch that knows about every screen's title, navigation icon, actions, and FAB visibility. Doesn't scale beyond a handful of screens.
- ❌ FAB visibility per screen becomes awkward state plumbing.
- ❌ Auth screens have no top bar at all, so the root logic needs a "should this screen even have a Scaffold?" branch.

**Option B — Plain `Column` at the root, each screen owns its `Scaffold`.**

- ✅ No outer Scaffold to compete with the inner Scaffolds for the same insets.
- ✅ Each screen's `FoldioScaffold` owns its full inset chain naturally — `TopAppBar` consumes status bar, FAB consumes nav bar, IME pushes content up.
- ✅ `FoldioBottomBar` (a Material3 `NavigationBar`) handles its own navigation-bar inset, so gesture nav still has correct clearance.
- ✅ Auth screens that don't need the bottom bar work unchanged because `showBottomBar` evaluates to `false` and the `if (showBottomBar) FoldioBottomBar(...)` is simply omitted.
- ✅ No `windowInsets = WindowInsets(0)` workarounds anywhere in the codebase.

**Option C — Nested Scaffolds with `contentWindowInsets = ScaffoldDefaults.contentWindowInsets.exclude(NavigationBarDefaults.windowInsets)`.**

- ✅ Idiomatic — this is the framework-blessed way to tell the inner Scaffold "the outer one already handled the nav bar inset."
- ❌ Still requires every screen to remember to add the `exclude(...)` boilerplate. One forgotten screen reintroduces the bug.
- ❌ Doesn't solve the double-status-bar-padding problem on its own; would also need `exclude(WindowInsets.statusBars)` and careful coordination with each screen's `TopAppBar.windowInsets`.

## Decision

**Option B.** The root layout in `App.kt` is a plain `Column`:

```kotlin
Column(modifier = Modifier.fillMaxSize()) {
    NavHost(
        navController = navController,
        startDestination = rootStartDestination,
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth(),
    ) {
        authNavGraph(navController = navController, ...)
        homeNavGraph(navController = navController)
    }
    if (showBottomBar) {
        FoldioBottomBar(navController = navController)
    }
}
```

Each screen is built on top of `FoldioScaffold`, which is a Material3 `Scaffold` with default inset behavior. There is exactly one `Scaffold` per visible screen — never two stacked.

## Consequences

**Positive:**
- Eliminates the double-bottom-bar and double-padding bugs at the architecture layer, not via per-call workarounds.
- Each screen has full control over its top bar, FAB, snackbar, and inset behavior without coordinating with the root.
- Migrating to edge-to-edge later is straightforward — each screen's `Scaffold` already owns its own inset chain.
- Removes the `windowInsets = WindowInsets(0)` boilerplate that the Wave 2 screens would otherwise need to neutralize the root Scaffold (expected to land alongside the file-management screens in later branches of the retrofit stack).

**Negative / things to watch:**
- New screens MUST use `FoldioScaffold` (or another inset-aware container). A screen built as a raw `Column` with no inset handling will draw under the status bar.
- Screens MUST NOT add their own `bottomBar` parameter — that is the root's job. Enforce in code review.
- `FoldioBottomBar` relies on `NavigationBar` consuming its own navigation-bar inset. If we ever swap it for a custom bar, we must add `Modifier.windowInsetsPadding(WindowInsets.navigationBars)` ourselves.

## Related

- Memory: `feedback_root_column_not_scaffold.md`
- Visual audit: `docs/reviews/wave-2-visual-audit.md`
- Pipeline rule #12: Designer audit must include Figma screenshot comparison (added 2026-04-13 after this bug shipped to review).
- External reference: [Bottom Navigation Bar with nested Scaffolds — Giulio Pimenoff Verdolin, Medium](https://medium.com/@giuliopime/bottom-navigation-bar-with-nested-scaffolds-e7db3a0a1656)
- External reference: [Set up window insets — Android Developers](https://developer.android.com/develop/ui/compose/system/insets-ui)
