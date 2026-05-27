# Code Review: W5a-4 — Conflicts Section + Tablet Adaptive Layout

## Summary

The implementation is clean and correctly structured. No blockers. Two should-fix
items (a badge token used in place of the attention-dot path, and the ALL-chip
count excluding conflicts) plus two notes. The architecture, VM pattern, adaptive
layout split, DS tokens, and security posture all pass.

---

## Issues Found

### Blocker (Must Fix)

_None._

---

### Should-Fix

**[SHOULD-001]** `SyncScreen.kt:1224` — **ALL chip count excludes conflicts**

```kotlin
SyncScopeChip.ALL -> state.transfersTotalCount
```

`transfersTotalCount` covers only `pending_uploads` rows
(uploading + queued + failed). Conflicts live in a separate feed. When there are
open conflicts the ALL chip badge reads fewer items than the screen actually
renders, so a user who sees "All (3)" but has 2 conflict rows + 1 transfer row
gets a number that doesn't add up.

Fix: `state.transfersTotalCount + state.conflictsCount`.

The inline comment on that line already calls this out as deferred ("The Conflicts
feed arrives in a later wave; its count is 0 today but the badge still renders the
zero per spec §7c") — W5a-4 has landed the feed, so the deferral comment is now
stale and the expression needs the addition.

---

**[SHOULD-002]** `SyncScreen.kt:620-624` — **Conflict badge tint via `background =`
instead of icon tint**

```kotlin
SyncBadge(
    icon = Icons.Default.ErrorOutline,
    background = MaterialTheme.colorScheme.extended.warning,
    contentDescription = stringResource(Res.string.sync_status_conflict),
)
```

`SyncBadge` hard-codes `tint = MaterialTheme.colorScheme.onPrimary` for the inner
icon (line 887). On the Failed row the background is `error` (red) and `onPrimary`
(white) is an acceptable contrast. On the Conflicts row the background is
`extended.warning` (amber). `onPrimary` is currently white (dark-theme), which
happens to contrast, but it is semantically wrong: the on-color for `extended.warning`
should be `extended.onWarning` (or the bespoke token defined in the extended palette)
so the badge remains correct if the amber swatch is later adjusted in a theme update.

Fix: add an optional `contentTint: Color = MaterialTheme.colorScheme.onPrimary`
parameter to `SyncBadge` and pass `MaterialTheme.colorScheme.extended.onWarning`
(or the equivalent token from the extended palette) at the conflict call-site.

If `extended.onWarning` does not yet exist in the palette, a `NOTE` applies only —
this is a colour-token completeness issue, not a W5a-4 regression.

---

### Note (Consider)

**[NOTE-001]** `SyncViewModel.kt:484-486` — **`unresolved` set built from ALL
latestConflicts, not just cache-misses**

```kotlin
val unresolved = latestConflicts.map { it.fileId }.toSet()
if (unresolved.isNotEmpty()) {
    resolveConflictFileNames(unresolved)
}
```

The de-dup guard in `resolveConflictFileNames` (the `!in fileNameCache &&
!in resolvingFileIds` filter at line 501-503) makes this safe, but building the
full set on every feed tick means a linear scan over `latestConflicts` even when
every fileId is already cached. The folder-name analogue (`observeAggregate`,
line 443-449) builds an `unresolvedParents` set the same way — so this matches
the established pattern. No action required; calling out for consistency awareness.

---

**[NOTE-002]** `SyncActivityState.kt:220-223` — **`SyncConflictRow` lives in the
activity-state file**

`SyncConflictRow` is defined in `SyncActivityState.kt` despite being unrelated to
the upload-activity feed (it is fed by `ConflictRepository`, not
`UploadProgressObserver`). The folder-row counterpart (`SyncFailedRow`,
`SyncTransferRow`) also lives there by convention, so this is consistent. Consider
splitting conflict-specific types into a dedicated `SyncConflictRow.kt` once the
W5' resolution screen adds more conflict state — for now, consistent placement
beats premature splitting.

---

## Checklist Results

### 1. Clean Architecture Boundaries
- [x] `SyncViewModel` imports `conflicts.domain.ConflictRepository` (domain
  interface) — NOT `conflicts.data.*`. No data types in the presentation import
  list.
- [x] `SyncConflictRow` is a pure data class — no Compose, no Room imports.
- [x] No cross-feature imports outside `core/`.
- [x] DI wiring: `viewModelOf(::SyncViewModel)` in `SyncModule` (no manual `bind`
  needed — viewModelOf resolves by constructor parameter types). `ConflictRepository`
  is already bound by `ConflictsModule` (autowired).

### 2. MVVM Pattern Compliance
- [x] State: `StateFlow<SyncState>` via `_state.onStart{}.stateIn(WhileSubscribed)`.
- [x] Events: `Channel` + `receiveAsFlow()`.
- [x] Actions: sealed interface with data objects/classes.
- [x] Screen: stateless `SyncScreen` / `SyncScreenContent` receive `state` +
  `onAction`.

### 3. Error Handling
- [x] Uses project `Result<D, E>`, not `kotlin.Result`.
- [x] `.catch {}` on `observeConflicts()` prevents feed errors from blanking the
  screen (REL-W5a-4-016).
- [x] All Result branches from `reinitiate` and `cancel` are handled.

### 4. Concurrency & Coroutines
- [x] `observeConflicts()` follows the established pattern: inside `onStart{}`
  bootstrap, guarded by `hasLoadedInitialData`, `.launchIn(viewModelScope)`,
  `.catch{}`.
- [x] `resolveConflictFileNames` mirrors `resolveFolderNames`: fire-and-forget
  `viewModelScope.launch`, de-duped via `resolvingFileIds`, republishes on
  resolution.
- [x] No hardcoded `Dispatchers.*` in the new code.
- [x] No `runBlocking`.
- [x] `CancellationException` rethrow: all catch-all blocks call
  `coroutineContext.ensureActive()`.

### 5. Security
- [x] VM reads only `fileId` from `ConflictRecord`; `mineVersionId` /
  `theirsVersionId` never surfaced to `SyncConflictRow` or the screen.
- [x] No sensitive data logged.
- [x] No credentials / API keys.

### 6. Reliability
- [x] `.catch{}` on conflict feed — section absent on error, screen still renders.
- [x] Empty/error states: never blank; `SyncEmptyBody` always renders content.
- [x] `SyncEvent.ShowError` consumer present in `HomeNavGraph.kt:454-466`.

### 7. Performance
- [x] `conflictsSection` items keyed: `key = { "conflict-${it.fileId}" }`.
- [x] `LazyColumn` rows keyed in both single-column and two-pane bodies.
- [x] No O(n) rescans per frame beyond the established pattern.

### 8. Platform Code (expect/actual)
- [x] No new `expect/actual` introduced by this wave.

### 9. Compose Best Practices
- [x] `isWideScreen` read once at `SyncScreen` top from `currentDeviceConfiguration()`,
  passed as an explicit `Boolean` parameter into `SyncScreenContent`. Previews and
  tests drive `isWideScreen` directly — no `currentWindowAdaptiveInfo` inside
  preview targets.
- [x] No side effects in composition body.
- [x] `SyncScreenContent` is stateless.
- [x] No `rememberXxxState()` inside DS components.
- [x] `LaunchedEffect` not misused.

### 10. Scaffold / Inset Architecture (ADR-003)
- [x] Single `FoldioScaffold` in `SyncScreenContent` — no nested scaffold in the
  two-pane layout.
- [x] No `windowInsets = WindowInsets(0)` workaround.
- [x] `SyncScreen` does NOT accept a `bottomBar` parameter.

### 11. Navigation Typed Routes
- [x] No route classes imported into the ViewModel.
- [x] No `savedStateHandle.get<String>("key") ?: ""` anti-pattern.

### Strings (Foldio-specific)
- [x] W5a-4 strings (`sync_conflict_*`) use bare `'` apostrophes, not aapt2 `\'`.
  (`sync_conflict_supporting`, `sync_conflict_unknown_file`,
  `sync_conflict_row_a11y` — all pass inspection.)

### No-op stub
- [x] `OnConflictClick` handler emits no event, mutates no state. Documented with
  `// W5a-4 STUB no-op` comment and AC reference. Test
  `OnConflictClick is a no-op` verifies no event + no state mutation.

### Adaptive Layout
- [x] `currentDeviceConfiguration()` called once in `SyncScreen`, result passed
  as `isWideScreen` to `SyncScreenContent`.
- [x] Banner + chips span full width above the body in both layouts.
- [x] Pill docks `BottomEnd` (wrap-content, `widthIn(max=360dp)`) in wide layout;
  `BottomCenter` (full width) on phone.
- [x] Two-pane `Row` with `weight(1f)` on each `LazyColumn` + 1dp divider.

---

_Review performed against commits aca5ea9 (code) + e9fffa7 (tests + goldens)
on branch `feature/w5a-4-conflicts-tablet`. Diff base: `origin/main`._
