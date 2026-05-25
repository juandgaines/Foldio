# Code Review: W5a-2 Local-Only Transfer Feed (ADR-016 + DEV-W5a-2-003)

## Summary

PASS with two notes. The removal of the remote-transfer path is complete and correct: every deleted symbol (`TransferOrigin`, `onRemoteProgress`, `onRemoteItemCreated`, `REMOTE_STALE_MS`, `PROGRESS_SAMPLE_MS`, `observeRemoteTransfers`, `lastProgressMillis` field, origin strings) is confirmed absent from `composeApp/src/` (commonMain, androidMain, iosMain, commonTest). The `onStart` guard is intact. Local behavioral rules (monotonic clamp, Done-linger, Failed-evicts-now, first-seen ordering, CAS `update{}`) are all correct. No W5a-3/4/5 scope creep. Two stale KDoc/comment fragments slipped through that should be cleaned up before merge.

---

## Issues Found

### Critical (Must Fix)

_None._

### Warning (Should Fix)

_None._

### Note (Consider)

- **[NOTE-001]** `SyncActivityAggregator.kt:94-98` — KDoc for the `Entry` data class still references `[lastProgressMillis]` as a bookkeeping field alongside `[firstSeenMillis]`. That field was removed in this PR; the reference is now a dead Kdoc link that will produce a compiler warning on strict KDoc tooling and mislead future readers.

  Fix: change the description from `"used for ordering ([firstSeenMillis]) and stale eviction ([lastProgressMillis])"` to `"used for ordering ([firstSeenMillis]) and Done-linger eviction ([terminalAtMillis])"`.

- **[NOTE-002]** `SyncState.kt:25` — The `@param transfers` KDoc reads `"Local-device rows first, then other-device rows (AC-W5a-2-014)"`. Other-device rows no longer exist. The AC-W5a-2-014 ordering rule still applies but now means first-seen time among local rows only.

  Fix: change to `"Ordered by first-seen time (AC-W5a-2-014). Local-device only — DEV-W5a-2-003."`.

- **[NOTE-003]** `SyncModule.kt:80-82` — The `single { SyncActivityAggregator() }` comment still reads `"a remote SSE upload runs regardless of which tab is on screen (REL-004)"` as one of the justifications for `single` vs `factory` scope. The conclusion (must be `single`) is correct, but the remote-SSE justification is now dead reasoning.

  Fix: remove the subordinate clause `"and a remote SSE upload runs regardless of which tab is on screen (REL-004)"` from the comment; the surviving fast-upload-completes-while-screen-is-gone sentence alone is sufficient.

---

## Checklist Results

### 1. No dangling references to removed symbols
- [x] `TransferOrigin` — absent from all of `composeApp/src/`
- [x] `onRemoteProgress` / `onRemoteItemCreated` — absent
- [x] `REMOTE_STALE_MS` / `PROGRESS_SAMPLE_MS` — absent
- [x] `observeRemoteTransfers` — absent
- [x] `.fileName` on `SyncEvent.UploadProgress` (domain event) — absent; mapper test at `SyncEventMapperTest.kt:107` uses `fileName` only inside the JSON wire payload string under test, not as a field reference on the domain type
- [x] `lastProgressMillis` as a field on `Entry` — absent from production code; stale KDoc reference noted as NOTE-001
- [x] Origin strings (`sync_transfer_from_this_device`, `sync_transfer_from_other_device`) — absent from `strings.xml`; `sync_transfer_row_metadata` now takes only `%1$d%` (percent only)
- [x] androidMain / iosMain — clean; no reference to any removed symbol

### 2. onStart guard intact
- [x] `SyncViewModel.kt:88-96` — `_state.onStart { if (!hasLoadedInitialData) { … hasLoadedInitialData = true } }.stateIn(WhileSubscribed(5000))` pattern is present and unmodified
- [x] `observeLocalTransfers()` and `observeAggregate()` are both inside the guarded block (lines 92-93), alongside the pre-existing `observeStatus()` and `observeWifiOnly()`
- [x] `ERR-W5a-002` test (`SyncViewModelTest.kt:349-382`) still asserts `statusSubscriberCount == 1` after re-entry

### 3. Local behavioral rules — no regression
- [x] Monotonic clamp: `coerceAtLeast(existing?.row.localFraction)` at `SyncActivityAggregator.kt:118-119`
- [x] Done-linger (2 s): `DONE_LINGER_MS = 2_000L` constant at line 224; `publish()` prunes entries where `now - terminalAtMillis >= DONE_LINGER_MS` at lines 200-205
- [x] Failed-evicts-now: `copy.remove(event.uploadId)` for `UploadTerminalEvent.Failed` at line 161
- [x] Ordering by first-seen: `sortedBy { it.firstSeenMillis }` at line 209; `firstSeenMillis = existing?.firstSeenMillis ?: now` preserves position for existing rows (line 130)
- [x] CAS `update{}` thread safety: both `onLocalProgress` and `onLocalTerminal` operate inside `_internal.update { … }` lambda; no separate mutable map accessed outside the CAS
- [x] `MappedStateFlow` — `.value` reads straight off `_internal`; no `stateIn` scope needed

### 4. No scope creep into W5a-3/4/5
- [x] No new fields or methods beyond what existed in the previous W5a-2 PR minus the remote path
- [x] Failed rows are still evicted immediately (W5a-3's surface, not this PR's)
- [x] `SyncScreen.kt` has no new affordances; transfer rows remain read-only (tap-to-detail is OOS-004)

### 5. Test coverage
- [x] `SyncActivityAggregatorTest` — 8 tests covering monotonic, terminal handling, ordering, derived counts; all local-only, no remote fixture
- [x] `SyncViewModelTest` — `sse events do not feed the transfer section` test at line 449 explicitly verifies that emitting `SyncEvent.UploadProgress` + `SyncEvent.ItemCreated` on the fake repository does NOT mutate transfer state
- [x] `SyncEventMapperTest.kt:101-115` — `UPLOAD_PROGRESS` test asserts `uploadId` and `progress` only; does not reference `fileName` on the domain type (the `fileName` in the test is in the JSON payload string under test, which is correct — the mapper ignores it)
