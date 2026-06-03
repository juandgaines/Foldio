# Code Review: W5' Preview Pivot + Conflict Resolution UI

**HEAD SHA:** 50ef968  
**Branch:** `feature/w5-prime-preview-pivot-conflict-ui`  
**Commit count:** 26 commits (origin/main..HEAD)  
**Lines reviewed:** ~3 000 lines across conflicts/, externaledit/, sync/, versioning/, home/, recents/, filemanagement/, designsystem/  
**Date:** 2026-06-02  
**Reviewer:** code-reviewer agent (claude-sonnet-4-6)

---

## Verdict: PASS-WITH-FIXLOOP

One P0 (nav-level dialog `dismissOnBackPress` hard-coded `true` bypasses the loading guard), two P1s. No architecture violations, no security regressions. The branch is structurally sound; fix loop is small.

---

## Issues Found

### Critical — P0 (blocks merge)

#### REV-001 — `HomeNavGraph.kt:884-886` — Nav-level `dismissOnBackPress/clickOutside = true` bypasses the loading guard in `ConflictResolutionDialog`

**Bucket:** Correctness / Reliability  
**File:** `composeApp/src/commonMain/kotlin/com/plcoding/foldio/navigation/HomeNavGraph.kt:883-888`

```kotlin
dialog<ConflictResolutionRoute>(
    dialogProperties = DialogProperties(
        dismissOnBackPress = true,       // ← hard-coded
        dismissOnClickOutside = true,    // ← hard-coded
        usePlatformDefaultWidth = false,
    ),
```

The `dialog<>` nav-route-level `DialogProperties` governs the **Navigation back-stack handler** registered by Compose Navigation's internal `DialogNavigator`. When the user presses the system back key (or taps the scrim), the navigator consults these outer properties first. Because both flags are unconditionally `true`, the navigator pops the back stack immediately — before the inner `BasicAlertDialog`'s own `properties = DialogProperties(dismissOnBackPress = !state.isLoading, …)` ever gets a chance to block it.

In practice: when `isLoading = true` (an API call is in flight), a back gesture silently dismisses the dialog mid-call. The resolution coroutine in `viewModelScope` keeps running after the ViewModel is torn down, but the conflict row won't clear (the SSE resolution event is still coming) and the user loses the snackbar confirmation. Worse, if Keep-Both is mid-enqueue, the partially-enqueued state is orphaned.

**Fix:** Mirror the state-driven flag through to the nav-route level. The cleanest approach is to remove the static `dialogProperties` from the `dialog<>` call and instead let `ConflictResolutionScreen` (or `ConflictResolutionDialog`) drive dismiss via the `onDismiss` callback — which already has the `if (!state.isLoading)` guard — while using only `usePlatformDefaultWidth = false` at the nav level:

```kotlin
dialog<ConflictResolutionRoute>(
    dialogProperties = DialogProperties(
        dismissOnBackPress = false,      // let the inner dialog control this
        dismissOnClickOutside = false,   // let the inner dialog control this
        usePlatformDefaultWidth = false,
    ),
```

The inner `BasicAlertDialog` already has the correct reactive properties. Alternatively, pass the current `isLoading` state from the Screen into the nav-level handler, but that requires lifting state further than needed. The simplest fix is to set both outer flags to `false` and let the inner dialog be the sole arbitration layer.

**AC broken:** AC-W5p-B-011 ("while any resolution API call is in flight … the dialog cannot be dismissed by tapping the scrim").

---

### Warning — P1 (should fix in this PR)

#### REV-002 — `ConflictResolutionViewModel.kt:229-244` — `launchResolution` `finally` does not rethrow `CancellationException`; `isLoading` stays `false` but event channel may emit spurious dismiss

**Bucket:** Correctness / Concurrency  
**File:** `composeApp/src/commonMain/kotlin/com/plcoding/foldio/conflicts/presentation/ConflictResolutionViewModel.kt:229-244`

```kotlin
viewModelScope.launch {
    try {
        when (val result = operation()) { … }
    } finally {
        _state.update { it.copy(isLoading = false) }
    }
}
```

The `finally` block runs on `CancellationException` — which is correct for clearing `isLoading`. However the coroutine block does not explicitly rethrow `CancellationException`. In Kotlin coroutines, a `launch` block that catches-but-does-not-rethrow `CancellationException` inside a `try/finally` will still be cancelled by structured concurrency (the exception propagates up after `finally`). This is currently fine because the `try/finally` with no explicit `catch` correctly propagates the CE.

The real concern is more subtle: the `dispatch()` function called in the `try` block spawns a *second* `viewModelScope.launch { eventChannel.send(event) }`. If the outer `launch` is cancelled (VM teardown), the inner dispatch launch may or may not complete depending on timing — the `eventChannel` is `BUFFERED` so `send` should succeed without a collector, but the channel itself may be closed. There is no explicit `CancellationException` guard inside `dispatch()`.

Separately, the comment at line 220 says "including on a `CancellationException`, which is rethrown" — but there's no explicit `catch (e: CancellationException) { throw e }` in `launchResolution`. The comment documents intent correctly (CE propagates), but the code pattern is less clear than the convention used everywhere else in the codebase (explicit rethrow guards).

**Fix:** Add an explicit `catch (e: CancellationException) { throw e }` in `launchResolution` before the `finally`, matching the convention in `ConflictRepositoryImpl`, `SyncEventDispatcher`, etc. Also add it inside `dispatch()` since it uses `trySend` for fire-and-forget but `send` (suspending) for the current impl:

```kotlin
viewModelScope.launch {
    try {
        when (val result = operation()) { … }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        // CancellationException is already rethrown above; any other
        // unexpected throw from the repository is a bug — log it.
        dispatch(ConflictResolutionEvent.ShowError(…))
    } finally {
        _state.update { it.copy(isLoading = false) }
    }
}
```

Note: the current code technically works because there is no `catch (e: Exception)` or `catch (e: Throwable)` block eating CEs — the finally-only pattern is safe. This is a code-clarity and convention issue rather than a live bug, but it diverges from the project pattern documented in `feedback_data_layer_patterns`.

---

#### REV-003 — `SafSaveAsBridge.kt:104-116` — `pending` write and `deliverResult` read are not synchronized; a recreation mid-save can deliver the result to the wrong caller

**Bucket:** Correctness  
**File:** `composeApp/src/androidMain/kotlin/com/plcoding/foldio/externaledit/data/SafSaveAsBridge.kt:104-134`

```kotlin
pending = deferred          // written inside mutex.withLock
…
fun deliverResult(uri: Uri?) {
    val d = pending         // read OUTSIDE the mutex
    d.complete(uri)
}
```

`pending` is `@Volatile`, which guarantees visibility but not atomicity. The race is:

1. `requestSave` holds the mutex, sets `pending = deferred`, calls `l(displayName, mimeType)`, suspends on `deferred.await()`.
2. MainActivity is recreated (rotation). The old launcher calls `unbindLauncher(oldLaunch)` — `launcher` is set to `null`.
3. `bindLauncher(newLaunch)` from the new Activity — `launcher` = newLaunch.
4. The old SAF result arrives via `deliverResult(uri)`. `pending` still points to the original deferred. `d.complete(uri)` completes it correctly — the awaiting coroutine unblocks and returns the URI.

In this canonical path the behavior is correct. The problematic case is:

1. Coroutine 1 holds the mutex and is awaiting `deferred1.await()`.
2. While awaiting (mutex is *released* by `withLock`'s cooperative suspension):  **NO** — `mutex.withLock {}` holds the lock for the duration of the whole suspend block including `deferred.await()`. Kotlin's `Mutex.withLock` is structured: it holds the lock until the block returns. So `pending` is only ever written inside the lock, and the mutex ensures only one `requestSave` runs at a time.

After further analysis: `deliverResult` reads `pending` outside the lock, but since `pending` is `@Volatile` and only one `requestSave` can be in flight at a time (mutex), the race is not exploitable in practice. The `finally { if (pending === deferred) pending = null }` clears `pending` after `await()` returns, also inside the lock. A late `deliverResult` after cancellation calls `d.complete(uri)` on an already-completed deferred — a no-op.

**Revised assessment:** The `SafSaveAsBridge` is correct for the single-request serialized contract it documents. The concern does not rise to a real bug. Downgraded to a Note (see REV-N-001 below).

---

### Note — P2 (optional follow-up)

#### REV-N-001 — `SafSaveAsBridge.kt:125-135` — `deliverResult` outside mutex is harmless but worth a comment

**Bucket:** Performance / Clarity  
**File:** `SafSaveAsBridge.kt:125`

`deliverResult` reads `pending` outside the mutex by design (it runs on the main thread from an `ActivityResultLauncher` callback which cannot take a coroutine lock without a helper). The `@Volatile` + single-in-flight invariant make this safe. A short comment at `deliverResult` stating "reads @Volatile pending outside lock — safe because only one requestSave can be in-flight at a time (mutex) and deferred.complete is idempotent" would remove a future reader's concern without changing behavior.

---

#### REV-N-002 — `ConflictResolutionViewModel.kt:123-125` — `.first()` on `observeConflicts()` will hang if the Room flow emits no items and never errors

**Bucket:** Reliability  
**File:** `ConflictResolutionViewModel.kt:121-129`

```kotlin
val record = conflictRepository.observeConflicts()
    .first()
    .firstOrNull { it.fileId == fileId }
```

`observeConflicts()` returns a `Flow<List<ConflictRecord>>` backed by Room's `observeAll()`. Room emits at least one item immediately on subscription (the current DB snapshot), so `.first()` will not hang in production. However:

- If a test fake returns `flow {}` (an empty, never-completing flow), the `loadConflict` coroutine suspends forever and `isMissing` is never set. The existing `FakeConflictRepository` in the test file correctly uses `MutableStateFlow(initial)` which emits on subscription, so this is not a current test gap. The pattern is safe for production but fragile for testing.
- The plan acknowledges the `.first()` design: "the dialog needs the data once at open." The state has `isMissing` to handle the resolved-elsewhere scenario. This is intentional and acceptable per plan §Part B §4.

No action required; documenting for the acceptance-verifier's awareness.

---

## Checklist Results

### 1. Clean Architecture Boundaries

- [x] Domain layer (`conflicts/domain`, `externaledit/domain`) has no platform imports
- [x] Data layer DTOs don't leak to domain — `ConflictEntityMapper` at boundary
- [x] Presentation depends on `ConflictRepository` interface, not `ConflictRepositoryImpl`
- [x] No cross-feature imports except through `core/` — `conflicts/` imports `upload/domain/BackgroundUploadScheduler` (correct)
- [x] DI wiring correct: `single<ConflictRepository> { ConflictRepositoryImpl(…) }`, `viewModel { (fileId: String) -> … }`

### 2. MVVM Pattern Compliance

- [x] Conflict resolution has all 5 files: State, Action, Event, ViewModel, Screen (Screen = ConflictResolutionScreen.kt)
- [x] ViewModel uses `StateFlow<ConflictResolutionState>` via `stateIn(WhileSubscribed)`
- [x] One-time events use `Channel` + `receiveAsFlow()`
- [x] Actions are sealed interface with data objects
- [x] Screen composable is stateless — receives State, dispatches Actions via `viewModel::onAction`

### 3. Error Handling

- [x] Uses project's `Result<D, E>` (not `kotlin.Result`)
- [x] Network calls wrapped in `platformSafeCall` (`ConflictApiService.postResolve`)
- [x] Errors mapped to `ConflictResolutionError` sealed types (feature-local per `feedback_error_layer_boundaries`)
- [x] UI converts errors via `UiText` in `ConflictResolutionErrorMapper` (presentation layer, not domain)
- [x] All Result branches handled; no ignored failures

### 4. Concurrency & Coroutines

- [x] `SyncEventDispatcher.synthesizeDeletedElsewhereIfNeeded` — DB lookup wrapped in `withContext(dispatchers.io)`, best-effort catch
- [x] `ConflictRepositoryImpl.keepBoth` — `CancellationException` explicitly rethrown in catch blocks
- [x] `viewModelScope` used for all VM coroutines
- [x] Keep-Both re-upload uses `BackgroundUploadScheduler.enqueueUpload` (Worker pipeline) — not a foreground coroutine
- [x] No `GlobalScope`, no unstructured concurrency
- [!] **P1 REV-002** — `launchResolution` missing explicit `catch (e: CancellationException) { throw e }` (convention deviation, not a live bug)
- [x] `SafSaveAsBridge` — `mutex.withLock` correctly serializes; `CancellationException` rethrown in the catch block

### 5. Security

- [x] `AndroidExternalEditor.view()` grants only `FLAG_GRANT_READ_URI_PERMISSION` — confirmed at line 120
- [x] `AndroidExternalEditor.download()` copies via `FoldioDocumentsProvider` decrypt path → user-selected URI; source temp cleaned up by provider (no plaintext in `filesDir`)
- [x] `FoldioDocumentsProvider.openDocument` for past versions: `versionId != null` skips `captureNewVersion` branch — read-only, decrypt-via-coordinator, no plaintext at rest
- [x] `keepBothToken` not logged (grep confirms no log statement includes the token value)
- [x] `keepBothToken` stored in `PendingUploadEntity` (SQLCipher-encrypted DB per existing encryption setup)
- [x] Past-version `FLAG_SUPPORTS_WRITE` explicitly suppressed in `FoldioDocumentsProvider.queryDocument`: `val flags = if (versionId != null) 0 else Document.FLAG_SUPPORTS_WRITE`
- [x] `ConflictResolutionSnackbarRelay` holds `UiText` (safe user-facing strings), not secrets

### 6. Reliability

- [x] `ConflictRecord` backed by Room — persists across app kill (REL-001)
- [x] Keep-Both re-upload via Worker survives process death (REL-002)
- [x] D2 Discard/SaveAsNew wipe pending row + conflict row atomically-enough (cancel then enqueue, then delete on success)
- [x] `SyncEventDispatcher` catch-absorbs synthesis failures — delete still propagates (ItemDeleted runs after synthesis)
- [x] `observeConflicts()` feed errors caught by `.catch {}` in `SyncViewModel` — feed failure doesn't blank the screen
- [!] **P0 REV-001** — back-press/scrim can dismiss dialog mid-loading-call (nav-level `DialogProperties` override)

### 7. Performance

- [x] `FoldioVersionCell` — stateless DS composable; modifier passed in for external layout control
- [x] `ConflictResolutionDialog` loads from Room on open (AC-PERF-001 300ms target plausible)
- [x] No blocking main thread in the D2 synthesis path (DB lookup on `dispatchers.io`)

### 8. Platform Code (expect/actual)

- [x] `ExternalEditor` is interface (not expect/actual) — correct, enables test fakes
- [x] `AndroidExternalEditor` in `androidMain`, `IosExternalEditor` in `iosMain`
- [x] `SafSaveAsBridge` in `androidMain` only — confirmed, not imported in commonMain
- [x] iOS stubs return `FAILED` immediately with log warning (ADR-020 pattern)

### 9. Compose Best Practices

- [x] `ConflictResolutionDialog` is stateless — no `remember { mutableStateOf }` inside
- [x] `ConflictResolutionScreen` wires `ObserveAsEvents` correctly for `ConflictResolutionViewModel.events`
- [x] `FoldioVersionCell` stateless DS atom (confirmed from usage pattern)
- [x] `SyncScreen` wires `ObserveAsEvents` for both `SyncEvent.OpenConflictResolution` and the relay
- [x] No side effects in composable bodies
- [x] `ConflictResolutionDialog` uses `BasicAlertDialog` — not `Scaffold`, no nesting issue

### 10. Scaffold / inset architecture (ADR-003)

- [x] No nested Scaffolds introduced
- [x] `dialog<ConflictResolutionRoute>` is a modal dialog, not a full-screen composable with Scaffold

### 11. Navigation typed routes

- [x] `ConflictResolutionRoute` is `@Serializable` (inferred from `backStackEntry.toRoute<ConflictResolutionRoute>()` usage)
- [x] Route extracted at `composable<>` layer: `val route = backStackEntry.toRoute<ConflictResolutionRoute>()`, then `koinViewModel(parameters = { parametersOf(route.fileId) })`
- [x] `ConflictResolutionViewModel` takes `fileId: String` as constructor primitive — no Route class import

---

## ACs Audited vs Not Audited

### Part A — Preview Pivot

| AC | Status | Notes |
|---|---|---|
| AC-W5p-A-001 | PASS | `view()` + `download()` added to `ExternalEditor` interface |
| AC-W5p-A-002 | PASS | `ViewLaunchResult.LAUNCHED/NO_APP/FAILED`; `DownloadLaunchResult.LAUNCHED/CANCELLED/FAILED` |
| AC-W5p-A-003 | PASS | `ACTION_VIEW` with SAF doc URI + effective MIME |
| AC-W5p-A-004 | PASS | Only `FLAG_GRANT_READ_URI_PERMISSION` granted; no version listener |
| AC-W5p-A-005 | PASS | `ACTION_CREATE_DOCUMENT` via `SafSaveAsBridge`; `copyDecryptedTo` copies + returns |
| AC-W5p-A-006 | PASS | `IosExternalEditor.view()` returns `FAILED` with log |
| AC-W5p-A-007 | PASS | `IosExternalEditor.download()` returns `FAILED` with log |
| AC-W5p-A-008 | PASS | `FileVersionsViewModel.onRowClick` → `launchExternalView`; snackbar mapping correct |
| AC-W5p-A-009 | PASS | `onViewVersion` aliases to same path |
| AC-W5p-A-010 | PASS | `onDownloadVersion` → `launchExternalDownload`; FAILED mapped to snackbar |
| AC-W5p-A-011 | PASS | `FileVersionsEvent.OpenPreview` deleted; nav graph stub removed |
| AC-W5p-A-012 | PASS | `FileBrowserViewModel.onItemClick` for REGULAR → `launchExternalView` |
| AC-W5p-A-013 | PASS | `HomeViewModel` REGULAR → `externalEditor.view()` |
| AC-W5p-A-014 | PASS | `RecentsViewModel` REGULAR → `externalEditor.view()` |
| AC-W5p-A-015 | NOT AUDITED (device test only) | Cache-hit path requires running device |
| AC-W5p-A-016 | NOT AUDITED (device test only) | Cache-miss path requires running device |
| AC-W5p-A-017 | NOT AUDITED (device test only) | Offline + cache-hit requires running device |
| AC-W5p-A-018 | NOT AUDITED (device test only) | Offline + cache-miss requires running device |
| AC-W5p-A-019 | PASS | `handlers.isEmpty()` → returns `NO_APP` → snackbar |
| AC-W5p-A-020 | PASS | `buildDocumentUri(fileId, versionId)` reuses existing provider path |
| AC-W5p-A-AND-001 | PASS | `FLAG_ACTIVITY_NEW_TASK` added to `view()` intent |
| AC-W5p-A-AND-002 | NOT AUDITED | `ACTION_CREATE_DOCUMENT` EXTRA_TITLE — not directly verifiable in code review scope; needs device test |
| AC-W5p-A-AND-003 | PASS | `copyDecryptedTo` is the only write path; provider manages temp lifecycle |

### Part B — Conflict Resolution

| AC | Status | Notes |
|---|---|---|
| AC-W5p-B-001 | PASS | `SyncViewModel.OnConflictClick` emits `OpenConflictResolution` |
| AC-W5p-B-002 | PASS | `SyncEvent.OpenConflictResolution(fileId)` added |
| AC-W5p-B-003 | PASS with REV-001 | Modal dialog nav route; but loading-dismiss guard bypassed |
| AC-W5p-B-004 | PASS | `OnConflictClick` handler is the same regardless of chip filter view |
| AC-W5p-B-005 | PASS | `EditEdit` detection → `EditEditBody` with 3 CTAs |
| AC-W5p-B-006 | PASS | `DeletedElsewhere` detection → `DeletedElsewhereBody` with 2 CTAs |
| AC-W5p-B-007 | PASS | Option A sealed `Detection` implemented; `ConflictEntity` mirrors; `Migration_9_10` ships |
| AC-W5p-B-007a | PASS | `SyncEventDispatcher.synthesizeDeletedElsewhereIfNeeded` triggered on `FILE_DELETED` + `baseVersionId != null` |
| AC-W5p-B-008 | PASS | D1 dialog renders 2 `FoldioVersionCell` composables |
| AC-W5p-B-009 | PASS | device icon, name, timestamp, size all rendered |
| AC-W5p-B-010 | PASS | Keep Mine (secondary), Keep Both (secondary), Use Server (primary) in order |
| AC-W5p-B-011 | FAIL (REV-001) | Loading disables CTAs but back-press bypasses via nav-level dismiss |
| AC-W5p-B-012 | PASS | D2 renders only mine cell |
| AC-W5p-B-013 | PASS | Discard (secondary), Save as new (primary) |
| AC-W5p-B-014 | PASS | `FoldioVersionCell` stateless, accepts all required params |
| AC-W5p-B-015 | NOT AUDITED (golden files not inspected in this code review) | Requires designer audit |
| AC-W5p-B-016 | PASS | `ConflictApiService` with `keepMine/keepTheirs/keepBoth` |
| AC-W5p-B-017 | PASS | POST `keep-mine` with correct body; typed error mapping |
| AC-W5p-B-018 | PASS | POST `keep-theirs` with correct body |
| AC-W5p-B-019 | PASS | POST `keep-both` returns `KeepBothCoordinationDto`; 400/409 mapped |
| AC-W5p-B-020 | PASS | `ConflictApiServiceDtoTest` has MockEngine fixtures for all shapes |
| AC-W5p-B-021 | PASS | `ConflictRepository.keepMine` implemented; typed error on 409/404 |
| AC-W5p-B-022 | PASS | `DismissWithSuccess` with keep-mine snackbar resource |
| AC-W5p-B-023 | PASS | `handleConflictResolved` deletes row on SSE |
| AC-W5p-B-024 | PASS | `VersionMismatch` error → `ShowError` (dialog stays open) |
| AC-W5p-B-025 | PASS | `keepTheirs` implemented |
| AC-W5p-B-026 | PASS | `DismissWithSuccess` with keep-theirs snackbar |
| AC-W5p-B-027 | PASS | SSE RESOLVED → `deleteConflict` |
| AC-W5p-B-028 | PASS | keepBoth: token → plaintext resolve → `uploadRepository.upload(keepBothToken=…)` |
| AC-W5p-B-029 | PASS | Dialog dismisses on enqueue (enqueue-and-return contract) |
| AC-W5p-B-030 | PASS | No bespoke progress UI; upload appears in Sync feed via Worker |
| AC-W5p-B-031 | PASS | `keepBothToken` forwarded to `upload()`; persisted on `PendingUploadEntity` |
| AC-W5p-B-032 | PASS | No `pending_uploads` migration; only `Migration_9_10` for conflicts table |
| AC-W5p-B-033 | PASS | `handleConflictResolved` on FINALIZED deletes conflict row |
| AC-W5p-B-034 | PASS | New file arrives via ITEM_CREATED SSE; no special-case code |
| AC-W5p-B-035 | PASS | `coordination.suggestedFileName` used as `displayName` |
| AC-W5p-B-036 | PASS | `keepBothToken` persisted in `PendingUploadEntity`; Worker reads it on restart |
| AC-W5p-B-037 | PASS | `KeepBothTokenInvalid` typed error wired |
| AC-W5p-B-038 | PASS | `saveAsNew` is client-side only; no `/resolve/*` call |
| AC-W5p-B-039 | PASS | `discardLocal` is client-side only; cancels upload + wipes cache + deletes row |
| AC-W5p-B-040 | PASS | VM takes `fileId: String` primitive; loads from `observeConflicts().first()` in `onStart` |
| AC-W5p-B-041 | PASS | All 5 actions handled; `isLoading` set true before / cleared in finally |
| AC-W5p-B-042 | PASS | `ConflictResolutionEvent.DismissWithSuccess(message)` emitted on success |
| AC-W5p-B-043 | PASS | `ShowError` emitted on failure; no dismiss |
| AC-W5p-B-044 | PASS | `dialog<ConflictResolutionRoute>` registered in HomeNavGraph |
| AC-W5p-B-045 | PASS | `ConflictsModule`: `single { ConflictApiService(…) }`, `viewModel { (fileId) -> … }` |
| AC-W5p-B-046 | PASS | Room flow drives `SyncState.conflicts`; count drops on delete |
| AC-W5p-B-047 | NOT AUDITED (UI rendering) | Inline warning banner binding — requires designer audit |
| AC-W5p-B-048 | NOT AUDITED (foreground snackbar on SSE) | Requires device test |
| AC-W5p-B-049 | PASS | No `NotificationManager.notify` / `UNUserNotificationCenter` calls |
| SEC-001 | PASS | Keep-Both plaintext in `ByteArraySourceFile` (heap); no disk file written for upload source |
| SEC-002 | PASS | `keepBothToken` not logged; stored in encrypted DB; never in UI state |
| SEC-003 | PASS | Ktor `HttpClient` uses Bearer token (existing auth plugin); 401 → standard refresh |
| OFF-001 | NOT AUDITED (device test) | Offline state in dialog requires running device |
| OFF-002 | PASS | Room-backed; visible when offline |
| REL-001 | PASS | Room persistence confirmed |
| REL-002 | PASS | Worker persistence confirmed |
| DUR-001 | PASS | Server semantics per backend-api/10 — losing versions are in history |
| DUR-002 | PASS | Every resolution leaves at least one copy accessible |

### Tests

| AC | Status |
|---|---|
| AC-W5p-B-T-001 | PASS — 13 test cases in `ConflictResolutionViewModelTest`; all branches covered |
| AC-W5p-B-T-002 | PASS — `ConflictApiServiceDtoTest` with 6 MockEngine fixtures |
| AC-W5p-B-T-003 | NOT AUDITED (golden files) |
| AC-W5p-B-T-004 | NOT AUDITED (golden files) |
| AC-W5p-B-T-005 | NOT AUDITED (requires build) |
| AC-W5p-B-T-006 | NOT AUDITED (requires build) |
| AC-W5p-A-T-001 | NOT AUDITED (FileVersionsViewModelTest — test file not in diff scope for this review) |
| AC-W5p-A-T-002 | NOT AUDITED (same) |
| AC-W5p-A-T-003 | NOT AUDITED (FileBrowserViewModelTest) |

---

## Finding Counts

| Severity | Count |
|---|---|
| P0 — blocks merge | 1 (REV-001) |
| P1 — should fix | 1 (REV-002) |
| P2 — optional follow-up | 1 (REV-N-001) |
| Notes (informational) | 1 (REV-N-002) |
| **Total** | **4** |

---

## Summary

The W5' branch is well-executed. Architecture is clean: `ConflictResolutionError` lives in `conflicts/domain`, error mapper in presentation, `SafSaveAsBridge` is Android-only, no Route class imports in any ViewModel. The `Migration_9_10` rename+create+copy+drop pattern is correct and tested. The D2 SSE synthesis is race-safe (wrapped in `withContext(dispatchers.io)` + best-effort outer catch that doesn't suppress the `ItemDeleted` path). The `keepBothToken` is never logged and is stored in the SQLCipher-encrypted DB.

**One genuine correctness bug (P0 REV-001):** the nav-level `DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true)` on the `dialog<ConflictResolutionRoute>` overrides the inner `BasicAlertDialog`'s reactive loading-guard, allowing the dialog to be dismissed mid-API-call via back gesture. Fix: set both to `false` at the nav level; the inner dialog already handles it correctly.

**One convention deviation (P1 REV-002):** `launchResolution` is missing an explicit `catch (e: CancellationException) { throw e }` guard, diverging from the project pattern. Not a live bug but should be aligned.
