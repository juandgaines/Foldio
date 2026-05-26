# Code Review: W5a — Sync Row v2 + Bug-1/Bug-2 Fixes

## Summary

PASS overall. All four check buckets are clean. No architecture violations, no data races, no security leaks. Three notes (non-blocking) documented below.

---

## Issues Found

### Critical (Must Fix)

None.

### Warning (Should Fix)

None.

### Note (Consider)

**[NOTE-001]** `UploadProgressObserver.android.kt:165–193` — `observeRunning()` performs `pendingUploadDao.findById(uploadId)` inside a `.map { workInfos -> workInfos.mapNotNull { ... } }` lambda on `getWorkInfosByTagFlow`. The `.map` operator on Flow accepts a `suspend` lambda, so the Room suspension is safe — Room is main-safe and dispatches internally. This is consistent with `feedback_data_layer_patterns.md`. No change required; noting it because the suspend call inside a non-transform operator is easy to miss in review.

**[NOTE-002]** `SyncActivityAggregator.kt:189–206` — When `onLocalTerminal(Failed)` fires for an upload that went directly from ENQUEUED to FAILED (no prior `onLocalProgress` emission, so `existing == null`), the `seedEntry` path creates a row with `sizeBytes = null` and `parentId = null`. The Failed card will render without folder/size segments in this case. This is the documented nullable fallback (spec §3 / KDoc on `SyncFailedRow.sizeBytes`) and is correct. Calling it out for completeness so the designer audit knows this state exists.

**[NOTE-003]** `SyncScreen.kt:786–810` — `SyncScopeChipsRow` holds `rememberScrollState()` locally. This is acceptable for a screen composable (not a DS component), and the scroll position is ephemeral UI state that does not need to survive configuration changes. No action needed; recorded per the DS-stateless rule boundary so future developers don't question it.

---

## Bucket-by-Bucket Results

### Bucket 1: `getCachedItem` usage

- **Room-only, no network:** `FileRepositoryImpl.kt:191–192` — implementation is `itemDao.getById(id)?.toDomain()`. No network call. PASS.
- **Called off the Main-confined VM scope:** `SyncViewModel.kt:251–253` — called inside `viewModelScope.launch { ... }` which runs on the Main dispatcher. Room is main-safe; no `withContext` wrapping is needed and none is present. PASS.
- **`folderNameCache` / `resolvingParentIds` maps only touched from viewModelScope:** All reads and writes to both maps occur in `observeAggregate()` (via `.launchIn(viewModelScope)`) and inside `viewModelScope.launch { ... }` in `resolveFolderNames()`. Both are Main-confined. No concurrent access from background threads. PASS.
- **Dedup guard (`resolvingParentIds`):** `SyncViewModel.kt:246–260` — correctly gates on `it !in folderNameCache && it !in resolvingParentIds` before adding to the set and launching. Set is cleared per-id after the lookup completes (`resolvingParentIds -= parentId`). A cache miss (`null` result) does not populate `folderNameCache`, so a subsequent emission will retry — this is correct per the KDoc ("no `null` value is ever cached"). PASS.

### Bucket 2: `onStart` guard intact

- **Guard check:** `SyncViewModel.kt:119–126` — `hasLoadedInitialData` flag gates the four observer launches. Set to `true` before the `stateIn` can refire `.onStart` on re-entry. PASS.
- **All four new collectors inside the guarded block:** `observeStatus()`, `observeWifiOnly()`, `observeLocalTransfers()`, `observeAggregate()` — all called within the `if (!hasLoadedInitialData)` block. PASS.
- **`MutableStateFlow.update{}` pure:** `SyncViewModel.kt:275–286`, `289–293`, `340–361` — all `.update { }` lambdas are pure (no suspend calls, no external state mutations inside the lambda body). PASS.

### Bucket 3: Cancel flow

- **`OnCancelTransfer` → `aggregator.cancelTransfer` (optimistic) + `uploadRepository.cancel` in viewModelScope:** `SyncViewModel.kt:206–211` — aggregator removal happens synchronously before the coroutine is launched. The subsequent `viewModelScope.launch { uploadRepository.cancel(uploadId) }` is fire-and-forget; no result is checked (documented as intentional: "a failed cancel is not an actionable user error"). PASS.
- **`cancelTransfer` only evicts non-terminal rows:** `SyncActivityAggregator.kt:233–243` — status guard checks `Queued || Uploading` before `copy.remove(uploadId)`. Done and Failed rows are immune. PASS.
- **`CancellationException` propagated:** `UploadRepositoryImpl.kt:342–343` — `CancellationException` is rethrown from the scheduler-cancel catch block. The outer `viewModelScope.launch` will handle it correctly on VM teardown. PASS.
- **No crypto in VM:** `SyncViewModel.kt` — no `MasterKeyVault`, `MasterKeyStore`, or cipher references anywhere in the file. PASS.

### Bucket 4: Bug-1 always-on `init` collector

- **`_status` driven by always-on `init` collector over `gate`:** `KtorSyncRepository.kt:162–177` — `applicationScope.launch { gate.collect { decision -> _status.value = decision.idleStatus() } }` is unconditional (not inside `events`'s `WhileSubscribed` upstream). The `gate` flow itself carries `distinctUntilChanged()` (`KtorSyncRepository.kt:160`), so the #111 fix is intact. PASS.
- **No double-drive flicker of SYNCED:** The `init` collector only maps through `idleStatus()`, which returns `CONNECTING` (not `SYNCED`) when `shouldConnect == true`. The `SYNCED` transition lives exclusively in `openSseFlow()` (`_status.value = SyncStatus.SYNCED` at `KtorSyncRepository.kt:240`) which runs only when the SSE handshake succeeds. The two writers (`init` idle-status + SSE SYNCED) are structurally disjoint: the init collector only fires when gate state changes; the SSE writer only fires on a live socket. A momentary `CONNECTING` followed by `SYNCED` on reconnect is correct and intentional, not a flicker. PASS.
- **`distinctUntilChanged` on `gate` unchanged:** `KtorSyncRepository.kt:160` — still present, guarding both the `init` collector and `events.flatMapLatest`. PASS.
- **KtorSyncRepositoryTest compile:** The test suite exercises `shouldRetry` directly via the package-internal seam. The `_status` field and `gate` are still internal; no test API surface changed by the `init` block refactor. PASS.
- **`UploadRunningProgress` defaulted fields don't break call sites:** `sizeBytes` and `parentId` both default to `null` (`UploadProgressObserver.kt:76–82`). All pre-existing callers that don't pass these fields compile without change; tests that construct `UploadRunningProgress(uploadId, displayName, fraction)` are unaffected. PASS.

### Supporting checks

- **`SyncEvent.ShowError` wired in nav graph:** `HomeNavGraph.kt:453–466` — `ObserveAsEvents(viewModel.events) { event -> when (event) { is SyncEvent.ShowError -> snackbarHostState.showSnackbar(...) } }` is present and complete. No dropped events. PASS.
- **Strings via `stringResource`:** All user-facing strings in `SyncScreen.kt` use `stringResource(Res.string.*)`. No bare apostrophes in `strings.xml` for the new keys. PASS.
- **DS components stateless:** `FoldioOperationsPill.kt` — no `remember { mutableStateOf(...) }` or `rememberXxxState()`. PASS.
- **`FileTypeIcon` size param defaulted / backward-compatible:** `FileTypeIcon.kt:34–41` — `containerSize`, `glyphSize`, and `shape` all have defaults. All pre-existing call sites continue to compile and render at the original 40dp/24dp/8dp defaults. PASS.
