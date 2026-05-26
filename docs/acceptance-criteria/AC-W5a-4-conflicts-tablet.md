# Feature: W5a-4 — Conflicts Section (read-only) + Tablet/Adaptive Layout
## Primary Spec: docs/spec-sections/007-conflict-resolution-spec.md (§7.2 detection/notification subset only)
## Related Specs: docs/spec-sections/012-device-compatibility-spec.md, docs/spec-sections/014-reliability-spec.md, docs/spec-sections/015-security-spec.md

---

## Scope Note

This PR has exactly two deliverables:

1. **Conflicts section** — surface `ConflictRepository.observeConflicts()` read-only in the Sync tab. Wire `conflictsCount` into `SyncState`. Render conflict rows (file name + "N versions · tap to resolve" copy + conflict badge). The resolve affordance is a no-op stub. The "No conflicts" empty state already exists.

2. **Tablet/adaptive layout (TAB-001)** — `SyncScreen` two-column body + `ongoing-operations-pill` docked bottom-right for `DeviceConfiguration.TABLET_PORTRAIT / TABLET_LANDSCAPE / DESKTOP`, following the pattern in `FileBrowserAdaptiveContainer.kt` and `currentDeviceConfiguration()` (ADR-008).

---

## OUT OF SCOPE — Do NOT write tests for or implement in this PR

- [ ] [OOS-001] Conflict resolution dialog (`dialog` kind=ResolveEditEdit/ResolveEditDelete) — deferred to W5'.
- [ ] [OOS-002] "Keep local / Keep remote / Keep both" resolution actions — deferred to W5'.
- [ ] [OOS-003] `keepBothToken` re-upload flow — deferred to W5'.
- [ ] [OOS-004] `POST /api/v1/files/{id}/resolve/keep-*` endpoints — deferred to W5'.
- [ ] [OOS-005] Preview of conflicting versions before resolution — deferred to W5'.
- [ ] [OOS-006] Conflict row tap navigating to a full resolution screen — deferred to W5'; tap is a no-op stub this PR.
- [ ] [OOS-007] Desktop (three-pane) layout beyond the two-column tablet pattern — the existing Figma Row 5 desktop layout is not a W5a-4 deliverable.
- [ ] [OOS-008] `SyncConflictRow.fileName` display name resolution from `fileId` via `ItemRepository` — acceptable to display `fileId` or a stub name if the name-lookup service is not yet wired; that polish is a follow-up item.

---

## Acceptance Criteria

### CONF — Conflicts Data Wiring

- [ ] [AC-W5a-4-001] `SyncViewModel` (or its state builder) calls `ConflictRepository.observeConflicts()` and maps the resulting `Flow<List<ConflictRecord>>` into `SyncState.conflictsCount` equal to the count of records with `status == ConflictRecord.STATUS_DETECTED` (not RESOLVED). — *verification: unit test; source: spec 007 §7.2 + ConflictRecord.kt*

- [ ] [AC-W5a-4-002] `SyncState.conflictsCount` is no longer hardcoded to 0; it reflects the live conflict feed. A unit test asserts that emitting two `ConflictRecord(STATUS_DETECTED)` items from a fake `ConflictRepository` yields `conflictsCount == 2`. — *verification: unit test; source: SyncState.kt:44 KDoc "Still 0 (W5a-4)"*

- [ ] [AC-W5a-4-003] The Conflicts scope chip badge in `SyncScopeChipsRow` reads `state.conflictsCount` (already wired in `SyncScreen.kt:986`); no change required there, but the AC must be verified to confirm the count is live. When `conflictsCount == 3` the chip renders "Conflicts 3". — *verification: unit test + golden; source: SyncScreen.kt:986 + sync.md Row 2.3*

- [ ] [AC-W5a-4-004] The amber attention dot on the Conflicts chip appears (`attentionDot != null`) when `conflictsCount > 0` and is absent when `conflictsCount == 0`. The existing `SyncScreen.kt:904` gate already implements this; the AC verifies it is reachable with a live count. — *verification: unit test + golden; source: SyncScreen.kt:903-906*

- [ ] [AC-W5a-4-005] `ConflictRepository.observeConflicts()` is collected in `viewModelScope` (not a fire-and-forget coroutine). The upstream flow runs under `WhileSubscribed` (or equivalent), so the collector is cancelled when no subscriber holds the state. — *verification: unit test; source: CLAUDE.md reliability cross-cutting*

- [ ] [AC-W5a-4-006] A `ConflictRecord` with `status == ConflictRecord.STATUS_RESOLVED` does NOT increment `conflictsCount`. Only `STATUS_DETECTED` (and `STATUS_RESOLVING` if applicable) records count as "open" conflicts. — *verification: unit test; source: ConflictRecord.kt STATUS_* constants*

### CONF-UI — Conflicts Section UI Rendering

- [ ] [AC-W5a-4-007] When `conflictsCount > 0` and the selected chip is `ALL` or `CONFLICTS`, the body renders a "Conflicts" section with a `FoldioListSectionHeader` labeled "Conflicts" and a trailing count equal to `conflictsCount`. — *verification: golden + unit test; source: sync.md Row 1.4 + spec 007 §7.2*

- [ ] [AC-W5a-4-008] Each conflict row renders: (a) a `FileTypeIcon` for the conflicting file, (b) the file display name as the primary title (`onSurface`), (c) a supporting metadata line reading "N versions · tap to resolve" (where N is the number of conflicting versions, defaulting to 2 if version count is not separately tracked), (d) a `sync-badge` in `extended.errorContainer` / `onErrorContainer` (Conflict state per design cache token table). — *verification: golden; source: sync.md Row 1.4 + token table*

- [ ] [AC-W5a-4-009] The conflict row's tap target dispatches a `SyncAction` (e.g., `OnConflictRowClick(fileId: String)`). In W5a-4 the `SyncViewModel` handler for this action is a no-op (logs or ignores). The action exists so W5' can replace the no-op without changing the screen contract. — *verification: unit test on SyncAction sealed class; source: OOS-006 deferral contract*

- [ ] [AC-W5a-4-010] The conflict section is absent (no header, no rows) when `conflictsCount == 0`, regardless of chip selection. The "No conflicts" empty state body is shown instead when the CONFLICTS chip is selected and the list is empty (this path already exists in `SyncEmptyBody` — verify it is still reachable). — *verification: unit test + golden; source: SyncScreen.kt:1011-1015*

- [ ] [AC-W5a-4-011] Conflict rows are rendered inside the same `LazyColumn` as the Transferring / Queued / Failed sections (no nested scroll). Each conflict row is `key`-ed by `fileId` so a single-row change recomposes only the affected row. — *verification: code review; source: SyncActivityBody pattern in SyncScreen.kt:262-383*

- [ ] [AC-W5a-4-012] The CONFLICTS chip filter: when selected, the body shows ONLY the Conflicts section (no Transferring, no Queued, no Failed sections). When ALL is selected, the Conflicts section is stacked after Failed (order: Transferring → Queued → Failed → Conflicts). — *verification: unit test + golden; source: SyncScopeChip.kt ordering + sync.md Row 2.3*

- [ ] [AC-W5a-4-013] The conflict row does NOT render a progress bar, cancel button, or retry chip. It renders only the read-only affordances described in AC-W5a-4-008. — *verification: code review + golden; source: W5a-4 scope*

### CONF-EMPTY — Conflicts Empty / Edge States

- [ ] [AC-W5a-4-014] When CONFLICTS chip is selected and `conflictsCount == 0`, the body renders the existing "No conflicts · All edits resolved." empty state (title = `sync_empty_no_conflicts_title`, subtitle = `sync_empty_no_conflicts_subtitle`). — *verification: unit test + golden; source: SyncScreen.kt:1011-1015*

- [ ] [AC-W5a-4-015] When CONFLICTS chip is selected and connectivity is OFFLINE, ERROR, or PAUSED, the connectivity banner is still shown above the chip row AND the empty or populated Conflicts section renders below it (the two do not suppress each other). — *verification: manual + unit test; source: SyncScreen.kt:205-210 banner/body coexistence*

- [ ] [AC-W5a-4-016] `observeConflicts()` throwing an exception does NOT crash the ViewModel or show a blank screen. The Conflicts section is absent (falls back to the empty state) on error. — *verification: unit test; source: CLAUDE.md reliability cross-cutting + REL-W5a-001*

- [ ] [AC-W5a-4-017] A `ConflictRecord` emitted immediately followed by a deletion (simulating `FILE_VERSION_CONFLICT_RESOLVED` SSE dispatch) results in `conflictsCount` returning to 0 and the conflict row disappearing from the body. — *verification: unit test; source: ConflictRepository.deleteConflict + spec 007 §7.2 "no conflict indicator must remain after resolution"*

### TAB — Tablet/Adaptive Layout

- [ ] [AC-W5a-4-018] A new `SyncAdaptiveContainer` composable (or equivalent branching logic) calls `currentDeviceConfiguration()` and selects the two-column layout for `TABLET_PORTRAIT`, `TABLET_LANDSCAPE`, and `DESKTOP`. For `MOBILE_PORTRAIT` and `MOBILE_LANDSCAPE` it renders the existing single-column `SyncScreen` unchanged. — *verification: code review; source: FileBrowserAdaptiveContainer.kt:85-91 + DeviceConfiguration.kt + ADR-008*

- [ ] [AC-W5a-4-019] In the two-column tablet layout: the left column renders the section list (Transferring / Queued / Failed / Conflicts); the right column renders the "recently synced" placeholder or an empty state (exact right-column content is defined by the design cache sync.md Row 4.1 — two-column body). — *verification: golden (tablet preview); source: sync.md Row 4.1*

- [ ] [AC-W5a-4-020] In the two-column tablet layout: the `ongoing-operations-pill` is docked bottom-right (using `Alignment.BottomEnd` on a `Box` wrapping the content column), not full-width as in the phone layout. — *verification: golden; source: sync.md Row 4.1 + AC-W5a-2-022 TAB-001 partial*

- [ ] [AC-W5a-4-021] The two-column layout uses a `Row` with the left column having a fixed or weight-based width and the right column filling the remainder. No second `Scaffold` is nested inside the container (the screen retains its own `FoldioScaffold`). — *verification: code review; source: FileBrowserAdaptiveContainer.kt:193-247 TwoPaneLayout pattern*

- [ ] [AC-W5a-4-022] The chip row (scope chips) spans the full width in both phone and tablet layouts. In tablet layout it sits above the two-column body, not inside either column. — *verification: golden; source: sync.md Row 4.1 visual*

- [ ] [AC-W5a-4-023] The connectivity banner (offline / paused / error inline-card) spans the full width in both phone and tablet layouts. — *verification: golden; source: sync.md Row 2 + CLAUDE.md offline cross-cutting*

- [ ] [AC-W5a-4-024] A `@PreviewParameterProvider` or separate `@Preview` annotated composable exists for the tablet two-column layout and a corresponding golden is committed. — *verification: golden file present in `screenshotTest/` directory; source: CLAUDE.md DS previews mandatory*

### ROT — Rotation ACs

- [ ] [AC-W5a-4-025] Rotating the device while the Sync tab is open preserves `selectedChip` — the chip selection is not reset to `ALL` on rotation. `SyncViewModel` survives rotation (ViewModel is Koin-injected and retains `MutableStateFlow` across configuration changes). — *verification: unit test (ViewModel survival) + manual; source: spec 012 §12.3 "No navigation state is lost on rotation"*

- [ ] [AC-W5a-4-026] Rotating the device does NOT trigger a re-fetch from `ConflictRepository` or `SyncRepository`. The state is held in `MutableStateFlow` inside the ViewModel; rotation only reconnects the collector. — *verification: unit test; source: spec 012 §12.3 "No data reload is triggered by rotation alone"*

- [ ] [AC-W5a-4-027] After rotation, the conflict rows (if any) are still visible with the same `fileId`-keyed set — no rows disappear or duplicate due to the recomposition. — *verification: manual; source: spec 012 §12.3*

- [ ] [AC-W5a-4-028] When a tablet device rotates between `TABLET_PORTRAIT` and `TABLET_LANDSCAPE`, the layout switches between single- and two-column as appropriate per `currentDeviceConfiguration()` without reloading data. — *verification: manual + unit test (DeviceConfiguration.fromWindowSizeClass); source: DeviceConfiguration.kt + spec 012 §12.3*

### Cross-Cutting: Reliability

- [ ] [REL-W5a-4-001] The Sync tab never shows a blank/empty screen on cold launch. `SyncState` defaults to `SyncStatus.CONNECTING` with `conflictsCount = 0`, so the header + chips render before the conflict flow emits. — *verification: golden (cold launch preview); source: CLAUDE.md reliability + REL-W5a-001 pattern*

- [ ] [REL-W5a-4-002] If `ConflictRepository.observeConflicts()` emits an empty list on the first frame (before real data arrives), the Conflicts section is absent and the appropriate empty state renders — not a crash, not a blank surface. — *verification: unit test; source: CLAUDE.md reliability*

- [ ] [REL-W5a-4-003] Previously displayed conflict rows remain visible while a new SSE event is in flight (no flash-to-empty during re-fetch). The conflict list is only updated on a confirmed emission from the Room `Flow`. — *verification: unit test (stale-while-revalidate); source: CLAUDE.md reliability*

### Cross-Cutting: Security

- [ ] [SEC-W5a-4-001] No file content (bytes, ciphertext, keys, tokens) is read or passed to the Sync presentation layer for conflict rows. Only `fileId`, display name, and version-count metadata are surfaced to `SyncState`. — *verification: code review — grep for `cipher`, `key`, `bytes`, `masterKey` in SyncViewModel and SyncScreen; source: CLAUDE.md security*

- [ ] [SEC-W5a-4-002] `ConflictRecord` fields `mineVersionId`, `theirsVersionId` are NOT logged, displayed in metadata lines, or otherwise surfaced to the UI. They are internal identifiers used only during resolution (W5'). — *verification: code review; source: CLAUDE.md security + SEC-W5a-3-002 pattern*

---

## Platform-Specific Requirements

### Android

- [ ] [AND-W5a-4-001] `currentDeviceConfiguration()` reads `currentWindowAdaptiveInfo().windowSizeClass` (NOT `BoxWithConstraints`) so that a wide-landscape phone is classified as `MOBILE_LANDSCAPE`, not `TABLET_LANDSCAPE`. — *verification: code review — grep for `BoxWithConstraints` in sync module; source: DeviceConfiguration.kt + ADR-008*

- [ ] [AND-W5a-4-002] No `WindowWidthSizeClass` or `currentWindowAdaptiveInfo` call appears directly in `SyncScreen.kt` — the adaptive branching is isolated to the new container composable so the screen remains fully previewable without a window context. — *verification: code review; source: FileBrowserAdaptiveContainer.kt isolation pattern*

### iOS

- [ ] [IOS-W5a-4-001] `currentDeviceConfiguration()` is a `@Composable` function backed by the same M3 adaptive `currentWindowAdaptiveInfo()` on iOS. Verify that the iOS Xcode preview (or a KMP Preview) does not crash when `currentDeviceConfiguration()` is called inside a composable. — *verification: iOS build passes + manual; source: DeviceConfiguration.kt*

---

## Edge Cases

- [ ] [ERR-W5a-4-001] `observeConflicts()` emitting a list with a `ConflictRecord` whose `fileId` is an empty string renders a row with an empty or placeholder display name — does not crash. — *verification: unit test; source: defensive coding*

- [ ] [ERR-W5a-4-002] Receiving `FILE_VERSION_CONFLICT_DETECTED` twice for the same `fileId` (upsert semantics per `ConflictRepository.upsertConflict`) results in exactly ONE conflict row, not two. `conflictsCount` is 1, not 2. — *verification: unit test; source: ConflictRecord.kt KDoc "upsert semantics — receiving twice replaces the row"*

- [ ] [ERR-W5a-4-003] When the CONFLICTS chip is selected and no conflict rows exist, selecting ALL does not cause the Conflicts section to flash in then immediately disappear due to a recomposition race. — *verification: manual; source: SyncScopeChip filter logic*

- [ ] [ERR-W5a-4-004] A split-window or foldable scenario where `WindowSizeClass` changes rapidly (e.g., entering/exiting split view) does not produce infinite recomposition. `LaunchedEffect(useTwoPane)` fires only when the boolean value changes (same guard as `FileBrowserAdaptiveContainer.kt:98`). — *verification: code review; source: FileBrowserAdaptiveContainer.kt:98 pattern*

- [ ] [ERR-W5a-4-005] The `SyncAdaptiveContainer` (or equivalent) does NOT dispatch `OnTwoPaneChange` or any layout-mode action to the ViewModel unless `SyncViewModel` actually needs layout-mode state. If no VM state depends on two-pane mode, no action should be dispatched at all (unlike `FileBrowserAdaptiveContainer` which needs it for paging filtering). — *verification: code review; source: FileBrowserAdaptiveContainer.kt:98-100 — this concern is Sync-specific*

---

## Ambiguous Items

- [ ] [AMBIGUOUS-001] **Conflict row version count**: The design cache (sync.md Row 1.4) shows "2 versions · tap to resolve" as supporting copy. `ConflictRecord` does not carry a version count field — it only has `mineVersionId` and `theirsVersionId`. Should the copy always say "2 versions" (since a conflict is always exactly two versions), or should the count be derived dynamically from a version-list call? **Recommendation:** hardcode "2 versions" for W5a-4 since `ConflictRecord` guarantees exactly two conflicting versions (`mineVersionId` + `theirsVersionId`). Flag for W5' if this assumption changes.

- [ ] [AMBIGUOUS-002] **Right-column content in tablet two-column layout**: sync.md Row 4.1 shows "recently synced" items in the right column when the tab is in the active-transfer state. However W5a-4 does not implement a "Recent" section (that is a later wave). **Recommendation:** the right column renders the same content as the left column scrolled offset (mirrored body), or shows a placeholder "Recently synced" empty state. This must be aligned with the designer before implementation.
