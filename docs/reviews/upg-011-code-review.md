# Code Review: UPG-011 — Files E-flow-3 Tablet/Landscape Adaptive Layout

**Branch:** `feature/files-upgrade-e-flow-3-tablet-landscape-adaptive` (HEAD `88706e1`)
**Reviewer:** code-reviewer agent
**Date:** 2026-05-14

---

## Summary

**Verdict: PASS WITH ISSUES**

The core adaptive layout, the UPG-011-031 DragOverlay hoist, rail navigation VM handlers, and ADR-008 compliance are all correct. Two issues require a fix loop: a `MAJOR` network-on-every-start call that fires for phone users who never see the rail, and a `MAJOR` structural mismatch in the golden scaffold helper (`fillMaxWidth()` instead of `weight(1f)`) that makes the golden's layout non-representative of the production layout. Two `MINOR` issues round out the findings.

---

## Issues Found

### Major (Should Fix)

**[MAJOR-001]** `FileBrowserViewModel.kt:75` — `loadRailEntries(parentId = null)` primed in `onStart {}` fires a **network call** on every cold start, regardless of device size.

The ViewModel comment says "on the offline-first cache layer hits Room first and only refreshes from the API in the background." This is incorrect: `FileRepository.getItems` (data layer, `FileRepositoryImpl.kt:126`) calls `filesApiService.getItems(...)` directly — it is a pure network-first fetch with a Room upsert side-effect. There is no cache-first / Room-first path in `getItems`. Every phone portrait session pays a spurious network round-trip for rail data it will never display.

**Fix:** Gate the `loadRailEntries` call behind a device-width check, or use a Room-first `getCachedItems` path. The most minimal fix: check inside `onStart` whether the window is wide-screen before loading:

```kotlin
// In onStart {}
if (currentWindowAdaptiveInfo().windowSizeClass.minWidthDp >= DeviceConfiguration.WIDTH_DP_MEDIUM_LOWER_BOUND) {
    loadRailEntries(parentId = null)
}
```

Alternatively, add a `suspend fun getCachedItems(parentId: String?)` Room-only method to `FileRepository` and use that for the initial rail prime (the phone-specific offline-browsing spec cross-references this pattern). The current approach contradicts the cross-cutting offline requirement (no extra network calls on mobile portrait) and wastes data/battery on every app open on a phone.

---

**[MAJOR-002]** `FileManagementScreenshots.kt:654–659` — `Upg011TwoPaneScaffold` golden helper uses `Modifier.fillMaxWidth()` on the content `Box`, not `Modifier.weight(1f)`.

In a `Row` without weights, `fillMaxWidth()` on a non-weighted child instructs Compose to give it the full parent width (not the remaining width). This causes the content pane to overflow the rail's 293dp and the divider's 1dp — the content pane's boundary in the golden is not pixel-equivalent to the production layout where `TwoPaneLayout` in `FileBrowserAdaptiveContainer.kt:187` correctly uses `Modifier.weight(1f)`. The goldens for UPG-011-032, UPG-011-033 (two-pane), and the tablet selection-mode preview all render a layout that diverges from the production Row.

**Fix:** Replace `fillMaxWidth()` with `weight(1f)` in `Upg011TwoPaneScaffold` content Box:

```kotlin
Box(
    modifier = Modifier
        .fillMaxHeight()
        .weight(1f), // matches TwoPaneLayout production layout
) {
    content()
}
```

---

### Minor (Consider)

**[MINOR-001]** `FileBrowserViewModel.kt:443–463` — `loadRailEntries` swallows all failures silently via `onFailure { ... }`. Per the coroutine discipline check, when `fileRepository.getItems` internally catches exceptions it should rethrow `CancellationException` (this is `FileRepositoryImpl`'s responsibility, not the ViewModel's). The ViewModel's catch is via the `Result` pattern and does not risk eating `CancellationException`, so this is not a structural violation. However, `railIsLoading` is never cleared to `false` on the failure path if the coroutine itself is cancelled before the `launch` block runs — the state machine could show a perpetual skeleton on an unusual lifecycle edge. Note that on the happy path, `railIsLoading = false` is set in both `onSuccess` and `onFailure`, so the normal case is clean. This is a robustness note, not a blocking issue.

---

**[MINOR-002]** `FileBrowserAdaptiveContainer.kt:100` — `val itemsForOverlay = pagedItems.collectAsLazyPagingItems()` — the KDoc in the file (line 97–99) correctly notes that this is "a cheap independent state holder over the same cache." This is accurate: `cachedIn(viewModelScope)` ensures the paging machinery is shared. However, `collectAsLazyPagingItems` runs its collection in a `LaunchedEffect`, meaning on the first frame the `itemsForOverlay` snapshot is always in `LoadState.Loading` with zero items. If a drag starts within the first composition cycle (unlikely but possible on fast touches), the chip's filename lookup (`itemNameForId(items, dragState.itemId)`) will early-return and skip rendering the chip for that single frame. This is the same Paging 3 first-frame behavior documented in `FileManagementScreenshots.kt:60–78`. The production behaviour is acceptable (the chip appears 1 frame late), but it should be called out since it's subtly different from the primary `items` collector in `FileBrowserScreen` which is always the one used during active drag gestures.

---

## Checklist Results

### 1. Clean Architecture Boundaries
- [x] Domain layer has NO platform imports
- [x] `FileBrowserAdaptiveContainer` lives under `*/presentation/browser/` — no leak into `core/designsystem`
- [x] Data layer: no DTO leakage to domain
- [x] Presentation depends on domain interfaces (`FileRepository`)
- [x] No cross-feature imports except through `core/`
- [x] `DragOverlay` promoted from `private` to `internal` — scope is correct for same-package+same-module use by `FileBrowserAdaptiveContainer`

### 2. MVVM Pattern Compliance
- [x] All 5 MVVM files present (State, Action, Event, ViewModel, Screen)
- [x] ViewModel uses `StateFlow<FileBrowserState>`
- [x] One-time events via `Channel` + `receiveAsFlow()`
- [x] New rail actions are `data class` / `data object` per sealed interface convention
- [x] `FileBrowserAdaptiveContainer` is stateless at the app-state level; `dragChipOffset` is screen-local ephemeral UI state (per-frame, never round-tripped through VM) — correct

### 3. Error Handling
- [x] Uses project `Result<D, E>` (not `kotlin.Result`)
- [x] `loadRailEntries` failures swallowed intentionally (rail is auxiliary chrome — documented)
- [x] Errors in drag/move handlers mapped via `toDispatchedUiText()`

### 4. Concurrency & Coroutines
- [x] No hardcoded `Dispatchers.*`
- [x] No `runBlocking` in production
- [x] `viewModelScope.launch` for all VM coroutines
- [x] No `GlobalScope` or unstructured concurrency
- [x] `_state.update {}` lambdas are pure (state snapshot captured outside before `update` in `railNavigateInto`/`railNavigateUp` — correct)
- [x] `CancellationException` not swallowed (no general `catch(e: Exception)` in new VM code)

### 5. Security
- [x] No credentials in new code
- [x] No sensitive data logged in new rail handlers

### 6. Reliability
- [x] Rail errors fall back silently — correct for auxiliary chrome
- [WARN] `loadRailEntries` fires a network call on phone-portrait start (see MAJOR-001)

### 7. Performance
- [x] No blocking main thread
- [x] Rail `LazyColumn` and content `LazyColumn`/`LazyVerticalGrid` are independent (no shared scroll modifier on the parent `Row`)
- [x] No `BoxWithConstraints` used (ADR-008 compliance verified)

### 8. Platform Code (expect/actual)
- [x] No new `expect`/`actual` introduced — correct (UPG-011 is purely presentation-layer additive)

### 9. Compose Best Practices
- [x] State hoisting correct: `FileBrowserAdaptiveContainer` receives state as params
- [x] `dragChipOffset` is `var by remember { mutableStateOf(Offset.Zero) }` — pure per-frame ephemeral UI state, not VM state — correct per UPG-010-020
- [x] No side effects in composition body
- [x] `DragOverlay` rendered after both panes in the outer `Box` Z-order — correct (overlays the full canvas)
- [MAJOR] Golden `Upg011TwoPaneScaffold` uses `fillMaxWidth()` not `weight(1f)` — layout diverges from production (see MAJOR-002)

### 10. Scaffold / Inset Architecture (ADR-003)
- [x] No nested Scaffolds — `FileBrowserAdaptiveContainer` does NOT wrap in a Scaffold; the screen retains its own `FoldioScaffold`
- [x] No `windowInsets = WindowInsets(0)` anti-pattern
- [x] No `bottomBar` parameter on `FileBrowserAdaptiveContainer`

### 11. Navigation Typed Routes
- [x] `FileBrowserAdaptiveContainer` does not import any Route classes
- [x] `FileBrowserViewModel` does not import navigation Route classes

---

## UPG-011-031 Hoist Correctness

**Assessment: CORRECT.**

The chip hoist in `88706e1` implements Option A correctly:

1. **Outer Box placement:** `DragOverlay` is rendered at the end of the outer `Box` in `FileBrowserAdaptiveContainer.kt:102–138` — above both panes in two-pane mode and above the single-pane screen in mobile mode. Z-order is correct.

2. **Coordinate space:** Row bounds are recorded via `positionInRoot()` inside each item's `onGloballyPositioned`. `positionInRoot()` always measures from the window root owner, not the composition sub-tree root. So the 292dp rail panel (280dp content + 12dp padding) is already factored into the row bounds' x-coordinates on tablet. The chip renders at `chipOffset` which is in the same root space — no manual rail-width adjustment is needed, and none was added.

3. **Single-pane path:** In `MOBILE_PORTRAIT` / `MOBILE_LANDSCAPE`, `onChipOffsetChange` is also passed to `FileBrowserScreen` (line 125), so the chip renders at the container's outer `Box` rather than inside the screen's scaffold. The spec note about "status-bar inset shift" for single-pane is a valid concern: the scaffold's content area starts below the status bar (~24–48dp), but `positionInRoot()` measures from the window root (including status-bar area). If `dragChipOffset` were used with `Modifier.offset` relative to the container Box which itself starts at y=0 (top of window), the chip y-position should be window-absolute and correct. No offset mismatch exists on single-pane because the outer Box `fillMaxSize()` starts at the composition root which aligns with the window root for a fullscreen composable.

4. **Null-fallback path:** When `onChipOffsetChange == null` (existing screenshot previews that call `FileBrowserScreen` directly), `renderInlineOverlay = true` and the internal overlay renders at `internalDragChipOffset` — byte-identical to pre-fix behavior. Existing golden tests are unaffected.

5. **Second collector cost:** `val itemsForOverlay = pagedItems.collectAsLazyPagingItems()` — the `cachedIn(viewModelScope)` paging cache is shared. The second collector is a cheap snapshot. See MINOR-002 for the first-frame startup edge case.

**UPG-011-031 hoist: PASS.**

---

## Regression Risk Verification

**RR-01 Portrait baseline:** `FileBrowserAdaptiveContainer.kt:81–87` — `useTwoPane = false` for `MOBILE_PORTRAIT` and `MOBILE_LANDSCAPE`. The single-pane path at line 119 calls `FileBrowserScreen` with the same signature as pre-UPG-011 callers. Portrait baseline is preserved structurally. Existing portrait goldens (`FileBrowserEmptyDarkPreview`, `FileBrowserOfflineDarkPreview`) call `FileBrowserScreen` directly — they are unaffected by the adaptive container introduction. PASS.

**RR-02 Cross-pane root-coordinate offset:** Verified — see UPG-011-031 analysis above. `positionInRoot()` is window-root absolute; the 292dp rail offset is automatically included in row bounds. PASS.

**RR-03 Multi-select state clear on rail nav:** `railNavigateInto` at VM:371–384 and `railNavigateUp` at VM:404–434 both explicitly set `isSelectionMode = false, selectedIds = emptySet()`. Matches the UPG-010-005 `NavigateUp` semantic. PASS.

**RR-04 Pull-to-refresh scope:** The content pane's `PullToRefreshBox` is inside `FileBrowserScreen`'s scaffold. The outer `Row` in `TwoPaneLayout` has no scroll modifier. `Row` is not a scroll container. Pull gesture is not captured by the outer container. PASS.

---

## Fix Loop Required?

**Yes** — MAJOR-001 and MAJOR-002 both require fixes before merge.

- MAJOR-001 (network call on every phone start): fix by gating `loadRailEntries` on a wide-screen check or adding a Room-first cache read. The current path silently burns network data on every phone session.
- MAJOR-002 (golden scaffold `fillMaxWidth()` vs `weight(1f)`): fix by changing `fillMaxWidth()` to `weight(1f)` in `Upg011TwoPaneScaffold`. The goldens record a layout that does not match production.

MINOR-001 and MINOR-002 are advisory — no fix loop required for them.
