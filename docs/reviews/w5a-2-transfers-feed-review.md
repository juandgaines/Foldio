# Code Review: W5a-2 — Sync Tab Active Transfers Feed

**Branch:** `feature/w5a-transfers-feed`
**Diff base:** `feature/w5a-sync-tab-shell..HEAD`
**Commits reviewed:** `b24cd95` (GAP-001 fileName) + `0d8df2b` (transfers feed) + `4dc3742` (WARN-001/002 fix)
**Reviewer:** code-reviewer
**Date:** 2026-05-25
**Fix-loop re-verify:** 2026-05-25

---

## Summary

**PASS.** Original two warnings resolved in `4dc3742`. `MappedStateFlow` blessed (see fix-loop section below). No remaining findings.

---

## Issues Found

### Critical (Must Fix)

None.

### Warning (Should Fix)

#### ~~[WARN-001]~~ RESOLVED in `4dc3742` `SyncActivityAggregator.kt:80` — Unsynchronized mutable map accessed from multiple coroutines

**File:** `composeApp/src/commonMain/kotlin/com/plcoding/foldio/sync/presentation/SyncActivityAggregator.kt:80`

```kotlin
private val entries: MutableMap<String, Entry> = LinkedHashMap()
```

`SyncViewModel.observeLocalTransfers()` launches **two** coroutines (`observe()` terminal feed + `observeRunning()` progress feed — `SyncViewModel.kt:152-161`) and `observeRemoteTransfers()` launches **two more** (`ItemCreated` + `UploadProgress` feeds — `SyncViewModel.kt:181-195`), all rooted in `viewModelScope`. Each calls a different public method on the shared `SyncActivityAggregator` singleton (`onLocalProgress`, `onLocalTerminal`, `onRemoteProgress`, `onRemoteItemCreated`). All four methods read and write `entries` without any synchronisation primitive.

**Why it is safe today but dangerous:** under `Dispatchers.Main` (single-threaded on both platforms) these four coroutines are interleaved cooperatively, never concurrently — so no data race fires in production. However:

1. The aggregator is documented as a `single` DI scope, not bound to any lifecycle or dispatcher. Nothing in the class signature or KDoc enforces "must only be called from a single-threaded dispatcher."
2. `BatchUploadAggregator` — the template this class was modelled on — uses a completely different mutation strategy: **every mutation goes through `_state.update { current -> ... }`**, never touching a separate mutable map. All reads are from the immutable snapshot `current` passed to the lambda; the map is rebuilt and atomically published as a new `StateFlow` value. There is no separate `entries` field at all. `SyncActivityAggregator` did not follow this pattern; it carries a side-channel mutable `entries` map that `BatchUploadAggregator` does not have.
3. `_state.update {}` is internally synchronized (`MutableStateFlow` uses `CAS` loop). The `entries` map is not.

**Recommended fix:** Adopt the `BatchUploadAggregator` pattern. Replace the `entries: MutableMap<String, Entry>` field with the state itself carrying the entry map:

```kotlin
// Replace:
private val entries: MutableMap<String, Entry> = LinkedHashMap()
private val _state = MutableStateFlow(SyncActivityState.Empty)

// With:
private val _entries = MutableStateFlow<LinkedHashMap<String, Entry>>(LinkedHashMap())
```

Then every public method becomes:

```kotlin
fun onLocalProgress(progress: UploadRunningProgress) {
    _entries.update { current ->
        val now = clock.now().toEpochMilliseconds()
        val copy = LinkedHashMap(current)
        // … mutate copy …
        copy
    }
    // recompute moves inside _entries.update or is a separate collector
}
```

Alternatively — and more minimally — wrap every public method body in a `Mutex`:

```kotlin
private val mutex = Mutex()

fun onLocalProgress(progress: UploadRunningProgress) {
    // callers are already in a coroutine (launchIn), so suspend is fine
    runBlocking { mutex.withLock { … } }   // NO — don't use runBlocking
}
```

`runBlocking` is not allowed (checklist §4). The cleanest minimal fix for a suspend-free public API is to funnel all mutations through a single `Channel<Mutation>` actor pattern, or — since all callers are already in coroutines — make the public methods `suspend` and guard with a `Mutex`.

**Simplest correct fix matching the project's existing pattern:** mirror `BatchUploadAggregator` exactly by removing the `entries` field and folding it into `_state.update { current -> ... }` snapshots. The `recompute` method becomes a pure function `computeState(entries: Map<String, Entry>): SyncActivityState` called inside `update`.

**Does `BatchUploadAggregator` have the same issue?**
No. `BatchUploadAggregator` never has a separate mutable map. Every mutation is expressed as `_state.update { current -> BatchUploadState.fromRows(current.rows.toMutableMap().apply { … }, …) }`. The `pendingEvents` buffer (`LinkedHashMap`) *is* mutated directly in `bufferPending` / `addRow`, so it technically has the same structural issue — but `BatchUploadAggregator` is *not* a DI `single`; it is created per-ViewModel via `factory`, so only one coroutine scope feeds it. `SyncActivityAggregator` is a `single`, making the concurrency exposure real.

---

#### ~~[WARN-002]~~ RESOLVED in `4dc3742` — `SyncState.kt:47-52` — `transfersAggregateFraction` recomputes what `SyncActivityState.aggregateFraction` already derived

**File:** `composeApp/src/commonMain/kotlin/com/plcoding/foldio/sync/presentation/SyncState.kt:47-52`

```kotlin
val transfersAggregateFraction: Float
    get() = if (transfers.isEmpty()) {
        0f
    } else {
        transfers.sumOf { it.progressFraction.toDouble() }.toFloat() / transfers.size
    }
```

`SyncActivityAggregator` already computes the identical mean and publishes it as `SyncActivityState.aggregateFraction` (`SyncActivityState.kt:44-49`). `observeAggregate()` in `SyncViewModel.kt:204-217` copies only the raw fields into `SyncState`:

```kotlin
_state.update {
    it.copy(
        transfers = activity.transfers,
        transferringCount = activity.activeCount,
        transfersDoneCount = activity.doneCount,
        transfersFailedCount = activity.failedCount,
        transfersTotalCount = activity.totalCount,
        // activity.aggregateFraction is DROPPED here
    )
}
```

`SyncActivityState.aggregateFraction` is the authoritative derivation (PERF-003 anchors to the aggregator as single source of truth). `SyncState.transfersAggregateFraction` is a stale re-derivation.

**Source of truth to keep:** `SyncActivityState.aggregateFraction` (in the aggregator).

**Fix:** Add `transfersAggregateFraction: Float = 0f` as a constructor field of `SyncState`, thread `activity.aggregateFraction` through the `_state.update` call in `observeAggregate()`, and delete the computed property from `SyncState`:

```kotlin
// SyncState.kt — replace the computed property with:
val transfersAggregateFraction: Float = 0f   // constructor param, passed from aggregator

// SyncViewModel.kt — in observeAggregate():
_state.update {
    it.copy(
        transfers = activity.transfers,
        transferringCount = activity.activeCount,
        transfersDoneCount = activity.doneCount,
        transfersFailedCount = activity.failedCount,
        transfersTotalCount = activity.totalCount,
        transfersAggregateFraction = activity.aggregateFraction,   // ADD THIS
    )
}
```

---

### Note (Consider)

#### [NOTE-001] `SyncViewModelTest.kt:451-469` — No test for `ItemCreated` key-mismatch (itemId ≠ uploadId)

The AC-W5a-2-012 test seeds the row with `uploadId = "u1"` and fires `ItemCreated(itemId = "u1")` — the ids happen to match. The VM comment at `SyncViewModel.kt:176` documents the `[AMBIGUOUS]` key-mismatch case: when the backend does not reuse uploadId as itemId, the eviction is a no-op and the 60s stale-timeout backstop fires. Adding one test asserting `ItemCreated(itemId = "other")` does NOT evict the `"u1"` row would pin this known-fallback contract.

#### [NOTE-002] `SyncActivityAggregator.kt:88-90` — `recompute(now)` called as a no-op on terminal-sticky guard

When `onLocalProgress` hits the terminal-sticky guard (line 88) it calls `recompute(now)` before returning. No entry changed, so the rebuilt `SyncActivityState` is structurally identical to the current value. `MutableStateFlow` uses equality to suppress downstream emissions, so no recomposition fires — but the O(n) sort + map rebuild still runs. Minor efficiency nit; not worth a fix unless the feed regularly sees 50+ entries.

---

## Fix-Loop Re-Verify (`4dc3742`)

### WARN-001 — Resolved

`SyncActivityAggregator.kt:78` now declares `private val _internal = MutableStateFlow(Internal.Empty)`. The side-channel `entries: MutableMap` field is gone. All four public callbacks (`onLocalProgress`, `onLocalTerminal`, `onRemoteProgress`, `onRemoteItemCreated`) use `_internal.update { current -> val copy = LinkedHashMap(current.entries); … ; publish(copy, now) }`. Every mutation is a CAS on the `MutableStateFlow` — no separate unsynchronized map. Verified on current HEAD.

All semantics preserved:
- **Stale eviction (60s):** `publish()` iterator prune at lines 271-284 — identical logic, now a pure function operating on the copy inside the CAS lambda.
- **Done linger (2s):** `DONE_LINGER_MS` constant unchanged; expiry check at line 275-277 intact.
- **Dedup local-wins:** `onRemoteProgress` early-return at lines 194-195 when `existing.row.origin == TransferOrigin.ThisDevice` — identical guard, now operating on `copy` from the CAS snapshot.

No race remains.

### WARN-002 — Resolved

`SyncState.kt:50` is now `val transfersAggregateFraction: Float = 0f` (constructor parameter). `SyncViewModel.observeAggregate()` at line 214 passes `transfersAggregateFraction = activity.aggregateFraction`. Single source of truth is `SyncActivityState.aggregateFraction` in the aggregator. Verified on current HEAD.

### `MappedStateFlow` — BLESSED

`SyncActivityAggregator.kt:333-349`. Assessment:

**Correctness:** `value` returns `transform(source.value)` — always fresh, zero latency. `replayCache` returns `listOf(value)` — matches `StateFlow` contract (single-element replay cache). `collect` delegates to `source.map(transform)` which never completes because `source` is a `StateFlow` (SharedFlow that never terminates); the `error(...)` line after the `collect` call is unreachable dead code satisfying the Kotlin type checker for the `Nothing` return type.

**`@OptIn(ExperimentalForInheritanceCoroutinesApi::class)`:** this annotation was added in coroutines 1.7 specifically for this use case — subclassing `StateFlow`/`SharedFlow` was previously unsupported. The project is on 1.10.2, so the API is stable enough for production use. The `@OptIn` is correctly scoped to the `private class` declaration; it does not propagate to any call site outside this file.

**One performance note (not a blocker):** `source.map(transform)` produces a plain cold `Flow`, not a `StateFlow`. It does not inherit `StateFlow`'s `distinctUntilChanged` suppression, so collectors receive an emission for every `_internal.update` even when the `SyncActivityState` projection is structurally identical (e.g. the local-wins no-op path in `onRemoteProgress` calls `publish` and writes an equal `activityState`). In practice `SyncViewModel.observeAggregate()` runs `_state.update { it.copy(...) }` on each such emission, which `MutableStateFlow` suppresses downstream because the new `SyncState` copy is equal to the previous one. No observable misbehaviour; the extra `copy` allocation per no-op event is negligible.

**Verdict: acceptable.** The implementation is correct, the experimental annotation is used appropriately, the class is `private` (file-scoped), and the alternative (`stateIn` with an injected `CoroutineScope`) would require threading a scope into a plain-Kotlin class that deliberately owns no lifecycle. No change needed.

---

## Critical Checks (from the review brief)

### 1. `onStart` pattern NOT regressed

**PASS.** `SyncViewModel.kt:91-105` — all five new collectors (`observeStatus`, `observeWifiOnly`, `observeLocalTransfers`, `observeRemoteTransfers`, `observeAggregate`) are inside the `if (!hasLoadedInitialData)` guard. The flag flips to `true` after all five launch. No `init {}` path, no unguarded re-entry. Pattern identical to the PR #114 reviewed version.

### 2. Dedup correctness (AC-required)

**PASS.** `SyncActivityAggregator.kt:152-155` — `onRemoteProgress` explicitly returns when `existing.row.origin == TransferOrigin.ThisDevice` (local wins). `onLocalProgress` (lines 83-111) overwrites a remote entry by writing a `TransferOrigin.ThisDevice` row and preserving `firstSeenMillis` from the remote entry (line 107). Both ERR-001 and ERR-002 paths are covered with dedicated assertions in `SyncActivityAggregatorTest.kt:42-66`.

### 3. `combine`/`flatMapLatest` footgun

**PASS — pattern not present.** The VM uses `filterIsInstance` + `onEach` + `launchIn` for the two parallel SSE collectors (`SyncViewModel.kt:181-195`). `observeAggregate` is a plain `aggregator.state.onEach { }.launchIn(viewModelScope)`. No `combine` feeding a `flatMapLatest` anywhere in the delta.

### 4. `MutableStateFlow.update{}` lambdas pure

**PASS.** All five `_state.update { it.copy(...) }` calls in `SyncViewModel` contain only pure `copy` expressions — no suspend calls, no I/O, no external state reads.

### 5. String resources for copy

**PASS.** Every user-visible string in `SyncScreen.kt` uses `stringResource(Res.string.*)`. The new `sync_empty_nothing_to_sync_title/subtitle` strings required by AC-W5a-2-026/027/028 are declared as resource keys (`SyncScreen.kt:57-58`).

### 6. `contentDescription` not `testTag`

**PASS.** `SyncScreen.kt` uses `Modifier.semantics { contentDescription = … }` throughout. No `testTag` in production rendering paths.

### 7. DS components stateless

**PASS.** `FoldioProgressBar.kt` and `FoldioOperationsPill.kt` carry no `remember { mutableStateOf(...) }` or `rememberXxxState()`.

### 8. Purpose-made transfer row (`SyncTransferItem`) — DS-reuse question

**ACCEPTABLE.** The dev's justification (`SyncScreen.kt:213-215`) is sound: `FileItemRow` has no progress-bar slot and adding one would require an optional progress parameter plus action-suppression flags, making the DS component more complex than the feature-specific composable. The deviation is documented inline. 40 lines of bespoke composable is the right call here.

### 9. `SyncEvent.ItemCreated` eviction via `itemId` — correctness

**ACCEPTABLE.** Defensively correct: `onRemoteItemCreated(event.itemId)` is a no-op for unknown keys (ERR-006 verified in `SyncActivityAggregatorTest.kt:150-155`). The 60s stale timeout backstop is in place. The `[AMBIGUOUS]` flag at `SyncViewModel.kt:176` is correctly documented. See NOTE-001 for the missing negative test.

---

## OOS Guards

| Guard | Status |
|---|---|
| No failed/recent section content | PASS |
| No conflicts section content | PASS |
| No batch-sheet redesign | PASS |
| No cancel/pause controls on rows | PASS (pill `onClick = {}` placeholder) |
| No download progress | PASS |

---

## Full Checklist

| Check | Result |
|---|---|
| Domain layer has no platform imports | PASS |
| Data layer DTOs mapped at boundary | PASS |
| Presentation depends on domain interfaces | PASS |
| DI: `singleOf`/`viewModelOf` bind interfaces | PASS |
| ViewModel uses `StateFlow<State>` | PASS |
| One-time events use `Channel` + `receiveAsFlow` | PASS |
| Screen composable is stateless | PASS |
| No `runBlocking` in production code | PASS |
| No unstructured concurrency (no `GlobalScope`) | PASS |
| `combine`→`flatMapLatest` footgun absent | PASS |
| No credentials or keys in source | PASS |
| No logging of `uploadId`, `displayName` beyond UI | PASS (SEC-001/002) |
| `SyncActivityAggregator.entries` thread-safe | **WARN-001** |
| `transfersAggregateFraction` single derivation | **WARN-002** |
| `onStart` guard pattern intact | PASS |
| Dedup local-wins verified + tested | PASS |
| `LazyColumn` uses `key(uploadId)` | PASS (`SyncScreen.kt:203`) |
| No side effects in composable body | PASS |
| `FoldioScaffold` used, no nested Scaffold | PASS |
| No `windowInsets = WindowInsets(0)` | PASS |
| ViewModel does not import Route classes | PASS |
| DS components stateless | PASS |
