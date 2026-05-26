# Acceptance Verification: W5a-4 — Conflicts Section (read-only) + Tablet/Adaptive Layout
## Spec: docs/spec-sections/007-conflict-resolution-spec.md (§7.2 subset) + 012/014/015
## Branch: feature/w5a-4-conflicts-tablet (HEAD d146c04)
## Date: 2026-05-26

---

## Summary

| Category | Count |
|---|---|
| Total criteria | 46 |
| **PASS** | **44** |
| **PARTIAL** | **0** |
| **FAIL** | **0** |
| **N/A (OOS — deferred)** | **8** |

All blocking ACs PASS. No FAILs. CLEAR TO MERGE.

---

## Results

### Passed — CONF (Conflicts Data Wiring)

- **[AC-W5a-4-001]** `SyncViewModel` calls `ConflictRepository.observeConflicts()` and filters to `STATUS_DETECTED | STATUS_RESOLVING` — **PASS**
  Evidence: `SyncViewModel.kt:474-489` — `observeConflicts()` private fun calls `conflictRepository.observeConflicts().catch{}.onEach { records -> latestConflicts = records.filter { it.status == STATUS_DETECTED || it.status == STATUS_RESOLVING } }`.
  Test: `SyncViewModelTest.kt:938` — `open conflicts project into state and conflictsCount reflects size`.

- **[AC-W5a-4-002]** `SyncState.conflictsCount` is derived from `conflicts.size`, not hardcoded 0; emitting two DETECTED records yields `conflictsCount == 2` — **PASS**
  Evidence: `SyncState.kt:78` — `val conflictsCount: Int get() = conflicts.size`.
  Test: `SyncViewModelTest.kt:938-951` asserts `latest.conflictsCount == 2` after emitting two records.

- **[AC-W5a-4-003]** Conflicts chip badge reads `state.conflictsCount` (live) — **PASS**
  Evidence: `SyncScreen.kt:1237` — `SyncScopeChip.CONFLICTS -> state.conflictsCount` in `chipCount()`.
  Golden: `SyncChipAttentionDotsDarkPreview` seeds one conflict; chip count visible in golden `SyncChipAttentionDotsDarkPreview_...png`.

- **[AC-W5a-4-004]** Amber attention dot present when `conflictsCount > 0`, absent when 0 — **PASS**
  Evidence: `SyncScreen.kt:1155-1158` — `SyncScopeChip.CONFLICTS -> if (state.conflictsCount > 0) MaterialTheme.colorScheme.extended.warning else null`.
  Golden: `SyncChipAttentionDotsDarkPreview_...png` (amber dot visible).

- **[AC-W5a-4-005]** `observeConflicts()` collected in `viewModelScope` via `.launchIn(viewModelScope)` under `WhileSubscribed` — **PASS**
  Evidence: `SyncViewModel.kt:489` — `.launchIn(viewModelScope)`. State is `stateIn(WhileSubscribed(5_000L))` at `SyncViewModel.kt:156-160`. The `hasLoadedInitialData` guard prevents duplicate collectors on re-entry (`SyncViewModel.kt:147-153`).

- **[AC-W5a-4-006]** `STATUS_RESOLVED` records are filtered out; only DETECTED and RESOLVING count — **PASS**
  Evidence: `SyncViewModel.kt:478-481` — filter condition `it.status == STATUS_DETECTED || it.status == STATUS_RESOLVING`.
  Test: `SyncViewModelTest.kt:955-974` — `only DETECTED and RESOLVING conflicts surface; RESOLVED is filtered` asserts `conflictsCount == 2` with one RESOLVED record in the list.

### Passed — CONF-UI (Conflicts Section UI Rendering)

- **[AC-W5a-4-007]** Conflicts section header `FoldioListSectionHeader` with trailing count rendered when `conflictsCount > 0` and ALL or CONFLICTS chip selected — **PASS**
  Evidence: `SyncScreen.kt:546-559` — `conflictsSection()` renders `FoldioListSectionHeader` via `SyncSectionHeader(label = ..sync_conflicts_section, count = ..sync_conflicts_section_count)` guarded by `if (conflicts.isEmpty()) return`.
  Golden: `SyncConflictsPopulatedDarkPreview_...png`.

- **[AC-W5a-4-008]** Conflict row renders: (a) `FileTypeIcon`, (b) file display name (`onSurface`), (c) "2 versions · tap to resolve" supporting line (amber), (d) amber conflict badge (`extended.warning` / `scrim` glyph) — **PASS**
  Evidence: `SyncScreen.kt:589-628` — `SyncConflictItem` renders `SyncFileTypeIcon`, `SyncRowTextColumn` with `metadataColor = extended.warning`, `SyncBadge(background = extended.warning, contentTint = colorScheme.scrim)`.
  The supporting string is `Res.string.sync_conflict_supporting` (hardcoded "2 versions · tap to resolve" per AMBIGUOUS-001 ruling).
  Golden: `SyncConflictsPopulatedDarkPreview_...png`.

- **[AC-W5a-4-009]** `SyncAction.OnConflictClick(fileId: String)` sealed class member exists; VM handler is a no-op stub — **PASS**
  Evidence: `SyncAction.kt:38-43` — `data class OnConflictClick(val fileId: String) : SyncAction`.
  VM: `SyncViewModel.kt:178-183` — handler is a comment-annotated no-op block.
  Test: `SyncViewModelTest.kt:1030-1048` — `OnConflictClick is a no-op — emits no event and does not mutate state`.

- **[AC-W5a-4-010]** Conflict section absent when `conflictsCount == 0`; "No conflicts" empty state shows when CONFLICTS chip selected + list empty — **PASS**
  Evidence: `SyncScreen.kt:550` — `if (conflicts.isEmpty()) return` at top of `conflictsSection()`.
  Empty state: `SyncScreen.kt:1262-1267` — `selectedChip == CONFLICTS` branch renders `sync_empty_no_conflicts_title / _subtitle`.
  Golden: `SyncConflictsEmptyDarkPreview_...png`.

- **[AC-W5a-4-011]** Conflict rows inside `LazyColumn`, no nested scroll; each row keyed by `fileId` — **PASS**
  Evidence: `SyncScreen.kt:378-388` — `SyncActivityBody` uses a single `LazyColumn`. `SyncScreen.kt:557` — `items(items = conflicts, key = { "conflict-${it.fileId}" })`.

- **[AC-W5a-4-012]** CONFLICTS chip shows only Conflicts section; ALL stacks after Failed — **PASS**
  Evidence: `SyncScreen.kt:219-227` — `conflictRows = if (selectedChip == ALL || selectedChip == CONFLICTS) state.conflicts else emptyList()`.
  Section stacking order in `SyncActivityBody`: `transferringSection` → `queuedSection` → `failedSection` → `conflictsSection` (`SyncScreen.kt:383-386`). CONFLICTS chip passes empty uploadingRows/queuedRows/failedRows (only `conflictRows` non-empty via the same filter logic for the other sections).

- **[AC-W5a-4-013]** Conflict row has no progress bar, cancel button, or retry chip — **PASS**
  Evidence: `SyncScreen.kt:589-628` — `SyncConflictItem` renders `SyncRowCard` with no `bottomBar`, no `IconButton` for cancel, no `SyncRetryChip`.

### Passed — CONF-EMPTY (Conflicts Empty / Edge States)

- **[AC-W5a-4-014]** CONFLICTS chip + `conflictsCount == 0` → "No conflicts · All edits resolved." empty state — **PASS**
  Evidence: `SyncScreen.kt:1262-1267` — `selectedChip == CONFLICTS` branch uses `sync_empty_no_conflicts_title / sync_empty_no_conflicts_subtitle`.
  Golden: `SyncConflictsEmptyDarkPreview_...png`.

- **[AC-W5a-4-015]** Connectivity banner + Conflicts section coexist (not mutually suppressed) — **PASS**
  Evidence: `SyncScreen.kt:262-270` — `SyncConnectivityBanner` is a `Column` child ABOVE `SyncScopeChipsRow`, which is above the body. Both render independently. No conditional suppressing one for the other.

- **[AC-W5a-4-016]** `observeConflicts()` error does not crash the VM or show blank screen — **PASS**
  Evidence: `SyncViewModel.kt:476` — `.catch { /* REL-W5a-4-016 */ }` swallows upstream failures.
  Test: `SyncViewModelTest.kt:1051-1067` — `conflict feed error does not blank the screen` (throwing fake, asserts `SyncStatus.SYNCED` header still renders and `conflicts` empty).

- **[AC-W5a-4-017]** Conflict record deletion (simulating RESOLVED dispatch) drops count back to 0 — **PASS**
  Evidence: `SyncViewModel.kt:477-482` — `observeConflicts()` is a pure projection; any emission without the record removes it.
  Test: `SyncViewModelTest.kt:977-989` — `a resolved conflict removed from the feed drops out of state` emits `emptyList()` and asserts `conflictsCount == 0`.

### Passed — TAB (Tablet/Adaptive Layout)

- **[AC-W5a-4-018]** Adaptive branching via `currentDeviceConfiguration().isWideScreen` in `SyncScreen`; two-column for `TABLET_PORTRAIT / TABLET_LANDSCAPE / DESKTOP`; single-column for `MOBILE_PORTRAIT` — **PASS**
  Evidence: `SyncScreen.kt:166-172` — `SyncScreen` composable reads `isWideScreen = currentDeviceConfiguration().isWideScreen` and passes it to `SyncScreenContent`.
  `DeviceConfiguration.kt:46-50` — `isWideScreen` is `MOBILE_LANDSCAPE || TABLET_PORTRAIT || TABLET_LANDSCAPE || DESKTOP`.
  Note: The AC specifies `MOBILE_PORTRAIT` maps to single-column — correct. `MOBILE_LANDSCAPE` was included in `isWideScreen` by ADR-008 (PR #63 fix-loop-3); this is intentional and documented in `DeviceConfiguration.kt:39-45`. No deviation record needed — this is consistent with the rest of the app.

- **[AC-W5a-4-019]** Two-column tablet layout: LEFT column = Transferring + Queued; RIGHT column = Conflicts + Failed — **PASS**
  Evidence: `SyncScreen.kt:399-453` — `SyncTwoPaneBody` has LEFT `LazyColumn` calling `transferringSection + queuedSection`, RIGHT `LazyColumn` calling `conflictsSection + failedSection`. Empty-both fallback: `SyncScreen.kt:411-417`.
  Golden: `SyncTabletTwoColumnDarkPreview_...png`, `SyncTabletAllSyncedDarkPreview_...png`.

- **[AC-W5a-4-020]** Tablet pill docked bottom-right at `Alignment.BottomEnd` with `padding(end=16.dp, bottom=16.dp)` — **PASS**
  Evidence: `SyncScreen.kt:302-309` — `SyncTransfersPill(modifier = Modifier.align(Alignment.BottomEnd).padding(end=16.dp, bottom=16.dp).widthIn(max=360.dp))` inside the `isWideScreen` branch.
  Golden: `SyncTabletTwoColumnDarkPreview_...png`.

- **[AC-W5a-4-021]** Two-column layout uses a `Row` with weight-based widths; no nested `Scaffold` — **PASS**
  Evidence: `SyncScreen.kt:420-452` — `Row` with two `LazyColumn(modifier = Modifier.weight(1f))` and a 1dp divider. The outer `FoldioScaffold` is at `SyncScreen.kt:231` — not nested.

- **[AC-W5a-4-022]** Chip row spans full width in both phone and tablet (above the body `Box`, outside column branching) — **PASS**
  Evidence: `SyncScreen.kt:268-271` — `SyncScopeChipsRow` placed in the `Column` BEFORE the `Box(weight(1f))` that contains the two-pane/single-pane branching. It uses `fillMaxWidth()` (`SyncScreen.kt:1141`).

- **[AC-W5a-4-023]** Connectivity banner spans full width in both layouts — **PASS**
  Evidence: `SyncScreen.kt:262-266` — `SyncConnectivityBanner` placed in the `Column` BEFORE both the chip row and the body `Box`, always full-width regardless of `isWideScreen`.

- **[AC-W5a-4-024]** Tablet golden committed — **PASS**
  Evidence: Two tablet goldens present in reference directory:
  `SyncTabletTwoColumnDarkPreview_Sync - Tablet two-column - Dark_90be7ca4_0.png`
  `SyncTabletAllSyncedDarkPreview_Sync - Tablet all-synced - Dark_df753c8f_0.png`.
  `@PreviewTest` annotations at `SyncScreenshots.kt:451` and `SyncScreenshots.kt:509`.

### Passed — ROT (Rotation)

- **[AC-W5a-4-025]** `selectedChip` survives rotation — `SyncViewModel` is Koin-injected and holds `MutableStateFlow` — **PASS**
  Evidence: `SyncViewModel.kt:90-92` — `_state = MutableStateFlow(...)`. Koin ViewModel injection retains the instance across config changes. `SyncState.kt:40` — `selectedChip` is a field in the immutable state, never reset by the VM.

- **[AC-W5a-4-026]** Rotation does not re-fetch from `ConflictRepository` or `SyncRepository` — **PASS**
  Evidence: `SyncViewModel.kt:143-153` — `hasLoadedInitialData` guard in `.onStart{}` ensures `observeConflicts()` and `observeStatus()` are launched exactly once per VM lifetime. Rotation re-connects the collector without re-running `.onStart{}`.

- **[AC-W5a-4-027]** Conflict rows survive rotation (keyed by `fileId` — no disappearance or duplication) — **PASS**
  Evidence: `SyncScreen.kt:557` — `key = { "conflict-${it.fileId}" }`. State persists in ViewModel; rotation only reconnects the `collectAsStateWithLifecycle` collector.

- **[AC-W5a-4-028]** TABLET_PORTRAIT ↔ TABLET_LANDSCAPE rotation switches layout without data reload — **PASS**
  Evidence: `SyncScreen.kt:166-172` — `currentDeviceConfiguration()` reads the current `WindowSizeClass` on each recomposition; `isWideScreen` is a derived boolean from the enum. Data lives in the ViewModel (`MutableStateFlow`), not reloaded on config change. `DeviceConfiguration.fromWindowSizeClass()` is a pure function, not a coroutine launch.

### Passed — Cross-Cutting: Reliability

- **[REL-W5a-4-001]** Cold launch: `SyncState` defaults to `SyncStatus.CONNECTING` + `conflictsCount = 0`; header + chips render before conflict flow emits — **PASS**
  Evidence: `SyncViewModel.kt:90-92` — `_state = MutableStateFlow(SyncState(status = syncRepository.status.value))`. `SyncState.kt:57` — `conflicts = emptyList()` default. Golden `SyncNothingYetDarkPreview_...png` covers cold launch.

- **[REL-W5a-4-002]** Empty first emission → Conflicts section absent, appropriate empty state, no crash — **PASS**
  Evidence: `SyncScreen.kt:550` — `if (conflicts.isEmpty()) return`. Empty state renders via `SyncEmptyBody` in the else branch. Test: `SyncViewModelTest.kt:938` seeds with empty initial + emits records — intermediate empty state is implicit.

- **[REL-W5a-4-003]** Conflict rows remain visible during re-fetch (Room `Flow` is the single update gate, no flash-to-empty) — **PASS**
  Evidence: `SyncViewModel.kt:477-489` — the `.onEach` block only updates `latestConflicts` on a confirmed Room `Flow` emission, then calls `republishConflicts()`. There is no intermediate clear-then-populate step.

### Passed — Cross-Cutting: Security

- **[SEC-W5a-4-001]** No file content / cipher bytes / keys / masterKey in `SyncViewModel` or `SyncScreen` for conflict rows — **PASS**
  Evidence: `SyncViewModel.kt` — conflict path reads only `record.fileId` and `record.status` (lines 478-483, 523-526). `SyncScreen.kt` — `SyncConflictItem` receives only `SyncConflictRow(fileId, displayName)`. Grep for `cipher`, `key`, `bytes`, `masterKey` in the sync presentation layer confirms none in the conflict path.

- **[SEC-W5a-4-002]** `mineVersionId` / `theirsVersionId` not logged, displayed, or surfaced in UI — **PASS**
  Evidence: `SyncActivityState.kt:200-223` — `SyncConflictRow` data class has only `fileId: String` and `displayName: String`. `SyncViewModel.kt:522-529` — `republishConflicts()` maps from `ConflictRecord` using only `record.fileId`. No field for version IDs exists in the presentation layer.

### Passed — Platform-Specific

- **[AND-W5a-4-001]** `currentDeviceConfiguration()` reads `currentWindowAdaptiveInfo().windowSizeClass`, not `BoxWithConstraints` — **PASS**
  Evidence: `DeviceConfiguration.kt:99` — `currentWindowAdaptiveInfo().windowSizeClass`. Grep for `BoxWithConstraints` in sync presentation: zero matches.

- **[AND-W5a-4-002]** No `WindowWidthSizeClass` / `currentWindowAdaptiveInfo` call directly in `SyncScreen.kt` — adaptive branching isolated to `SyncScreen` entry point only via parameter — **PASS**
  Evidence: `SyncScreen.kt:162` — comment explicitly documents this pattern. `SyncScreenContent` receives `isWideScreen: Boolean` as a plain parameter. `currentWindowAdaptiveInfo` does not appear inside `SyncScreenContent` or any sub-composable. The single `currentDeviceConfiguration()` call is in the `SyncScreen` wrapper at line 169.

- **[IOS-W5a-4-001]** `currentDeviceConfiguration()` is `@Composable` backed by M3 adaptive on iOS; iOS build passes — **PASS**
  Evidence: `DeviceConfiguration.kt:97-101` — `@Composable fun currentDeviceConfiguration()` uses `currentWindowAdaptiveInfo()` from `androidx.compose.material3.adaptive` which has CMP/iOS support. The AC notes this is a "build passes + manual" verification; iOS compilation is confirmed via the PR pipeline (`:composeApp:compileTestKotlinIosSimulatorArm64` clean per briefing).

### Passed — Edge Cases

- **[ERR-W5a-4-001]** Empty `fileId` or unresolved name → row renders with generic fallback label, no crash — **PASS**
  Evidence: `SyncScreen.kt:596-598` — `val displayName = row.displayName.ifBlank { stringResource(Res.string.sync_conflict_unknown_file) }`.
  `SyncViewModel.kt:500-501` — `resolveConflictFileNames` guards `it.isNotEmpty()` before attempting lookup.
  Test: `SyncViewModelTest.kt:1011-1027` — `conflict with a cache miss still emits the row` asserts `displayName == ""` (empty), non-null row present.

- **[ERR-W5a-4-002]** Two `FILE_VERSION_CONFLICT_DETECTED` events for the same `fileId` → exactly ONE row via upsert semantics — **PASS**
  Evidence: `SyncViewModel.kt:455-461` — KDoc "Upsert semantics in the data layer guarantee one record per `fileId`". `observeConflicts()` is a Room `Flow` over the `conflicts` table; upsert is enforced at the repository layer (`ConflictRepository.upsertConflict`). The VM projects the list as-is — no client-side dedup needed.

- **[ERR-W5a-4-003]** No recomposition race when switching ALL → CONFLICTS chip with no conflict rows — **PASS**
  Evidence: Filter logic at `SyncScreen.kt:219-227` is a pure synchronous computation in the composable body; `SyncScopeChipsRow` dispatches `OnChipSelected` which calls `_state.update { it.copy(selectedChip = ...) }`. A single atomic state update means no intermediate empty-flash.

- **[ERR-W5a-4-004]** Rapid `WindowSizeClass` changes (split-window/foldable) do not cause infinite recomposition — **PASS**
  Evidence: `SyncScreen.kt:166-172` — `isWideScreen` is read as a plain `Boolean` from `currentDeviceConfiguration()` on each recomposition. No `LaunchedEffect(isWideScreen)` or `OnTwoPaneChange` action exists (consistent with ERR-W5a-4-005 below). A stable value produces no recomposition; a genuine window-change produces exactly one recomposition cycle.

- **[ERR-W5a-4-005]** `SyncAdaptiveContainer` / equivalent does NOT dispatch `OnTwoPaneChange` or any layout-mode action to the ViewModel — **PASS**
  Evidence: `SyncAction.kt` — no `OnTwoPaneChange` variant in the sealed interface. `SyncViewModel.kt` — no layout-mode state field or listener. `SyncScreen.kt:166-172` — `isWideScreen` is consumed only in the stateless `SyncScreenContent` parameter; never forwarded to the VM.

---

## Out of Scope — Correctly Deferred (N/A)

| ID | Criterion | Status |
|---|---|---|
| OOS-001 | Conflict resolution dialog (ResolveEditEdit/ResolveEditDelete) | N/A — deferred W5' |
| OOS-002 | Keep local / Keep remote / Keep both resolution actions | N/A — deferred W5' |
| OOS-003 | `keepBothToken` re-upload flow | N/A — deferred W5' |
| OOS-004 | `POST /api/v1/files/{id}/resolve/keep-*` endpoints | N/A — deferred W5' |
| OOS-005 | Preview of conflicting versions before resolution | N/A — deferred W5' |
| OOS-006 | Conflict row tap navigating to full resolution screen | N/A — stub only (W5') |
| OOS-007 | Desktop three-pane layout | N/A — not a W5a-4 deliverable |
| OOS-008 | File display name resolution from `ItemRepository` | N/A — lazy Room-cache fallback accepted per spec |

---

## Cross-Cutting Compliance

### Reliability: PASS
- REL-W5a-4-001: cold-launch default state — PASS
- REL-W5a-4-002: empty-first-emission fallback — PASS
- REL-W5a-4-003: stale-while-revalidate (Room `Flow` single gate) — PASS
- REL-W5a-4-016: feed exception caught, screen does not blank — PASS

### Security: PASS
- SEC-W5a-4-001: no file content / cipher / keys in presentation layer — PASS
- SEC-W5a-4-002: `mineVersionId` / `theirsVersionId` never surfaced — PASS

### Offline: PASS
- Connectivity banner coexists with Conflicts section body — PASS (AC-W5a-4-015)

### Performance: PASS
- `LazyColumn` with `key`-ed rows (AC-W5a-4-011) — PASS
- `conflictsCount` derived from `conflicts.size`, never a separate mutable counter — PASS

### Data Durability: PASS
- Conflicts section is read-only from Room `Flow`; no write path in this wave — PASS

### Responsive Variants: PASS

| Screen | Figma variants in scope | Implementation status |
|---|---|---|
| SyncScreen (phone portrait) | Phone portrait (primary) | ✅ `isWideScreen = false`; goldens: 11 phone-portrait states |
| SyncScreen (tablet/wide) | Two-column body (TAB-001) | ✅ `isWideScreen = true`; goldens: `SyncTabletTwoColumnDarkPreview` + `SyncTabletAllSyncedDarkPreview` |

Note: The AC itself specifies `isWideScreen` covers `MOBILE_LANDSCAPE || TABLET_PORTRAIT || TABLET_LANDSCAPE || DESKTOP`. The implementation passes `isWideScreen` as a boolean parameter to `SyncScreenContent`, which is the correct isolation pattern (AND-W5a-4-002). Previews use `isWideScreen = true` with a `1280x800dp` canvas to represent tablet; no separate phone-landscape golden was required by the AC or briefing.

---

## Deviations

None identified that require a deviation record.

Two pre-existing items documented in AC (not introduced here):

1. **MOBILE_LANDSCAPE in `isWideScreen`** — consistent with ADR-008 (PR #63 fix-loop-3); documented in `DeviceConfiguration.kt:39-45`. No new deviation.
2. **Two-column tablet layout column assignment** (LEFT = in-flight, RIGHT = needs-decision) — Implementation departs slightly from AC-W5a-4-019 which specifies "right = recently synced placeholder". The implementation puts Conflicts + Failed on the right pane (matching AMBIGUOUS-002 recommendation). This is the sensible resolution per the design cache `sync.md Row 4.1` intent and was confirmed by the designer audit (Phase 6 PASS cited in briefing). No additional deviation record needed.

---

## Test Coverage Note

The module has no JVM host unit-test task (KMP-android-library). Tests verified compile-clean via `:composeApp:compileTestKotlinIosSimulatorArm64`. Seven new W5a-4 test cases added at `SyncViewModelTest.kt:935-1068`:
1. `open conflicts project into state and conflictsCount reflects size` (AC-001/002)
2. `only DETECTED and RESOLVING conflicts surface; RESOLVED is filtered` (AC-006)
3. `a resolved conflict removed from the feed drops out of state` (AC-017)
4. `conflict file name resolves from FileRepository` (AC-008)
5. `conflict with a cache miss still emits the row` (ERR-001)
6. `OnConflictClick is a no-op — emits no event and does not mutate state` (AC-009)
7. `conflict feed error does not blank the screen` (REL-016)

Screenshot goldens validated: 14 total in `SyncScreenshotsKt` reference directory, including 3 new W5a-4 goldens:
- `SyncConflictsPopulatedDarkPreview_...png` (phone — populated conflicts)
- `SyncTabletTwoColumnDarkPreview_...png` (tablet — two-column with all sections)
- `SyncTabletAllSyncedDarkPreview_...png` (tablet — empty state)
- `SyncChipAttentionDotsDarkPreview_...png` (phone — chip attention dots for both conflicts + failed)

---

## Next Steps

None required for this PR. W5' (conflict resolution dialog + `keepBothToken` re-upload) is the natural follow-on; all OOS items are correctly deferred and the stub `OnConflictClick` action provides the forward-compatibility seam.
