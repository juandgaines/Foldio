# Code Review: W5a-1 Sync Tab Shell

> Branch: `feature/w5a-sync-tab-shell`
> Reviewer: code-reviewer agent
> Date: 2026-05-25

## Summary

2 bugs, 1 architecture warning. The MVVM structure and VM behaviour are clean; the
`onStart()` guard, `StateFlow` seeding, and chip-selection pattern all follow project
conventions correctly. Two issues block merge: a string-escaping bug that produces a
visible backslash in the "Everything's synced" empty state, and a wrong top-bar
component that renders "Foldio" where "Sync" is required. One architecture note about
`SyncEvent` wiring is included for completeness.

---

## Issues Found

### Bugs / Correctness

#### BUG-001 — String backslash visible at runtime: `Everything\'s synced` and `You\'re offline`

**File:** `composeApp/src/commonMain/composeResources/values/strings.xml:253, 261`

```xml
<string name="sync_empty_synced_title">Everything\'s synced</string>
<string name="sync_banner_offline">You\'re offline. Sync will resume when you reconnect.</string>
```

`\'` is Android aapt2 escaping syntax, not standard XML. Compose Multiplatform's
`composeResources` XML parser is **not** aapt2 — it passes the backslash through
literally. At runtime these render as `Everything\'s synced` and `You\'re offline`,
which matches the golden screenshot artifact described in the task brief.

Every other apostrophe-containing string in this file uses either a bare apostrophe
(unescaped, lines 4, 24, 38, 160, 161, 204, 314, 488 — all render correctly) or
`&apos;` (lines 294, 298 — also correct). The two new strings introduced in this PR
are the only ones using `\'`, which is why the bug is isolated to this PR.

**Fix:** replace `\'` with a plain `'` (or `&apos;` for strictness). Bare apostrophes
are fine in Compose Multiplatform `composeResources` element content — they are already
the project norm.

```xml
<string name="sync_empty_synced_title">Everything's synced</string>
<string name="sync_banner_offline">You're offline. Sync will resume when you reconnect.</string>
```

Note: `upload_error_network_no_internet` (line 534) has the same `\'` bug but is
pre-existing and not introduced by this PR. It should be fixed in a follow-up.

**Severity: CRITICAL** — visible rendering corruption on the primary happy-empty-state
string. The golden screenshot confirms this is not theoretical.

---

#### BUG-002 — Wrong top-bar component: renders "Foldio" brand bar, not "Sync" title

**File:** `composeApp/src/commonMain/kotlin/com/plcoding/foldio/sync/presentation/SyncScreen.kt:80-85`

```kotlin
FoldioBrandTopBar(
    avatarInitial = avatarInitial,
    onAvatarClick = onAvatarClick,
)
```

`FoldioBrandTopBar` (`FoldioBrandTopBar.kt:72-76`) hardcodes the wordmark `"Foldio"` —
there is no title parameter. On the Sync tab this renders the "Foldio" brand cluster,
which matches every other non-browse screen (Home). The design cache (`docs/design-cache/sync.md:75`)
explicitly states all Sync tab phones use `app-bar / browse` (1123:1636) with title
`"Sync"`, not the brand bar.

The correct component is `FoldioBrowseTopBar` (maps to Figma `app-bar / browse`
1123:1636), which accepts a `title: String` parameter. The Sync screen has no back
navigation so `onNavBack = null` is appropriate (the symmetry slot renders).

**AC-W5a-1-002** in the acceptance criteria says `FoldioBrandTopBar (title "Sync")`,
which is internally contradictory because `FoldioBrandTopBar` has no title parameter.
The design cache (which supersedes the AC text per `CLAUDE.md §DS components is the
source of truth`) requires `app-bar / browse` → `FoldioBrowseTopBar`.

**Fix:**

```kotlin
FoldioBrowseTopBar(
    title = stringResource(Res.string.sync_tab_title), // "Sync" — already declared at strings.xml:242
    variant = BrowseTopBarVariant.DEFAULT_LIST,
)
```

The `sync_tab_title` string key (`"Sync"`) is already declared at `strings.xml:242`.
Remove the `avatarInitial` and `onAvatarClick` parameters from `SyncScreen` — the
Sync browse bar has no avatar slot.

**Severity: CRITICAL** — wrong visual identity on the Sync tab: the screen says
"Foldio" where every other browse screen says its own title.

---

### Architecture

#### ARCH-001 — `SyncEvent` channel is declared but never consumed at the nav-graph level

**Files:**
- `SyncViewModel.kt:50-51` — `eventChannel` and `events` declared
- `HomeNavGraph.kt:444-456` — `composable<SyncRoute>` block has no `ObserveAsEvents`

```kotlin
// SyncViewModel.kt:50-51
private val eventChannel = Channel<SyncEvent>()
val events = eventChannel.receiveAsFlow()
```

```kotlin
// HomeNavGraph.kt:444-456
composable<SyncRoute> {
    val viewModel = koinViewModel<SyncViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.onStart() }
    SyncScreen(state = state, onAction = viewModel::onAction)
    // No ObserveAsEvents(viewModel.events) { ... }
}
```

`SyncEvent` is a sealed interface with no cases today, so no events are actually emitted
and nothing is dropped at runtime. The review checklist item
"FileBrowserEvent.ShowError / snackbar wiring: every ShowError event type emitted must
have a consumer" does not currently trigger because no event variants exist. However,
the pattern contract in this project (and the KDoc on `SyncEvent.kt:11-14`) explicitly
states the sealed interface exists to give W5a-2/3/4 a place to add events. The
`ObserveAsEvents` call stub should be wired now so future event variants are not silently
dropped when they are added in later PRs.

**Fix:** Add in `HomeNavGraph.kt` inside `composable<SyncRoute>`:

```kotlin
ObserveAsEvents(viewModel.events) { event ->
    when (event) {
        // W5a-2/3/4 events land here
    }
}
```

This is a compile-time `when` over an empty sealed interface, which is a no-op but
closes the wiring gap before W5a-2 adds real events.

**Severity: WARNING** — no runtime failure today, but the pattern requires wiring the
channel consumer at the call site, not deferring it to the PR that adds the first event
variant.

---

## Checklist Results

### 1. Clean Architecture Boundaries
- [x] Domain layer has no platform imports in new sync/presentation files
- [x] No DTO leakage — VM reads `SyncStatus` enum only (SEC-W5a-001 satisfied)
- [x] DI wiring uses `viewModelOf(::SyncViewModel)` (no manual `bind` needed, VM takes concrete args via Koin)
- [x] No cross-feature imports outside `core/`

### 2. MVVM Pattern Compliance
- [x] 5 files present: `SyncState`, `SyncAction`, `SyncEvent`, `SyncViewModel`, `SyncScreen`
- [x] `StateFlow<SyncState>` exposed (not LiveData, not `mutableStateOf`)
- [x] One-time events use `Channel` + `receiveAsFlow()` — WARN: channel not consumed at nav-graph level (ARCH-001)
- [x] Actions are `sealed interface` with `data object` / `data class` members
- [x] `SyncScreen` is stateless — receives `SyncState`, dispatches `SyncAction`

### 3. Error Handling
- [x] No `Result` types involved in this PR (status is an enum, no network calls in the VM)
- [x] All `SyncStatus` branches handled in `when` expressions (exhaustive)
- [x] No raw exception messages in UI

### 4. Concurrency & Coroutines
- [x] `onEach { }.launchIn(viewModelScope)` — correct pattern; no hardcoded `Dispatchers.*`
- [x] `onStart()` guard prevents duplicate collectors (ERR-W5a-002 satisfied)
- [x] `MutableStateFlow.update {}` lambda is pure — no suspend calls inside
- [x] No `runBlocking`, no `GlobalScope`
- [x] `collectAsStateWithLifecycle()` used in nav-graph (not `collectAsState()`)

### 5. Security
- [x] VM reads only `SyncStatus` enum and `Boolean` preference — no tokens, payloads, or PII (SEC-W5a-001 satisfied)
- [x] No logging of sensitive data in new code

### 6. Reliability
- [x] `SyncState` defaults `status = SyncStatus.CONNECTING` — screen is never blank on cold launch (REL-W5a-001)
- [x] VM seeds `_state` from `syncRepository.status.value` before `onStart()` — correct on back-stack re-entry (ERR-W5a-004)
- [x] `SyncEmptyBody` always renders content for every state combination (AC-W5a-1-013)
- [x] `SyncConnectivityBanner` banners are mutually exclusive (OFF-W5a-002)

### 7. Performance
- [x] `SyncStatusHeader` isolated as a private composable — status changes don't recompose chip row or body (PERF-W5a-002)
- [x] No heavy ops on main thread

### 8. Platform Code (expect/actual)
- [x] No new `expect`/`actual` declarations — all commonMain

### 9. Compose Best Practices
- [x] `SyncScreen` is stateless
- [x] No `remember { mutableStateOf(...) }` in DS components touched by this PR
- [x] `FoldioInlineCard` is stateless — `remember { MutableInteractionSource() }` is pure ephemeral UI state, acceptable
- [x] `FoldioSortChipsRow` (in `FoldioFilterChips.kt`) is stateless
- [x] `LaunchedEffect(Unit)` key is appropriate (one-shot `onStart()` call)
- [x] `chipLabelWithCount` is a pure `@Composable` function — correct placement

### 10. Scaffold / inset architecture (ADR-003)
- [x] `FoldioScaffold` used — no raw `Scaffold`
- [x] No `windowInsets = WindowInsets(0)` anti-pattern
- [x] `SyncScreen` does NOT accept a `bottomBar` parameter
- [ ] **Top-bar component mismatch** — `FoldioBrandTopBar` used instead of `FoldioBrowseTopBar` (BUG-002)

### 11. Navigation typed routes
- [x] Route extracted at composable layer: `composable<SyncRoute>` block in `HomeNavGraph.kt:444`
- [x] `SyncViewModel` has no navigation route imports
- [x] `SyncRoute` carries no parameters so no `savedStateHandle` fallback risk

### Out-of-scope guards respected
- [x] No active-transfers feed, no progress bars
- [x] No failed-transfer list, no recent-activity section
- [x] No conflict-resolution dialog
- [x] No Room migration, no edits to `sync/domain` or `sync/data`
- [x] No `ConflictRepository` introduced
- [x] Transferring/Queued chip counts are hard-zero

### Strings (BUG-001 scope)
- [ ] `sync_empty_synced_title` at `strings.xml:261` uses `\'` — renders backslash at runtime
- [ ] `sync_banner_offline` at `strings.xml:253` uses `\'` — renders backslash at runtime
- [x] All other new strings use bare apostrophes (correct for composeResources)
- [x] `sync_tab_title` ("Sync") is already declared — no missing key for the BUG-002 fix

---

## PASS/FAIL per finding

| ID | File:Lines | Verdict | Severity |
|---|---|---|---|
| BUG-001 | `strings.xml:253,261` | FAIL | Critical |
| BUG-002 | `SyncScreen.kt:80-85` | FAIL | Critical |
| ARCH-001 | `HomeNavGraph.kt:444-456` | FAIL | Warning |
