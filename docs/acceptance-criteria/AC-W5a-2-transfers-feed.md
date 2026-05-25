# Feature: W5a-2 — Sync Tab Active Transfers Feed
## Primary Spec: docs/spec-sections/006-multi-device-sync-spec.md §6.3–6.4
## Related Specs:
- docs/spec-sections/014-reliability-spec.md (reliability cross-cuts)
- docs/spec-sections/015-security-spec.md (security cross-cuts)
- docs/spec-sections/008-offline-access-spec.md (offline body copy)
- docs/spec-sections/013-performance-spec.md (smooth list, no jank)
- docs/implementation-plan/replan-2026-05-07.md §W5a-2
- docs/design-cache/sync.md Row 1.3 (phone A `1444:8115` — active-sync reference frame)

---

## Critical Domain-Model Gap

> **[GAP-001] `SyncEvent.UploadProgress` is missing `fileName`**
>
> The backend SSE spec (§6.4 event catalogue) lists `UPLOAD_PROGRESS` payload fields as
> `uploadId`, `chunkIndex`, `totalChunks`, **`fileName`**. The domain model in
> `sync/domain/SyncEvent.kt` maps this to `SyncEvent.UploadProgress(uploadId, progress, eventId)`
> — `fileName` was dropped during the R4 Wave 3 parse pass (the KDoc in that file notes it
> was "deferred to Wave 4 / W5a consumer"). Without `fileName`, an other-device upload row
> cannot display a human-readable label.
>
> **Blocker for:** AC-W5a-2-015 (other-device row label), AC-W5a-2-017 (labeled row
> renders without DAO lookup).
>
> **Required fix:** Add `fileName: String` to `SyncEvent.UploadProgress` and thread it
> through `SyncEventMapper` (or whichever mapper converts the raw SSE payload). The DAO
> lookup path (`PendingUploadDao.findById`) **must not** be used as a fallback for
> other-device uploads — that DAO only holds rows for *this* device's pending sessions.
>
> **Workaround (if fix is deferred):** Render the row with a placeholder label
> (e.g., `"Uploading…"`) keyed on `uploadId`. Flag as [AMBIGUOUS] below.

---

## Acceptance Criteria

### Functional Requirements — Transferring Section

- [ ] [AC-W5a-2-001] When `UploadProgressObserver.observeRunning()` emits at least one `UploadRunningProgress`, a "Transferring" section header is rendered above the active-upload rows in the Sync screen body — `design-cache/sync.md Row 1.3` | unit-testable
- [ ] [AC-W5a-2-002] When no uploads are running (both local and other-device feeds are empty), the "Transferring" section and its header are absent from the Sync screen body (no empty section header) — `design-cache/sync.md Row 3.1/3.2` | unit-testable
- [ ] [AC-W5a-2-003] The "Transferring" section header displays the active item count in the format matching the DS `list-section-header` component — `design-cache/sync.md Row 1.3` | visual
- [ ] [AC-W5a-2-004] Each in-flight local upload sourced from `UploadProgressObserver.observeRunning()` is rendered as a separate row with the file's `displayName` from `UploadRunningProgress.displayName` — `UploadProgressObserver.kt:67-71` | unit-testable
- [ ] [AC-W5a-2-005] Each local-upload row shows a determinate `progress-bar` (DS component `1546:8774`) whose fill fraction equals `UploadRunningProgress.fraction` (0.0–1.0) — `design-cache/sync.md Row 1.3` | visual
- [ ] [AC-W5a-2-006] The progress bar on a local-upload row never moves backwards: if a lower fraction arrives after a higher one (non-monotonic input), the bar stays at the previously-seen maximum — `BatchUploadAggregator.kt:158` contract applied to Sync feed | unit-testable
- [ ] [AC-W5a-2-007] When a local upload tracked in the Transferring section completes (`UploadProgressObserver.observe()` emits `UploadTerminalEvent.Completed`), the row is removed from the Transferring section — unit-testable
- [ ] [AC-W5a-2-008] When a local upload fails (`UploadTerminalEvent.Failed`), the row is removed from the Transferring section (failed rows are handled by W5a-3 — guard below) — unit-testable

### Functional Requirements — Other-Device Uploads (SyncEvent.UploadProgress)

> **DESCOPED — N/A as of PR #115 ([DEV-W5a-2-003](../deviations/DEV-W5a-2-003-no-remote-progress.md) + [ADR-016](../decisions/016-upload-progress-aggregators.md)).** In-flight upload progress is a local concern: the Sync tab shows only this device's uploads and does NOT consume `SyncEvent.UploadProgress`. Other devices' uploads surface only on commit (`ItemCreated`) or as conflicts. AC-W5a-2-009..016 and AC-W5a-2-013 (stale eviction) are therefore **N/A**, not failed. GAP-001 (the `fileName` field) was reverted. ERR-001/002 (local-vs-remote-echo dedup) are likewise N/A — there is no remote feed to dedup against.

- [ ] [AC-W5a-2-009] `SyncEvent.UploadProgress` events emitted by `SyncRepository.events` are consumed by the Sync ViewModel (this is the first consumer of this event subtype — currently parsed but unrouted) — `SyncEvent.kt:52-56`, `replan-2026-05-07.md §W5a-2` | unit-testable
- [ ] [AC-W5a-2-010] Each distinct `uploadId` in incoming `SyncEvent.UploadProgress` events is tracked as a separate other-device upload row in the Transferring section for the duration that progress events continue to arrive — unit-testable
- [ ] [AC-W5a-2-011] The progress bar on an other-device upload row advances with each successive `SyncEvent.UploadProgress` emission; `progress` (0–100 int) is mapped to a 0.0–1.0 fraction for the determinate progress bar — `spec §6.4 UPLOAD_PROGRESS payload: chunkIndex/totalChunks` | unit-testable
- [ ] [AC-W5a-2-012] When a `SyncEvent.ItemCreated` event arrives for an `uploadId` that has an active other-device row, the row is removed from the Transferring section (upload complete, item now visible) — `spec §6.4 ITEM_CREATED` | unit-testable
- [ ] [AC-W5a-2-013] Other-device upload rows that have received no progress update for more than 60 seconds are removed from the Transferring section (stale row eviction — the server emits on every chunk, so silence implies the upload ended without a clean terminal event) — `[AMBIGUOUS]` timeout value not in spec; 60 s is a reasonable default pending product confirmation | unit-testable
- [ ] [AC-W5a-2-014] Local-device upload rows (from `observeRunning()`) and other-device rows (from `SyncEvent.UploadProgress`) are merged into a single "Transferring" section list; local rows appear first, then other-device rows, ordered by first-seen time within each group — `design-cache/sync.md Row 1.3` | unit-testable
- [ ] [AC-W5a-2-015] [DEPENDS ON GAP-001 FIX] Each other-device upload row displays the file name from `SyncEvent.UploadProgress.fileName` as the row label — `spec §6.4 UPLOAD_PROGRESS: fileName field` | unit-testable
- [ ] [AC-W5a-2-016] [AMBIGUOUS — if GAP-001 is not fixed before this PR] Each other-device upload row renders a placeholder label (e.g., `"Uploading…"`) keyed on `uploadId` until a `fileName` field is added to `SyncEvent.UploadProgress`; the row must not be blank or crash when `fileName` is absent — unit-testable

### Functional Requirements — ongoing-operations-pill Footer

- [ ] [AC-W5a-2-017] When at least one upload row is active (local or other-device), the `ongoing-operations-pill` DS component (`1357:8177`) is rendered docked above the bottom navigation bar — `design-cache/sync.md Row 1.3`, component-to-screen index | visual
- [ ] [AC-W5a-2-018] The pill displays a summary of the form "N of M done" where N = completed uploads in the current session and M = total uploads tracked since the last quiet state — `design-cache/sync.md Row 1.3 ongoing-operations-pill` | unit-testable
- [ ] [AC-W5a-2-019] The pill's aggregate progress reflects a weighted average (or sum) of per-row fractions so the aggregate indicator advances smoothly as chunks land — unit-testable
- [ ] [AC-W5a-2-020] When all tracked uploads reach a terminal state (completed or failed-and-routed-to-W5a-3) and no new uploads begin within 2 seconds, the pill is no longer visible — unit-testable
- [ ] [AC-W5a-2-021] The pill is absent when the Transferring section is empty and no uploads have been tracked in this session — `design-cache/sync.md Row 3.1/3.2` | unit-testable
- [ ] [AC-W5a-2-022] On tablet layout, the `ongoing-operations-pill` is docked bottom-right (not bottom-full-width) — `design-cache/sync.md Row 4.1` | visual

### Functional Requirements — Transferring Scope Chip

- [ ] [AC-W5a-2-023] The count badge on the "Transferring" scope chip reflects the current number of active (non-terminal) upload rows — `SyncScopeChip.TRANSFERRING`, `SyncState.transferringCount` (currently always 0 in W5a-1, must be live-wired in W5a-2) | unit-testable
- [ ] [AC-W5a-2-024] When the "Transferring" chip is selected and the Transferring section contains rows, the body shows only the Transferring section (no Recent or Conflicts sections visible) — `design-cache/sync.md Row 2.3 pattern` | unit-testable
- [ ] [AC-W5a-2-025] When the "Transferring" chip is selected and the Transferring section is empty, the body shows the connectivity-aware empty copy (see Connectivity-Aware Empty Body section below) rather than a blank region — unit-testable

### Functional Requirements — Connectivity-Aware Empty Body

> These criteria extend W5a-1's `SyncEmptyBody` composable. The current implementation
> renders "Everything's synced" / "No syncs yet" regardless of connectivity status.
> W5a-2 makes the empty-body copy connectivity-aware when the Transferring queue is empty
> AND status is OFFLINE / ERROR / PAUSED.

- [ ] [AC-W5a-2-026] When the Transferring section is empty AND `SyncStatus` is `OFFLINE`, the body shows "Nothing to sync right now" (neutral copy) instead of "Everything's synced" or "No syncs yet" — `replan-2026-05-07.md §W5a-2` | unit-testable
- [ ] [AC-W5a-2-027] When the Transferring section is empty AND `SyncStatus` is `ERROR`, the body shows "Nothing to sync right now" (neutral copy) — `replan-2026-05-07.md §W5a-2` | unit-testable
- [ ] [AC-W5a-2-028] When the Transferring section is empty AND `SyncStatus` is `PAUSED` (Wi-Fi-only or generic), the body shows "Nothing to sync right now" (neutral copy) — `replan-2026-05-07.md §W5a-2` | unit-testable
- [ ] [AC-W5a-2-029] When `SyncStatus` is `SYNCED` and the Transferring section is empty, the existing "Everything's synced" / "No syncs yet" logic from W5a-1 is preserved unchanged — `SyncScreen.kt SyncEmptyBody` | unit-testable
- [ ] [AC-W5a-2-030] The new "Nothing to sync right now" empty-body string is declared in the Compose resources string file (not hardcoded in the composable) — unit-testable

### Cross-Cutting: Reliability

- [ ] [REL-001] `SyncRepository.events` is collected inside the ViewModel's `viewModelScope`; losing the Sync screen composable (navigation away) does not cancel the collection for the duration of `WhileSubscribed(5000ms)` — `SyncViewModel.kt:77-80` pattern preserved | unit-testable
- [ ] [REL-002] If `UploadProgressObserver.observeRunning()` throws an exception, the Sync screen does not show a blank body — the Transferring section is absent and the empty-body fallback renders — `spec 014 REL` | unit-testable
- [ ] [REL-003] If `SyncRepository.events` emits `Unknown` (unrecognized event type), the Transferring feed is unaffected — no crash, no state mutation — `SyncEvent.Unknown`, `spec §6.4` | unit-testable
- [ ] [REL-004] Other-device rows created from `SyncEvent.UploadProgress` events survive a configuration change (ViewModel survives rotation) — `SyncViewModel` is a `ViewModel`, state in `MutableStateFlow` | unit-testable

### Cross-Cutting: Security

- [ ] [SEC-001] The Sync ViewModel does not read or log file content, encryption keys, or any field beyond `uploadId`, `displayName`, `fraction`, and `progress` — `spec 015`, `CLAUDE.md §Security` | code review
- [ ] [SEC-002] `PendingUploadEntity` fields (including `temporaryCipherFilePath`, `expectedCiphertextSha256`, `keepBothToken`) are never surfaced to or logged by the SyncViewModel — `PendingUploadEntity.kt` | code review
- [ ] [SEC-003] The Sync screen does not display upload progress values for sessions belonging to other users (the SSE stream is account-scoped; this is enforced server-side, but the client must not display rows that have no matching `uploadId` in either the local session or the SSE stream) — `spec 015` | unit-testable

### Cross-Cutting: Offline

- [ ] [OFF-001] When `SyncStatus` is `OFFLINE`, the Transferring section continues to show any rows that were already present when the connection dropped — previously loaded data is not cleared on offline transition — `CLAUDE.md §Offline` | unit-testable
- [ ] [OFF-002] When the connectivity banner for OFFLINE is shown (from W5a-1), the Transferring section and the banner are both visible simultaneously — they are not mutually exclusive — `design-cache/sync.md Row 2.2` | visual

### Cross-Cutting: Performance

- [ ] [PERF-001] The Transferring section list does not cause jank when 10+ active upload rows are present; row recomposition is confined to rows whose `fraction` changed (use `key(uploadId)` in `LazyColumn`) — `spec 013`, `CLAUDE.md §Performance` | unit-testable / visual
- [ ] [PERF-002] `SyncEvent.UploadProgress` events from the SSE stream are debounced or sampled so that a burst of chunk events (e.g., fast LAN upload sending 50 chunks/s) does not cause 50 recompositions per second — `[AMBIGUOUS]` debounce interval not in spec; a 100 ms sample window is a reasonable default | unit-testable
- [ ] [PERF-003] The aggregate progress fraction in the `ongoing-operations-pill` is a derived computation from the row map, not a separately-maintained mutable counter, so it can never drift out of sync — unit-testable

### Cross-Cutting: Data Durability

- [ ] [DUR-001] Removing a row from the Transferring section when an upload completes or fails does NOT delete the corresponding `PendingUploadEntity` from the DAO — that deletion is the upload pipeline's responsibility, not the Sync screen's — `CLAUDE.md §Data Durability` | unit-testable

---

## Platform-Specific Requirements

### Android

- [ ] [AND-001] `UploadProgressObserver.observeRunning()` on Android wraps `WorkManager.getWorkInfosByTagFlow(UploadWorker.TAG)` and maps `WorkInfo.State.RUNNING` with `OUTPUT_DATA` progress key to `UploadRunningProgress`; the Sync ViewModel collects this same flow without duplicating the WorkManager subscription — `UploadProgressObserver.kt` contract | unit-testable
- [ ] [AND-002] `WorkInfo` emissions with `State.ENQUEUED` (not yet running) are not surfaced as active rows in the Transferring section — they belong in the Queued section (W5a-3 scope) — unit-testable

### iOS

- [ ] [IOS-001] `UploadProgressObserver.observeRunning()` on iOS reads from the same `IosUploadTerminalEventBus` SharedFlow (replay=0) used for terminal events, or a parallel in-process progress channel with the same replay=0 contract — `ADR-014` | unit-testable
- [ ] [IOS-002] BGContinuedProcessingTask progress updates are delivered to the Sync screen only while the app is foregrounded; no ghost-progress rows appear on cold start from a completed background session — `feedback_first_emission_flush_workinfos_flow.md` | unit-testable

### Adaptive / Tablet

- [ ] [TAB-001] On `WindowWidthSizeClass.EXPANDED` (tablet), the Transferring section and the `ongoing-operations-pill` render in the two-column layout shown in `design-cache/sync.md Row 4.1` — `ADR-008 WindowSizeClass` | visual

---

## Edge Cases & Error Paths

- [ ] [ERR-001] If a `SyncEvent.UploadProgress` event arrives for an `uploadId` that already has a local-device row (same device initiated and an SSE echo came back), the duplicate is merged into the existing local row rather than creating a second row — unit-testable
- [ ] [ERR-002] If `UploadProgressObserver.observeRunning()` emits an `UploadRunningProgress` for an `uploadId` that is already present in the other-device (SSE) rows, the local row replaces the other-device row (local source is higher-fidelity) — unit-testable
- [ ] [ERR-003] When the SSE connection drops mid-upload (`SyncStatus` transitions to ERROR or OFFLINE), other-device rows that were visible remain visible with their last-known progress fraction frozen — they are not removed until the stale-row timeout (AC-W5a-2-013) fires or connectivity is restored — unit-testable
- [ ] [ERR-004] `SyncEvent.UploadProgress` with `progress > 100` or `progress < 0` is clamped to `[0, 100]` before mapping to a 0.0–1.0 fraction; no assertion error or bar overflow — unit-testable
- [ ] [ERR-005] When the Sync ViewModel is cleared (screen permanently destroyed), all in-flight coroutine collectors for `observeRunning()` and `events` are cancelled — no orphaned collectors — unit-testable
- [ ] [ERR-006] A `SyncEvent.ItemCreated` arriving for an `uploadId` that has no corresponding Transferring row (e.g., app was backgrounded when the upload started) is silently ignored — no crash — unit-testable

---

## Out-of-Scope Guards (do not implement in W5a-2)

- [ ] [OOS-001] Failed-transfer rows, Retry-all, and Clear-all controls — W5a-3
- [ ] [OOS-002] Recent / Synced section (last N synced items) — W5a-3
- [ ] [OOS-003] Conflicts section content, count badge, and resolution affordance — W5a-4 / W5'
- [ ] [OOS-004] Batch-operations bottom-sheet redesign / `ongoing-operations-pill` tap-to-Sync navigation — W5a-5
- [ ] [OOS-005] Cancel or pause controls on individual transfer rows — even if the design shows a cancel icon, defer unless the control is trivially read-only (W5a-5 or later)
- [ ] [OOS-006] Download progress — no decrypt-on-download path until R5.4; uploads only in this PR
- [ ] [OOS-007] `SyncEvent.OperationProgress` / `OperationCompleted` / `OperationFailed` — batch-operation progress is a separate concern (W5a-3 or later)

---

## DS Component Pre-flight

These DS components are consumed by W5a-2. Verify drift status from
`design-cache/sync.md §Drift / blocked-on-DSM flags` before declaring the PR ready for review:

- [ ] [DS-W5a2-001] `progress-bar` (Figma `1546:8774`) — drift `?`; confirm the Determinate variant exists and maps to a Compose `LinearProgressIndicator` equivalent in the DS — `design-cache/sync.md` drift table | code review
- [ ] [DS-W5a2-002] `ongoing-operations-pill` (Figma `1357:8177`) — drift `yes`; confirm the Cut/Cancel layout variant is implemented before consuming in `SyncScreen` — `design-cache/sync.md` drift table | code review
- [ ] [DS-W5a2-003] `file-list-item · v2` in `state=Uploading` — used for Transferring rows; confirm `sync-badge` enum covers the `Uploading` state — `design-cache/sync.md` drift table | code review
- [ ] [DS-W5a2-004] `list-section-header` — already used in W5a-1 for future sections; confirm it accepts a count parameter or trailing label for the "N items" annotation — `design-cache/sync.md Row 1.3` | code review

---

## Ambiguous Items Summary

| ID | Item | Resolution needed |
|----|------|-------------------|
| GAP-001 | `SyncEvent.UploadProgress` missing `fileName` | Add `fileName: String` to domain model and SSE mapper before rendering labeled other-device rows |
| AC-W5a-2-013 | Stale-row eviction timeout (60 s) | Confirm with product or spec; no timeout is documented in spec 006 |
| AC-W5a-2-016 | Placeholder label when GAP-001 is not fixed | Acceptable fallback; must not be blank or crash |
| PERF-002 | SSE burst debounce interval (100 ms) | No performance budget in spec 006; validate empirically on device |
