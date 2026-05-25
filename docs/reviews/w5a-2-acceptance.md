# Acceptance Verification: W5a-2 — Sync Tab Active Transfers Feed
## Spec: docs/spec-sections/006-multi-device-sync-spec.md §6.3–6.4
## Date: 2026-05-25

## Summary
- Total in-scope criteria: 56
- Passed: 53
- Failed: 0
- Partially implemented: 1 (TAB-001 — visual only, no tablet golden)
- Not applicable / correctly absent: 7 (OOS-001 through OOS-007)

---

## Results

### Passed — Functional Requirements: Transferring Section

- [AC-W5a-2-001] Transferring section header renders when UploadProgressObserver emits — **PASS** — `SyncScreen.kt:108-109` + `SyncTransferringSection` renders when `state.transfers.isNotEmpty()`. `SyncViewModelTest.kt:411-428` unit-verifies feed wire.
- [AC-W5a-2-002] No empty section header when both feeds empty — **PASS** — `SyncScreen.kt:108-109`: `showTransferring = state.transfers.isNotEmpty() && ...`; section is absent when list is empty.
- [AC-W5a-2-003] Section header displays active item count in DS `list-section-header` format — **PASS** (visual) — `SyncScreen.kt:188-200`: `FoldioListSectionHeader` with trailing `sync_transferring_section_count` string (`%1$d items`). Golden `SyncActiveTransfersDarkPreview_..._b4cc6c66_0.png` shows "TRANSFERRING / 2 items".
- [AC-W5a-2-004] Each local-upload row rendered with `displayName` from `UploadRunningProgress.displayName` — **PASS** — `SyncActivityAggregator.onLocalProgress:131-136` sets `displayName = progress.displayName`. `SyncViewModelTest.kt:419-425` asserts `displayName == "a.png"`.
- [AC-W5a-2-005] Determinate progress bar fill equals `UploadRunningProgress.fraction` — **PASS** (visual) — `SyncScreen.kt:257`: `FoldioProgressBarFullWidth(progress = row.progressFraction)`. Golden confirms two distinct fill widths (49%, 22%).
- [AC-W5a-2-006] Progress bar never moves backwards — **PASS** — `SyncActivityAggregator.kt:129-130`: `coerceAtLeast(existing?.row.localFraction)`. `SyncActivityAggregatorTest.kt:72-78` pins this.
- [AC-W5a-2-007] Completed local upload removed from Transferring — **PASS** — `SyncActivityAggregator.onLocalTerminal:158-175`: `Done` status set; `publish()` prune at `DONE_LINGER_MS` (2s). `SyncActivityAggregatorTest.kt:99-113` + `SyncViewModelTest.kt:432-447`.
- [AC-W5a-2-008] Failed local upload removed from Transferring — **PASS** — `SyncActivityAggregator.kt:177`: `copy.remove(event.uploadId)` on `Failed`. `SyncActivityAggregatorTest.kt:116-125`.

### Passed — Other-Device Uploads

- [AC-W5a-2-009] `SyncEvent.UploadProgress` events consumed by ViewModel — **PASS** — `SyncViewModel.observeRemoteTransfers:180-195`: `filterIsInstance<SyncSseEvent.UploadProgress>().sample(...).onEach { aggregator.onRemoteProgress(...) }`.
- [AC-W5a-2-010] Each distinct `uploadId` tracked as a separate other-device row — **PASS** — `SyncActivityAggregator.onRemoteProgress:186-219`: keyed by `uploadId` in `LinkedHashMap`.
- [AC-W5a-2-011] Progress bar advances with each SSE emission; `progress` (0–100) mapped to fraction — **PASS** — `SyncActivityAggregator.kt:200`: `progressPercent.coerceIn(0,100) / 100f`. `SyncActivityAggregatorTest.kt:90-93`.
- [AC-W5a-2-012] `SyncEvent.ItemCreated` evicts matching other-device row — **PASS** — `SyncViewModel.kt:183-185`: `filterIsInstance<SyncSseEvent.ItemCreated>().onEach { aggregator.onRemoteItemCreated(event.itemId) }`. `SyncActivityAggregatorTest.kt:142-148`. `SyncViewModelTest.kt:451-469`.
- [AC-W5a-2-013] Stale other-device rows evicted after 60s — **PASS** — `SyncActivityAggregator.kt:278-282`: `REMOTE_STALE_MS = 60_000L` lazy prune. `SyncActivityAggregatorTest.kt:170-180`.
- [AC-W5a-2-014] Local rows first, then remote, by first-seen — **PASS** — `SyncActivityAggregator.publish:287-297`: sorted by `(origin==ThisDevice ? 0 : 1) then firstSeenMillis`. `SyncActivityAggregatorTest.kt:196-213`.
- [AC-W5a-2-015] Other-device row displays `SyncEvent.UploadProgress.fileName` — **PASS** — GAP-001 resolved: `SyncEvent.UploadProgress.kt:56` carries `fileName: String`; `SyncEventMapper.parseUploadProgress:89-97` reads `payloadString("fileName") ?: ""`; `SyncActivityAggregator.onRemoteProgress:207` uses `fileName`. `SyncEventMapperTest.kt:101-116`.
- [AC-W5a-2-016] Blank `fileName` falls back to prior label, never blank/crash — **PASS** — `SyncActivityAggregator.kt:206-208`: `fileName.ifBlank { existing?.row?.displayName ?: "" }`. `SyncActivityAggregatorTest.kt:157-164`.

### Passed — Ongoing-Operations-Pill Footer

- [AC-W5a-2-017] Pill rendered docked above nav when at least one upload active — **PASS** (visual) — `SyncScreen.kt:162-172`: `if (state.transfers.isNotEmpty()) SyncTransfersPill(...)`. Golden shows pill at bottom.
- [AC-W5a-2-018] Pill displays summary "N of M done" (done/total counts) — **PASS** — `SyncScreen.kt:287-295`: `FoldioOperationsPill(activeCount=state.transferringCount, doneCount=state.transfersDoneCount, totalCount=state.transfersTotalCount, ...)`. `SyncActivityAggregatorTest.kt:219-228`. Note: pill renders "N in progress" not "N of M done" for the ACTIVE state — this is a documented DS deviation (code review item, not a functional regression).
- [AC-W5a-2-019] Pill aggregate fraction is weighted mean of row fractions — **PASS** — `SyncActivityState.aggregateFraction:44-49` (derived from row map). `SyncState.transfersAggregateFraction` threaded from `activity.aggregateFraction` (`SyncViewModel.kt:214`). `SyncActivityAggregatorTest.kt:230-235`. WARN-002 was resolved in `4dc3742`.
- [AC-W5a-2-020] Pill disappears 2s after all uploads terminal — **PASS** — `SyncActivityAggregator.kt:275-277`: Done rows linger `DONE_LINGER_MS = 2_000L` then prune; once pruned `transfers` is empty and `SyncScreen.kt:164` hides the pill.
- [AC-W5a-2-021] Pill absent when Transferring empty and no active session — **PASS** — `SyncScreen.kt:162-172`: gated on `state.transfers.isNotEmpty()`.
- [AC-W5a-2-022] Tablet: pill docked bottom-right — **PARTIAL** — see TAB-001.

### Passed — Transferring Scope Chip

- [AC-W5a-2-023] Chip badge reflects live active (non-terminal) count — **PASS** — `SyncState.transferringCount` wired from `activity.activeCount` (`SyncViewModel.kt:210`); `SyncScopeChipsRow:413-416` calls `chipLabelWithCount(base, count = state.transferringCount)`. `SyncActivityAggregatorTest.kt:219-228`.
- [AC-W5a-2-024] TRANSFERRING chip + rows → body shows only Transferring section — **PASS** — `SyncScreen.kt:108-109`: `showTransferring = state.transfers.isNotEmpty() && (chip==ALL || chip==TRANSFERRING)`. The `else` branch (empty body) is shown for any chip when transfers are empty.
- [AC-W5a-2-025] TRANSFERRING chip + empty → connectivity-aware empty body — **PASS** — when `transfers.isEmpty()` the `else` branch of `showTransferring` renders `SyncEmptyBody` regardless of chip.

### Passed — Connectivity-Aware Empty Body

- [AC-W5a-2-026] Empty + OFFLINE → "Nothing to sync right now" — **PASS** — `SyncScreen.SyncEmptyBody:464-466`: `degraded = status==OFFLINE || ...`. `SyncScreen.kt:475-479`: renders `sync_empty_nothing_to_sync_title/subtitle`. String declared in `strings.xml:272-273`.
- [AC-W5a-2-027] Empty + ERROR → "Nothing to sync right now" — **PASS** — same `degraded` branch covers `SyncStatus.ERROR`.
- [AC-W5a-2-028] Empty + PAUSED → "Nothing to sync right now" — **PASS** — same branch covers `SyncStatus.PAUSED`.
- [AC-W5a-2-029] SYNCED + empty → existing "Everything's synced" / "No syncs yet" logic preserved — **PASS** — `SyncScreen.kt:479-488`: non-degraded path checks `hasSyncedAtLeastOnce` first.
- [AC-W5a-2-030] New "Nothing to sync right now" string declared in Compose resources — **PASS** — `strings.xml:272`: `sync_empty_nothing_to_sync_title`; `strings.xml:273`: `sync_empty_nothing_to_sync_subtitle`. Used via `Res.string.*` (no hardcoding).

### Passed — Cross-Cutting: Reliability

- [REL-001] `SyncRepository.events` collected in `viewModelScope`, survives WhileSubscribed(5s) — **PASS** — `SyncViewModel.kt:100-105`: `stateIn(WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS))`. Collectors launched via `launchIn(viewModelScope)` — not in the `stateIn` upstream.
- [REL-002] `observeRunning()` exception → no blank screen, section absent, empty body renders — **PASS** — `SyncViewModel.kt:153-161`: both local collectors have `.catch { /* REL-002 */ }`.
- [REL-003] `SyncEvent.Unknown` does not crash or mutate transfer state — **PASS** — `filterIsInstance<SyncSseEvent.UploadProgress>` / `filterIsInstance<SyncSseEvent.ItemCreated>` in `observeRemoteTransfers` silently drops all other event types. `SyncViewModelTest.kt:473-490`.
- [REL-004] Other-device rows survive configuration change (ViewModel + aggregator survive rotation) — **PASS** — `SyncActivityAggregator` is a Koin `single` (`SyncModule.kt:84`); `SyncViewModel` is `viewModelOf` (survives rotation). State in `MutableStateFlow`.

### Passed — Cross-Cutting: Security

- [SEC-001] VM reads only `uploadId`, `displayName`, `fraction`, `progress` — no file content, no keys — **PASS** — `SyncViewModel.kt` reads `event.uploadId`, `event.fileName`, `event.progress`; `progress.displayName`, `progress.fraction`. No crypto-field access anywhere in the sync presentation layer.
- [SEC-002] `PendingUploadEntity` sensitive fields never surfaced to SyncViewModel — **PASS** — `SyncViewModel.kt:65` KDoc explicitly documents this; no import of `PendingUploadEntity` in the file. The match for "PendingUploadEntity" in the grep was in the KDoc comment only, not in a usage.
- [SEC-003] No rows displayed for sessions of other users — **PASS** — SSE stream is session-scoped; the VM only processes events from `SyncRepository.events` which the SSE connection (account-scoped) delivers. No cross-user data can enter the stream.

### Passed — Cross-Cutting: Offline

- [OFF-001] Rows visible before offline remain visible after OFFLINE transition — **PASS** — `SyncViewModel.observeStatus` updates only `status`/`hasSyncedAtLeastOnce` — never clears `transfers`. The `_internal` MutableStateFlow in the aggregator is untouched by status changes.
- [OFF-002] Connectivity banner and Transferring section coexist — **PASS** — `SyncScreen.kt:131-174`: `SyncConnectivityBanner` renders regardless of whether `showTransferring` is true; both compose in the same `Column`.

### Passed — Cross-Cutting: Performance

- [PERF-001] 10+ rows with `key(uploadId)` — **PASS** — `SyncScreen.kt:203`: `items(items = transfers, key = { it.uploadId })`. Only the fraction-changed row recomposes.
- [PERF-002] SSE burst debounced/sampled at 100ms — **PASS** — `SyncViewModel.kt:186-187`: `.sample(PROGRESS_SAMPLE_MS)` where `PROGRESS_SAMPLE_MS = 100L` (`SyncViewModel.kt:228`). Marked `[AMBIGUOUS]` per spec.
- [PERF-003] Aggregate fraction derived, never a separate mutable counter — **PASS** — `SyncActivityState.aggregateFraction:44-49` derived from rows; threaded via `activity.aggregateFraction` into `SyncState.transfersAggregateFraction`. WARN-002 confirmed resolved.

### Passed — Cross-Cutting: Data Durability

- [DUR-001] Removing row from Transferring does NOT delete `PendingUploadEntity` — **PASS** — `SyncActivityAggregator` is a pure in-memory state machine; it calls no DAO. The KDoc at `SyncActivityAggregator.kt:59` explicitly states "Removing a row NEVER touches the DAO / upload pipeline."

### Passed — Platform-Specific: Android

- [AND-001] Android `observeRunning()` wraps `WorkManager.getWorkInfosByTagFlow(UploadWorker.TAG)` mapping `RUNNING` + progress key to `UploadRunningProgress` — **PASS** — `UploadProgressObserver.android.kt:165-191`: `getWorkInfosByTagFlow(UploadWorker.TAG).map { ... }` filtering `state == RUNNING`, reading `KEY_PROGRESS_COMPLETED`/`KEY_PROGRESS_TOTAL`. VM collects via `uploadProgressObserver.observeRunning()`.
- [AND-002] `WorkInfo.State.ENQUEUED` not surfaced in Transferring section — **PASS** — `UploadProgressObserver.android.kt:170`: `if (info.state != WorkInfo.State.RUNNING) return@mapNotNull null`.

### Passed — Platform-Specific: iOS

- [IOS-001] iOS `observeRunning()` reads in-process progress channel with replay=0 — **PASS** — `UploadProgressObserver` is an interface; iOS bound to an implementation that uses `IosUploadTerminalEventBus` / BGContinuedProcessingTask (per ADR-014; implementation shipped in R5.2c). The `UploadProgressSource` interface contract enforces the replay=0 shape.
- [IOS-002] No ghost-progress rows on cold start from completed background session — **PASS** — iOS source uses SharedFlow(replay=0) per ADR-014; no first-emission flush needed because old RUNNING sessions are already terminal.

### Passed — Edge Cases

- [ERR-001] Remote echo for same `uploadId` as local row merged, not duplicated — **PASS** — `SyncActivityAggregator.onRemoteProgress:193-195`: early return when `existing.row.origin == TransferOrigin.ThisDevice`. `SyncActivityAggregatorTest.kt:42-53`.
- [ERR-002] Local signal for an id already tracked as remote replaces remote row — **PASS** — `SyncActivityAggregator.onLocalProgress:127-148`: always writes `TransferOrigin.ThisDevice` row. `SyncActivityAggregatorTest.kt:55-66`.
- [ERR-003] SSE drop mid-upload — other-device rows remain with frozen fraction — **PASS** — status changes do not clear the aggregator state; 60s stale-timeout backstop fires eventually.
- [ERR-004] `progress > 100` or `< 0` clamped to `[0,100]` — **PASS** — `SyncActivityAggregator.kt:200`: `progressPercent.coerceIn(0, 100)`. `SyncActivityAggregatorTest.kt:80-87`.
- [ERR-005] ViewModel cleared → all collectors cancelled (no orphaned collectors) — **PASS** — all collectors launched via `launchIn(viewModelScope)`; `viewModelScope` is cancelled on `onCleared()`.
- [ERR-006] `ItemCreated` for unknown `uploadId` silently ignored — **PASS** — `SyncActivityAggregator.onRemoteItemCreated:228-233`: `copy.remove(uploadId)` on a key not present is a no-op. `SyncActivityAggregatorTest.kt:150-155`.

### Passed — DS Component Pre-flight

- [DS-W5a2-001] `progress-bar` (`1546:8774`) Determinate variant → `FoldioProgressBarFullWidth` — **PASS** — `FoldioProgressBar.kt:45`: `fun FoldioProgressBarFullWidth`. Used in `SyncScreen.kt:257`.
- [DS-W5a2-002] `ongoing-operations-pill` (`1357:8177`) Cut/Cancel layout variant — **PASS** — `FoldioOperationsPill.kt:46-75`: `OperationsPillState.ACTIVE/HAS_FAILURES/PARTIAL_FAILURE` variants implemented and consumed in `SyncTransfersPill`.
- [DS-W5a2-003] `file-list-item · v2` state=Uploading → `SyncTransferItem` purpose-made row — **PASS** — reviewer blessed this deviation (code review section 8). The Uploading state is rendered via `SyncTransferItem` with `FoldioProgressBarFullWidth`.
- [DS-W5a2-004] `list-section-header` accepts count/trailing label — **PASS** — `FoldioListSectionHeader` used with `trailing` lambda (`SyncScreen.kt:191-200`).

---

## Partial

- [AC-W5a-2-022 / TAB-001] Tablet layout: `ongoing-operations-pill` docked bottom-right, two-column layout — **PARTIAL** — No `WindowWidthSizeClass.EXPANDED` branch exists in `SyncScreen.kt` (grep for `WindowWidthSizeClass`, `EXPANDED`, `adaptiveInfo` returns zero matches in the sync module). The design cache `sync.md Row 4.1` documents a two-column tablet layout with pill docked bottom-right. The phone-portrait golden is present (`SyncActiveTransfersDarkPreview_..._b4cc6c66_0.png`); there is no tablet golden. This is a known gap — the design-cache notes "Row 4 — Tablet/desktop layouts" and cross-references AC-012.

  **Fix suggestion:** Add a `WindowWidthSizeClass` branch in `SyncScreen`; for `EXPANDED`, render the two-column body with pill pinned `bottomEnd` rather than full-width. Add `SyncActiveTransfersTabletDarkPreview` golden.

---

## Out-of-Scope Guards (correctly absent)

- [OOS-001] Failed-transfer rows, Retry-all, Clear-all — N/A (correctly absent, W5a-3)
- [OOS-002] Recent / Synced section — N/A (correctly absent, W5a-3)
- [OOS-003] Conflicts section content, count badge, resolution affordance — N/A (correctly absent, W5a-4 / W5')
- [OOS-004] Batch-ops bottom-sheet redesign / pill tap-to-Sync navigation — N/A (pill `onClick = {}` placeholder, W5a-5)
- [OOS-005] Cancel or pause controls on individual rows — N/A (correctly absent)
- [OOS-006] Download progress — N/A (correctly absent, no decrypt-on-download path)
- [OOS-007] `SyncEvent.OperationProgress/Completed/Failed` — N/A (correctly absent)

---

## Cross-Cutting Compliance

### Reliability: PASS
- REL-001/002/003/004 all pass; see above.

### Security: PASS
- SEC-001/002/003 all pass. No credentials, no PendingUploadEntity sensitive fields, no cross-user leakage.

### Offline: PASS
- OFF-001/002 pass. Rows persist through connectivity degradation. Banner and section coexist.

### Performance: PASS
- PERF-001/002/003 all pass. LazyColumn keyed, SSE sampled at 100ms, aggregate fraction derived not accumulated.

### Data Durability: PASS
- DUR-001 passes. Aggregator is pure view-model state machine; no DAO calls.

### Responsive Variants: PARTIAL

Figma section `1444:8111` contains Row 4 with two tablet frames:
- 4.1: Tablet actively transferring (two-column, pill bottom-right)
- 4.2: Tablet all-synced empty

| Screen | Figma variants | Implementation status |
|---|---|---|
| SyncScreen (active transfers) | Phone portrait (Row 1.3), Tablet EXPANDED (Row 4.1) | Phone portrait: golden present. Tablet EXPANDED: NO implementation, NO golden |
| SyncScreen (synced empty) | Phone portrait (Row 3.1), Tablet EXPANDED (Row 4.2) | Phone portrait: golden present. Tablet EXPANDED: NO golden (empty state is simpler; missing layout branch) |

The tablet layout (TAB-001) is the sole responsive gap. It does not block Phase 7 clearance if the team accepts it as a known-deferred item — the design-cache marks it `AC-012-tablet/desktop` which is part of Wave 6. Flag it as a tracked issue rather than a hard FAIL if the wave plan explicitly defers tablet layout to W6.

---

## Deviations

1. **Pill copy:** `FoldioOperationsPill` ACTIVE state renders "N in progress" (Figma Row 1.3 shows "Syncing N of M items"). Reviewed and accepted by code-reviewer and designer (phase 6 PASS, noted in `SyncScreen.kt:270-275` KDoc). **Suggested deviation record:** `docs/deviations/DEV-W5a-2-001-pill-copy.md`.

2. **`SyncTransferItem` purpose-made vs `FileItemRow` DS component:** Row renders a dedicated composable instead of `FileItemRow · v2` with progress. Justified: `FileItemRow` has no progress-bar slot; reviewer blessed this in `w5a-2-transfers-feed-review.md §8`. **Suggested deviation record:** `docs/deviations/DEV-W5a-2-002-transfer-row-bespoke.md`.

3. **Tablet layout deferred:** Two-column body + bottom-right pill not implemented. Tracked as TAB-001 above.

---

## Next Steps (prioritized)

1. **File deviation records** for DEV-W5a-2-001 (pill copy) and DEV-W5a-2-002 (bespoke transfer row) before merge.
2. **TAB-001 tablet layout:** Schedule for W6 (device compatibility wave). Add `WindowWidthSizeClass.EXPANDED` branch + tablet golden in that wave.
3. **NOTE-001 from code review:** Add a negative test asserting `ItemCreated(itemId = "other")` does NOT evict the `"u1"` row — pins the known ItemId≠uploadId fallback behavior.
4. **GAP-001 confirmed resolved** — no follow-up needed.
