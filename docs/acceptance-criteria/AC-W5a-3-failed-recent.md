# Feature: W5a-3 — Sync Tab Failed Transfers + Retry/Clear-all + Recent Section
## Primary Spec: docs/spec-sections/006-multi-device-sync-spec.md §6.3 (Failure)
## Related Specs:
- docs/spec-sections/014-reliability-spec.md §14.3 (retry semantics, actionable failure)
- docs/spec-sections/015-security-spec.md §15.2 (no credentials in UI layer)
- docs/spec-sections/008-offline-access-spec.md §8.3 (last-known-state guarantee)
- docs/spec-sections/013-performance-spec.md §13.2 (jank-free lists)
- docs/spec-sections/016-data-durability-spec.md §16.2 (clear = local view only)
- docs/implementation-plan/replan-2026-05-07.md §W5a-3
- docs/design-cache/sync.md phone-D (`1444:8385`) — "Failures · needs action" frame

> Wave: W5a-3 (PR 3 of the W5a Sync Tab stacked wave — builds on W5a-1 shell + W5a-2
> transfers feed, both merged)
>
> Design reference: phone-D `1444:8385` is the sole Figma frame for W5a-3 content.
> It shows a "Conflicts" section AND a "Failed" section with "Resolve all", "Retry all",
> "Clear all" action chips and per-row "Retry" buttons. The Conflicts section content is
> **OUT OF SCOPE for this PR** (W5a-4 / W5') — see OOS guards below.
>
> Screenshot path (short-lived URL): `docs/design-cache/sync-screenshots/phone-D-failures-needs-action.png`
> (ref: https://www.figma.com/api/mcp/asset/6010b06b-7a10-4914-b242-02749d544d27)

---

## Critical Data-Source Gaps to Resolve Before Implementation

### GAP-W5a-3-001 — "Recent synced" data source is ambiguous [AMBIGUOUS — MUST RESOLVE]

The design shows a "Recent" section (phone-E Row 1.1 / Row 2.4) with recently-synced
`file-list-item · v2` rows and relative timestamps. There are two candidate sources:

**Candidate A — In-memory `SyncEvent` log (ItemCreated / ItemUpdated / ItemDeleted)**
- `SyncEventDispatcher` routes `ItemCreated`, `ItemUpdated`, `ItemDeleted` through
  `SyncRepository.events: Flow<SyncEvent>`.
- Pro: arrives in real time, naturally ordered by event time, no additional query.
- Con: ephemeral — lost on process death or ViewModel recreation. A user leaving and
  returning to the Sync tab would see an empty Recent list even if files synced
  recently. GAP also: `SyncEvent.ItemCreated` carries only `itemId` + `parentId` —
  no `fileName`, no `mimeType`, no `sizeBytes`. A second lookup via
  `FileRepository.getItem(itemId)` would be required to populate each row, adding
  a suspend call per row, which must happen off-main and can fail if the item was
  deleted before the lookup.

**Candidate B — `FileRepository.getRecents(limit)` (Room-backed, sorted by `updatedAt`)**
- Already exists on `FileRepository`; backed by Room + the SSE-driven cache-invalidation
  path; returns `List<Item>` with full metadata.
- Pro: survives process death, naturally reflects SSE-driven cache updates (every
  `ITEM_CREATED` / `ITEM_UPDATED` invalidates the cached row, so the next `getRecents`
  call returns fresh data), full metadata available for row rendering.
- Con: `getRecents()` is a suspend fun, not a `Flow`. To make the section live-update
  as SSE events arrive, the ViewModel would need to re-fetch on each relevant `SyncEvent`
  emission (combine with `SyncRepository.events.filterIsInstance<SyncEvent.ItemCreated/Updated/Deleted>()`
  → `flatMapLatest { getRecents(limit) }`). OR a new `observeRecents(): Flow<List<Item>>`
  could be added to `FileRepository` (Room `@Query` returning `Flow<List<Item>>` sorted by
  `updatedAt desc` — lightweight addition).

**Recommended resolution (flag for implementer):** Candidate B via a new
`FileRepository.observeRecents(limit: Int): Flow<List<Item>>` backed by a Room
`@Query("SELECT * FROM items ORDER BY updated_at DESC LIMIT :limit")`. This gives
durability (survives process death), live updates (Room Flow auto-invalidates), and
full row metadata with zero extra suspend calls per row. The alternative (re-fetching
`getRecents()` on each SSE tick) risks thundering-herd on a batch SSE burst (10+
ITEM_CREATED events arriving within one second after a multi-file upload commits) and
requires `distinctUntilChanged` to avoid redundant emissions (cross-reference
`feedback_combine_flatmaplatest_distinct.md`).

**What W5a-3 MUST NOT do:** query the server for recent items directly. The Recent
section must be served from local Room cache only — no network call on Sync tab entry.

**Implementer must choose one candidate and document the decision as an ADR or
deviation before the PR is opened.**

---

### GAP-W5a-3-002 — Retry path requires master key access [AMBIGUOUS — MUST RESOLVE]

The per-row and "Retry all" actions must re-enqueue a failed upload via
`BackgroundUploadScheduler.enqueueUpload(uploadId)`. The Worker that runs subsequently
will call `WorkerMasterKeyProvider.getMasterKey()` to read the key written at login
(ADR-011 / ADR-013). Two sub-questions:

**Q1:** Does `BackgroundUploadScheduler.enqueueUpload(uploadId)` require the master key
at enqueue time, or only at Worker-run time?
- Answer from current code: `enqueueUpload` is a scheduling call only — the Worker reads
  the key independently. Retry is therefore just a re-enqueue call; NO key access in the
  ViewModel. **Confirmed safe.**

**Q2:** What happens if the session has expired since the failure (the `PendingUploadEntity`
still has the old `uploadSessionId` but the server already expired it)?
- `UploadRepository.resumeUpload()` calls `GET /uploads/{id}/status` first; a `410
  UPLOAD_SESSION_EXPIRED` causes the Worker to fail with `UploadError.SessionExpired`.
  The worker pipeline does NOT auto-reinitiate. The user would see a second terminal
  failure. No spec language covers this UI path — flag as AMBIGUOUS. Product should decide
  whether retry of a session-expired upload should be silent-fail → second Failed row, or
  whether the SyncScreen should detect `SessionExpired` and present a different affordance.
  **Until product decides, treat a second terminal failure as a new Failed row entry.**

---

## Scope Boundary

**In scope for W5a-3:**
- Failed section: list of terminally-failed uploads (this device) surfaced from
  `SyncActivityAggregator`'s evicted `Failed` rows; per-row clear ("×") and per-row
  "Retry" button.
- "Retry all" section action: re-enqueues all failed upload sessions.
- "Clear all" section action: removes all failed rows from UI (local-view-only; no
  server delete).
- "Failed" scope chip: wire count badge; filter body to Failed section only when selected.
- Recent section: recently-synced items with relative timestamps (source: see GAP-W5a-3-001).
- "Recent" scope chip: wire count badge; filter body to Recent section only when selected.
- `SyncState`, `SyncAction`, and `SyncViewModel` additions for both sections.

**Out of scope (see OOS guards):**
- Conflicts section content, "Resolve all" action (W5a-4 / W5').
- The "Queued" section (deferred; no spec detail, no Figma state).
- Download-failure rows (R5.4 / W5b).
- Batch bottom-sheet redesign (W5a-5).
- Cancel/pause in-flight uploads (W5a-5).

---

## Acceptance Criteria

### Functional Requirements — Failed Section: Data Model

- [ ] [AC-W5a-3-001] `SyncActivityAggregator` is extended (or a new `FailedUploadStore` is introduced) to **retain** `Failed`-terminal rows instead of immediately evicting them on `onLocalTerminal(UploadTerminalEvent.Failed)`. The Transferring section continues to evict the row immediately (AC-W5a-2-008 contract preserved); the Failed section owns the retained entries. — `SyncActivityAggregator.kt:161` current evict-on-fail line, `CLAUDE.md §Reliability` | unit-testable
  > Implementation note: The simplest shape is a second `LinkedHashMap<uploadId, FailedRow>` inside a new `FailedUploadStore` Koin `single`, fed by the same `UploadTerminalEvent.Failed` emissions the Aggregator already receives. The ViewModel collects both. An alternative is adding a `failed: Map<String, SyncFailedRow>` entry to the existing `SyncActivityAggregator` — either approach is acceptable; choose the one that keeps the Aggregator's CAS contract clean.

- [ ] [AC-W5a-3-002] `SyncFailedRow` (or equivalent domain type) carries: `uploadId: String`, `displayName: String`, `error: UploadError?`, and `failedAtMillis: Long`. The `failedAtMillis` is the system clock milliseconds at the time the `UploadTerminalEvent.Failed` was received by the ViewModel. — `UploadTerminalEvent.Failed` fields, `CLAUDE.md §Data Durability` | unit-testable

- [ ] [AC-W5a-3-003] A `SyncFailedRow` created from `UploadTerminalEvent.Failed` uses `event.uploadId`, `event.displayName`, and `event.error` (the optional `UploadError?`). When `event.error` is `null`, the UI maps it to a generic "Upload failed" string — it does NOT crash or display an empty error label. — `UploadTerminalEvent.Failed.error: UploadError?` | unit-testable

- [ ] [AC-W5a-3-004] Failed rows are ordered by `failedAtMillis` ascending (oldest failure first), so the user sees the order in which failures occurred. — `design-cache/sync.md §phone-D` (no explicit ordering specified in Figma; oldest-first is a standard convention for error lists) | unit-testable

- [ ] [AC-W5a-3-005] `SyncState` gains a `failedUploads: List<SyncFailedRow>` field (default `emptyList()`) and a derived `failedCount: Int` (= `failedUploads.size`), wired to the "Failed" chip badge (currently the scope chip set does not include "Failed" — see AC-W5a-3-021 for chip addition). — `SyncState.kt` | unit-testable

### Functional Requirements — Failed Section: Rendering

- [ ] [AC-W5a-3-006] When `SyncState.failedUploads` is non-empty and the selected chip allows it (ALL or a future FAILED chip), a "Failed" section header (`FoldioListSectionHeader`) is rendered above the failed rows. The header label is declared as a Compose string resource (not hardcoded). — `design-cache/sync.md phone-D (1444:8385)`, `006-multi-device-sync-spec.md §6.3` | unit-testable

- [ ] [AC-W5a-3-007] Each failed row displays the file's `displayName` from `SyncFailedRow.displayName` as the primary label. — `design-cache/sync.md phone-D` | unit-testable

- [ ] [AC-W5a-3-008] Each failed row displays a human-readable error message derived from `SyncFailedRow.error` via a mapping function (analogous to `UploadErrorToUiText.kt`). The mapping must cover every `UploadError` subtype; a fallback string handles `null` and unrecognized subtypes. — `upload/presentation/UploadErrorToUiText.kt`, `014-reliability-spec.md §14.3 ("clear error message")` | unit-testable

- [ ] [AC-W5a-3-009] Each failed row renders a `sync-badge` in state `Error` (Figma component `1001:472`, `1530:8733` instance confirmed in phone-D tree). The badge token uses `extended.errorContainer` / `onErrorContainer` per `design-cache/sync.md §Variable bindings`. — `design-cache/sync.md §Variable bindings`, drift flag for `sync-badge` | visual

- [ ] [AC-W5a-3-010] Each failed row has a per-row "Retry" button. Tapping it dispatches `SyncAction.OnRetryUpload(uploadId)` for the row's `uploadId`. — `design-cache/sync.md phone-D ("Retry" sibling btn)`, `006-multi-device-sync-spec.md §6.3 ("A manual retry option is presented")`, `014-reliability-spec.md §14.3` | unit-testable

- [ ] [AC-W5a-3-011] Each failed row has a per-row "Clear" (×) affordance. Tapping it dispatches `SyncAction.OnClearFailedUpload(uploadId)`. The row is immediately removed from `SyncState.failedUploads` (optimistic local removal). — `design-cache/sync.md phone-D`, `016-data-durability-spec.md §16.2` | unit-testable

- [ ] [AC-W5a-3-012] The Failed section renders inside a `LazyColumn` keyed on `uploadId` (consistent with `SyncTransferringSection`'s `items(key = { it.uploadId })` pattern) so a per-row state change causes only the affected row to recompose. — `SyncScreen.kt SyncTransferringSection pattern`, `013-performance-spec.md §13.2` | unit-testable

### Functional Requirements — Section-Level Actions (Retry All / Clear All)

- [ ] [AC-W5a-3-013] When the Failed section is non-empty, a row of action chips is rendered immediately below the section header: "Retry all" chip and "Clear all" chip. These map to Figma phone-D's "Retry all" and "Clear all" chips (the "Resolve all" chip in that frame belongs to the Conflicts section — OOS). — `design-cache/sync.md phone-D`, `006-multi-device-sync-spec.md §6.3` | unit-testable

- [ ] [AC-W5a-3-014] Tapping "Retry all" dispatches `SyncAction.OnRetryAllFailed`. The ViewModel re-enqueues every failed `uploadId` via `BackgroundUploadScheduler.enqueueUpload(uploadId)` in a `viewModelScope.launch`. The failed rows are NOT removed from the Failed list on retry dispatch — they remain visible until the Worker reports a new terminal event (Completed or Failed again). — `BackgroundUploadScheduler.enqueueUpload()`, `014-reliability-spec.md §14.3` | unit-testable

- [ ] [AC-W5a-3-015] Tapping "Clear all" dispatches `SyncAction.OnClearAllFailed`. The ViewModel clears the entire `failedUploads` list from `SyncState`. No server call is made. The corresponding `PendingUploadEntity` rows in Room are NOT deleted by this action (data durability — clearing the view does not erase the underlying data). — `CLAUDE.md §Data Durability`, `016-data-durability-spec.md §16.2` | unit-testable

- [ ] [AC-W5a-3-016] If `BackgroundUploadScheduler.enqueueUpload(uploadId)` throws for a single row during "Retry all" (e.g., the Work is already enqueued, or a platform error), that row's failure is logged but the retry continues for the remaining rows — one failed enqueue does not abort the entire "Retry all". — `BackgroundUploadScheduler` idempotent-enqueue contract, `014-reliability-spec.md §14.2` | unit-testable

- [ ] [AC-W5a-3-017] The "Retry all" and "Clear all" chips are absent when the Failed section is empty (the entire Failed section, including its header and action chips, is gone when `failedUploads` is empty). — unit-testable

### Functional Requirements — Retry Action Logic

- [ ] [AC-W5a-3-018] `SyncAction.OnRetryUpload(uploadId)` causes the ViewModel to call `BackgroundUploadScheduler.enqueueUpload(uploadId)` inside `viewModelScope.launch`. The master key is NOT accessed in the ViewModel — the Worker reads it independently via `WorkerMasterKeyProvider` (ADR-011). — `ADR-011`, `BackgroundUploadScheduler.kt:43` | unit-testable

- [ ] [AC-W5a-3-019] After a retry is dispatched for an `uploadId`, the corresponding `SyncFailedRow` is moved from the Failed section to the Transferring section IF (and only if) `UploadProgressObserver.observeRunning()` subsequently emits an `UploadRunningProgress` for that `uploadId`. Until a running-progress event arrives the row stays in the Failed list. — `SyncActivityAggregator.onLocalProgress()` | unit-testable
  > [AMBIGUOUS] No spec language defines whether the row should optimistically move to "Transferring" on retry-dispatch vs remain in "Failed" until the Worker reports running. Keeping it in Failed until the Worker confirms running is the conservative choice (avoids a ghost "Transferring" row if the Worker never starts). Confirm with product.

- [ ] [AC-W5a-3-020] If a retried upload terminally fails a second time, a new `SyncFailedRow` is created for the same `uploadId` with an updated `failedAtMillis`. If the prior row for that `uploadId` is still in the Failed list (not yet cleared by the user), the new entry **replaces** it (keyed on `uploadId`) rather than creating a duplicate. — unit-testable

### Functional Requirements — Failed Scope Chip

- [ ] [AC-W5a-3-021] The "Failed" scope chip is added to the chip row after "Conflicts" (making the chip set ALL / Transferring / Queued / Failed / Conflicts, or a different order if the design specifies — resolve against phone-D Figma which currently shows 3 chips: All / Transferring / Conflicts — add "Failed" in the position that best fits the phone-D information hierarchy). — `SyncScopeChip.kt`, `design-cache/sync.md phone-D` | unit-testable
  > [AMBIGUOUS] The existing `SyncScopeChip` enum has: ALL, TRANSFERRING, QUEUED, CONFLICTS. The design does not show a FAILED chip explicitly — phone-D shows the section inline. W5a-3 must decide whether to add a FAILED chip (for "show only failed" filter) or surface Failed as a permanent inline section under ALL. The task brief says "wire their content", implying the chip pre-exists — but the current enum has no FAILED entry. A new `SyncScopeChip.FAILED` entry requires an enum addition and a new chip string resource. Flag for designer confirmation.

- [ ] [AC-W5a-3-022] The "Failed" chip count badge equals `SyncState.failedCount`. When `failedCount > 0`, the badge is visible in the format matching the existing `sync_chip_with_count` string resource (`"$base ($count)"`). When `failedCount == 0`, the badge is suppressed (consistent with AC-W5a-1-008 resolution). — `SyncScopeChip`, `SyncState.failedCount`, `SyncScreen.kt SyncScopeChipsRow` | unit-testable

- [ ] [AC-W5a-3-023] When "Failed" chip is selected and `failedUploads` is non-empty, the body shows only the Failed section (no Transferring, no Recent, no Conflicts). — unit-testable

- [ ] [AC-W5a-3-024] When "Failed" chip is selected and `failedUploads` is empty, the body shows the same connectivity-aware empty body as other empty-chip states (not a blank screen). The copy may be "No failed transfers" or the generic neutral empty state — resolve against design. — `014-reliability-spec.md §14.2`, `CLAUDE.md §Reliability` | unit-testable

### Functional Requirements — Recent Section: Data Model

> **DESCOPED — N/A (maintainer decision, W5a-3).** The Recent section AND a Recent chip are dropped from W5a-3 entirely: no `observeRecents`, no Room query, no Recent chip. The chip set is All / Transferring / Queued / Conflicts / **Failed**. All Recent-Section ACs below (AC-W5a-3-025 through the Recent Scope Chip group, plus GAP-W5a-3-001) are **N/A**, not failed. (Recent files are already surfaced by Home + the Recents tab.)

- [ ] [AC-W5a-3-025] The ViewModel subscribes to a `Flow<List<Item>>` of recently-synced items (see GAP-W5a-3-001 for source selection). The subscription is established in `onStart()` alongside the existing `observeStatus()` / `observeAggregate()` calls, guarded by the existing `hasLoadedInitialData` flag so only one collector is launched per ViewModel lifetime. — `SyncViewModel.kt` `onStart` pattern | unit-testable

- [ ] [AC-W5a-3-026] `SyncState` gains a `recentItems: List<SyncRecentRow>` field (default `emptyList()`). `SyncRecentRow` carries: `itemId: String`, `displayName: String`, `isFolder: Boolean`, `updatedAt: Instant`, `mimeType: String?`. The `updatedAt` field is the server timestamp from `Item.updatedAt`. — `filemanagement/domain/Item.kt` | unit-testable

- [ ] [AC-W5a-3-027] The Recent section shows the most recent **N** items, where N ≤ 20 (a practical cap that keeps the list readable; `FileRepository.getRecents(limit = 20)` already uses this value). Items are ordered newest-first by `updatedAt`. — `FileRepository.getRecents(limit = 20)` | unit-testable
  > [AMBIGUOUS] No spec defines N. 20 is the existing `getRecents` default; confirm with product whether a smaller cap (e.g., 10) is preferred for the Sync tab vs the Home strip.

- [ ] [AC-W5a-3-028] The Recent section does NOT include items whose `uploadId` is currently in the Transferring section or the Failed section — an item that just completed uploading should eventually appear once the transfer row is evicted after the Done linger (AC-W5a-2-007 / `DONE_LINGER_MS = 2000`). — unit-testable
  > [AMBIGUOUS] Deduplication between "still in Transferring" and "now in Recent" is an edge case not addressed in the spec. If `getRecents()` returns an item that also has an active Transferring row, two rows for the same file would appear simultaneously. Simplest fix: filter `recentItems` against the current `transfers` uploadId set — but `SyncRecentRow` maps by `itemId`, not `uploadId`, so the join is impractical without an additional Room query. Recommend leaving deduplication out of scope for this PR and filing a follow-up issue.

### Functional Requirements — Recent Section: Rendering

- [ ] [AC-W5a-3-029] When `SyncState.recentItems` is non-empty and the selected chip allows it (ALL or RECENT — see AC-W5a-3-037), a "Recent" section header is rendered below the Failed section (or at the top of the body if Failed is empty). The header label is a Compose string resource. — `design-cache/sync.md Row 1.1 / Row 2.4`, `006-multi-device-sync-spec.md §6.3 ("completed state is shown")` | unit-testable

- [ ] [AC-W5a-3-030] Each Recent row displays the item name from `SyncRecentRow.displayName` as the primary label. — `design-cache/sync.md Row 1.1 / Row 2.4 (file-list-item v2 Synced)` | unit-testable

- [ ] [AC-W5a-3-031] Each Recent row renders a `sync-badge` in state `Synced` (tokens: `extended.successContainer` / `onSuccessContainer` per `design-cache/sync.md §Variable bindings`). — `design-cache/sync.md`, `sync-badge (1001:472) state=Synced` | visual

- [ ] [AC-W5a-3-032] Each Recent row displays a relative timestamp derived from `SyncRecentRow.updatedAt` (e.g., "2 min ago", "Yesterday", "3 days ago"). The relative formatting must use the KMP `kotlin.time` API or a shared formatter — no platform-specific date-formatting in commonMain. — `design-cache/sync.md Row 2.4 "relative timestamps"` | unit-testable
  > Implementation note: `kotlin.time.Instant` and `Clock.System` are available in commonMain. A simple `RelativeTimeFormatter` that produces strings in the format "Xs ago / Xm ago / Xh ago / Yesterday / X days ago" is sufficient. The formatter should be injected as a dependency so tests can inject a fixed clock (same pattern as `SyncActivityAggregator`'s injected `Clock`).

- [ ] [AC-W5a-3-033] Recent rows are rendered inside the same `LazyColumn` as the Transferring and Failed sections (a single scrollable body), keyed on `itemId` so a `recentItems` list change recomposes only the changed rows. — `SyncScreen.kt LazyColumn pattern`, `013-performance-spec.md §13.2` | unit-testable

- [ ] [AC-W5a-3-034] When `SyncState.recentItems` is empty (no recent activity yet), the "Recent" section header and its rows are absent — the empty-body composable takes over (no empty section header visible). — unit-testable

- [ ] [AC-W5a-3-035] The Recent section is absent when "Failed" chip is selected (chip filter applies — see AC-W5a-3-023). — unit-testable

### Functional Requirements — Recent Scope Chip

- [ ] [AC-W5a-3-036] The count badge on the "Recent" scope chip (already in `SyncScopeChip.ALL / QUEUED / CONFLICTS / TRANSFERRING` in W5a-1 — but note: the current enum does NOT have a RECENT entry; the design cache shows "Recent" as a chip in Row 2.4; wire requires an enum addition or confirm the chip pre-existed as QUEUED rebranded) is equal to `SyncState.recentItems.size`. — `SyncScopeChip.kt`, `design-cache/sync.md Row 2.4` | unit-testable
  > [AMBIGUOUS] The current `SyncScopeChip` enum has: ALL, TRANSFERRING, QUEUED, CONFLICTS. The design cache describes a "Recent" filter chip in Row 2.4. "QUEUED" is listed in W5a-1 but has no Figma backing in the confirmed phones. The specifier must clarify: does "Recent" replace "Queued", or is it a fifth chip? This is a **scope-chip ordering decision** that affects both `SyncScopeChip.kt` and the Figma source. Flag for designer/product before implementation.

- [ ] [AC-W5a-3-037] When "Recent" chip is selected and `recentItems` is non-empty, the body shows only the Recent section (no Transferring, no Failed, no Conflicts). — `design-cache/sync.md Row 2.4` | unit-testable

- [ ] [AC-W5a-3-038] When "Recent" chip is selected and `recentItems` is empty, the body shows the "No syncs yet" empty state (or equivalent neutral copy) — not a blank screen. — `CLAUDE.md §Reliability`, `014-reliability-spec.md §14.2` | unit-testable

### Cross-Cutting: Reliability

- [ ] [REL-W5a-3-001] When `failedUploads` is non-empty, the Sync screen body is never blank — the Failed section renders regardless of `SyncStatus`. A device going offline while a Failed section is visible MUST still show the Failed rows. — `CLAUDE.md §Reliability`, `014-reliability-spec.md §14.2` | unit-testable

- [ ] [REL-W5a-3-002] After the maximum automatic retry budget is exhausted inside the Worker (`UploadError.ChunkRetryExhausted`), the upload surface-to-Failed path fires exactly once: `UploadTerminalEvent.Failed` with `error = UploadError.ChunkRetryExhausted(chunkIndex)`. The Failed row must display the failure, not a blank error. — `014-reliability-spec.md §14.3 ("after maximum retries, marked failed with clear error")` | unit-testable

- [ ] [REL-W5a-3-003] The `observeRecentItems` flow collection is wrapped in `.catch {}` (swallow-and-log) so a database query failure does not clear the existing `recentItems` list — it leaves the last-known Recent list visible. — `014-reliability-spec.md §14.2 ("last known state")`, `CLAUDE.md §Reliability` | unit-testable

- [ ] [REL-W5a-3-004] If `BackgroundUploadScheduler.enqueueUpload` throws during a per-row or "Retry all" action, the ViewModel catches the exception inside the `launch` block, logs it, and shows a one-time snackbar event (`SyncEvent.ShowError`) — the app does not crash and the row remains in the Failed list so the user can retry again. — `014-reliability-spec.md §14.3 ("surface failures with actionable recovery")` | unit-testable

- [ ] [REL-W5a-3-005] The `recentItems` list is populated from the local Room cache on ViewModel creation — it does not wait for an SSE event or a network response. The Recent section is non-blank on the first frame after the ViewModel starts if Room has cached data. — `CLAUDE.md §Reliability`, `008-offline-access-spec.md §8.3` | unit-testable

### Cross-Cutting: Security

- [ ] [SEC-W5a-3-001] The ViewModel does NOT read, log, or pass through any `PendingUploadEntity` fields beyond `uploadId` and `displayName`. Specifically, `temporaryCipherFilePath`, `expectedCiphertextSha256`, `keepBothToken`, and `masterKeySlotAlias` are never loaded into `SyncState`. — `015-security-spec.md §15.2`, `CLAUDE.md §Security` | code review

- [ ] [SEC-W5a-3-002] The error message mapped from `UploadError` for Failed-row display does NOT include any cryptographic detail, server internal error codes, or raw exception messages. The user sees a stable localized string only. — `015-security-spec.md §15.2` | code review

- [ ] [SEC-W5a-3-003] The "Retry" action calls `BackgroundUploadScheduler.enqueueUpload(uploadId)` only — the ViewModel never touches `WorkerMasterKeyProvider` or any `MasterKeyVault` / Keystore / Keychain API directly. Master key access stays inside the Worker boundary. — `ADR-011`, `CLAUDE.md §Security` | code review

### Cross-Cutting: Offline

- [ ] [OFF-W5a-3-001] When `SyncStatus` is `OFFLINE`, the Failed section remains visible with all existing failed rows — transitioning to offline does NOT clear the Failed list. The online/offline banner (from W5a-1) and the Failed section appear simultaneously. — `CLAUDE.md §Offline`, `design-cache/sync.md Row 2.2 (offline + body)` | unit-testable

- [ ] [OFF-W5a-3-002] When `SyncStatus` is `OFFLINE`, tapping "Retry" or "Retry all" still dispatches the re-enqueue. The Worker will self-defer on the connectivity constraint (WorkManager network constraint / BGTaskScheduler connectivity requirement) — the ViewModel does NOT gate retry on connectivity. The user is not shown an "offline" error on retry tap; the Worker will start when connectivity returns. — `014-reliability-spec.md §14.2 (resume automatically when connectivity returns)` | unit-testable

- [ ] [OFF-W5a-3-003] The Recent section continues to show the last-fetched `recentItems` list when the device is offline — no "offline, data unavailable" message replaces the Recent rows. The offline banner from W5a-1 already communicates connectivity state. — `CLAUDE.md §Offline`, `008-offline-access-spec.md §8.3` | unit-testable

### Cross-Cutting: Performance

- [ ] [PERF-W5a-3-001] The Failed section list does not cause jank with up to 20 failed rows; recomposition is confined to changed rows via `key(uploadId)` in the LazyColumn. — `013-performance-spec.md §13.2`, `CLAUDE.md §Performance` | visual

- [ ] [PERF-W5a-3-002] The Recent section list does not cause jank with 20 rows; recomposition is confined to changed rows via `key(itemId)`. — `013-performance-spec.md §13.2` | visual

- [ ] [PERF-W5a-3-003] If the Recent section data source is a Room `Flow<List<Item>>` (Candidate B per GAP-W5a-3-001), it must be combined with the status/aggregator flows using `distinctUntilChanged()` to prevent redundant re-emissions when unrelated Room writes occur. — `feedback_combine_flatmaplatest_distinct.md`, `013-performance-spec.md §13.2` | unit-testable

- [ ] [PERF-W5a-3-004] Relative timestamp formatting in `SyncRecentRow` is NOT done inside a `@Composable` function's body on each recomposition — the formatted string is derived in the ViewModel mapping step (or a formatter class called from the ViewModel) and stored as a `String` on `SyncRecentRow`. This avoids re-formatting on every frame. — `CLAUDE.md §Performance` | code review

### Cross-Cutting: Data Durability

- [ ] [DUR-W5a-3-001] "Clear all" from the Failed section removes rows from `SyncState` only (in-memory ViewModel state). The `PendingUploadEntity` rows in Room are NOT deleted. The `temporaryCipherFilePath` (the local ciphertext blob) is NOT deleted. The server upload session is NOT cancelled. Only the user's *view* of the failure is cleared. — `CLAUDE.md §Data Durability`, `016-data-durability-spec.md §16.2` | unit-testable

- [ ] [DUR-W5a-3-002] Per-row "Clear" (×) removes only that row from `SyncState.failedUploads` (same durability guarantee as DUR-W5a-3-001). — `016-data-durability-spec.md §16.2` | unit-testable

- [ ] [DUR-W5a-3-003] The Recent section read path (from Room or in-memory log) never issues a `DELETE` or `UPDATE` against the Room `items` table. Reading recent items is strictly read-only. — `016-data-durability-spec.md §16.2` | unit-testable

---

## Platform-Specific Requirements

### Android

- [ ] [AND-W5a-3-001] `BackgroundUploadScheduler.enqueueUpload(uploadId)` on Android is implemented as `WorkManager.enqueueUniqueWork(uploadId, ExistingWorkPolicy.KEEP, ...)` — re-enqueueing an already-running or already-succeeded uploadId is a no-op (KEEP policy), so "Retry all" on a completed upload is safe. — `BackgroundUploadScheduler` Android actual | unit-testable

- [ ] [AND-W5a-3-002] The SyncScreen and SyncViewModel additions compile and run on Android without `androidMain` changes — all new logic is in `commonMain`. The `BackgroundUploadScheduler` Android actual is consumed via Koin injection (no cast in VM). — `./gradlew :composeApp:assembleDebug` | build-testable

### iOS

- [ ] [IOS-W5a-3-001] The SyncScreen and SyncViewModel additions compile and run on the iOS target. The `BackgroundUploadScheduler` iOS actual (`BGTaskScheduler` binding) is consumed via Koin injection. No new `iosMain` actual is required unless the `RelativeTimeFormatter` uses a platform clock API. — `./gradlew :composeApp:compileKotlinIosArm64` | build-testable

- [ ] [IOS-W5a-3-002] On iOS, re-enqueueing a BGTask for an already-completed uploadId via `BackgroundUploadScheduler.enqueueUpload` does not crash or produce a duplicate task. The iOS actual must guard against this (BGTaskScheduler `submit` with the same identifier replaces; verify no side effect). — `ADR-014`, `BackgroundUploadScheduler` iOS actual | unit-testable

### Adaptive / Tablet

- [ ] [TAB-W5a-3-001] On `WindowWidthSizeClass.EXPANDED` (tablet), the Failed section and Recent section render inside the same adaptive layout used by the Transferring section (W5a-2 established the two-column tablet layout in `design-cache/sync.md Row 4.1`). No new adaptive changes are required unless the Failed section introduces a side-panel; if so, consult the Row 4 Figma frame. — `ADR-008 WindowSizeClass`, `design-cache/sync.md Row 4` | visual

---

## Edge Cases & Error Paths

- [ ] [ERR-W5a-3-001] If `UploadTerminalEvent.Failed` arrives for an `uploadId` that is NOT in the current Transferring section (e.g., the upload was initiated before the Sync screen was opened), a `SyncFailedRow` is still created and added to the Failed section. The row does NOT require a prior Transferring entry. — `SyncActivityAggregator` terminal-handling path | unit-testable

- [ ] [ERR-W5a-3-002] If `UploadTerminalEvent.Failed` arrives for an `uploadId` that is ALREADY in the Failed list (second terminal failure after a retry), the existing row is replaced (keyed on `uploadId`) with updated `error` and `failedAtMillis` — no duplicate row. — unit-testable

- [ ] [ERR-W5a-3-003] If the user clears a Failed row and the underlying Worker then retries and fails again (`UploadTerminalEvent.Failed` fires a second time for the same `uploadId`), the row re-appears in the Failed section. The clear was a view-only action; the pipeline continues. — `DUR-W5a-3-001` contract | unit-testable

- [ ] [ERR-W5a-3-004] When `SyncStatus` transitions rapidly (SYNCED → OFFLINE → SYNCED) while the Failed section is visible, the Failed rows are not cleared by the status change — `SyncState.failedUploads` is mutated only by terminal-event and clear-action paths. — unit-testable

- [ ] [ERR-W5a-3-005] If `FileRepository.getRecents()` (or `observeRecents()`) returns an empty list on the first collection, the Recent section header does not flash in and out — `recentItems` starts as `emptyList()` and the section is simply absent. — unit-testable

- [ ] [ERR-W5a-3-006] If the Recent section data source emits a list of size > 20 (e.g., the backing query does not limit), the ViewModel caps the list at 20 items before assigning to `SyncState.recentItems`. This prevents unbounded list growth in a long-lived session. — unit-testable

- [ ] [ERR-W5a-3-007] Rapid tapping of "Retry all" does not enqueue the same `uploadId` multiple times because `BackgroundUploadScheduler.enqueueUpload` is idempotent (KEEP policy on Android, replace on iOS). The ViewModel may additionally guard with a debounce or a `clicked` flag, but the platform contract is the primary safety net. — `BackgroundUploadScheduler` idempotent-enqueue contract | unit-testable

- [ ] [ERR-W5a-3-008] When the ViewModel is cleared (screen permanently destroyed), in-flight `viewModelScope.launch` coroutines for retry operations are cancelled — no retry continues after navigation away. — unit-testable

---

## New `SyncAction` Entries Required

The following actions must be added to `SyncAction.kt` (currently only `OnRetryClick` and `OnChipSelected` exist):

- [ ] [AC-W5a-3-039] `SyncAction.OnRetryUpload(uploadId: String)` — per-row retry. — `SyncAction.kt` | unit-testable
- [ ] [AC-W5a-3-040] `SyncAction.OnClearFailedUpload(uploadId: String)` — per-row clear. — `SyncAction.kt` | unit-testable
- [ ] [AC-W5a-3-041] `SyncAction.OnRetryAllFailed` — section-level retry all. — `SyncAction.kt` | unit-testable
- [ ] [AC-W5a-3-042] `SyncAction.OnClearAllFailed` — section-level clear all. — `SyncAction.kt` | unit-testable

All four actions are handled inside `SyncViewModel.onAction(action)`. The `when` block must be exhaustive — adding an unhandled `SyncAction` subtype must be a compile error. — `SyncViewModel.kt onAction` | unit-testable

---

## DS Component Pre-flight

Before this PR merges, verify these components (flagged `drift: yes` in `design-cache/sync.md`) are Compose-implemented for the states W5a-3 consumes:

- [ ] [DS-W5a-3-001] `sync-badge` (Figma `1001:472`) — W5a-3 consumes the `Error` state (Failed rows) and the `Synced` state (Recent rows). Verify both enum variants exist in the Compose `SyncBadgeState` enum (or equivalent) — `design-cache/sync.md §Drift flags` (drift=yes) | code review

- [ ] [DS-W5a-3-002] `file-list-item · v2` in state `Failed` — check whether the existing `FileItemRow` or its Sync-tab equivalent handles a `SyncTransferStatus.Failed` visual state, or whether a new variant is needed for the Failed row layout (which adds a "Retry" button and an error-message secondary line not present in the Transferring row). The Failed row layout likely needs a purpose-built composable (cf. `SyncTransferItem` in `SyncScreen.kt`). — `design-cache/sync.md phone-D` | code review

- [ ] [DS-W5a-3-003] `file-list-item · v2` in state `Synced` (for Recent rows) — verify the existing DS component covers a trailing `sync-badge` Synced variant with a relative timestamp in the secondary slot. If the `SyncTransferItem` pattern from W5a-2 is reused for Recent rows, ensure the layout matches Figma Row 2.4. — `design-cache/sync.md Row 2.4` | visual

---

## Out-of-Scope Guards (do not implement in W5a-3)

| Guard | Belongs to |
|---|---|
| [OOS-W5a-3-001] Conflicts section content, "Resolve all" chip, conflict-row badges from `ConflictRepository` | W5a-4 / W5' |
| [OOS-W5a-3-002] The "Resolve all" chip visible in phone-D frame — deferred; it is adjacent to the Conflicts section header (OOS) | W5a-4 |
| [OOS-W5a-3-003] Batch bottom-sheet redesign / `ongoing-operations-pill` tap-to-Sync navigation | W5a-5 |
| [OOS-W5a-3-004] Cancel / pause controls on in-flight Transferring rows | W5a-5 |
| [OOS-W5a-3-005] Download-failure rows in the Failed section — no decrypt-on-download path until R5.4 / W5b | W5b |
| [OOS-W5a-3-006] `SyncEvent.OperationProgress` / `OperationCompleted` / `OperationFailed` (batch-op progress) | W5a-3+ (already OOS-guarded in W5a-2) |
| [OOS-W5a-3-007] Persistent Failed list across process death (failed rows live in ViewModel memory only; if the user kills and restarts the app, the Failed list is empty until the next terminal failure event) | Future — no spec requirement for persistence |

---

## Ambiguous Items Summary

| ID | Item | Resolution needed | Blocking? |
|----|------|-------------------|-----------|
| GAP-W5a-3-001 | "Recent synced" data source: in-memory SyncEvent log vs Room `observeRecents()` | Decide before implementation; recommend Candidate B (Room Flow) | YES — affects domain layer |
| GAP-W5a-3-002 | Retry of session-expired upload: second failure vs special affordance | Product decision | LOW — second failure is safe default |
| AC-W5a-3-019 | Row move on retry: stays in Failed until Worker reports Running vs optimistic move | Product decision | MEDIUM |
| AC-W5a-3-021 | "Failed" chip: add to SyncScopeChip enum or surface Failed inline under ALL | Designer/product confirmation | YES — affects enum, string resources |
| AC-W5a-3-027 | Recent section item cap (N = 20 or smaller) | Product preference | LOW |
| AC-W5a-3-028 | Dedup between Transferring rows and Recent rows (same file) | Follow-up issue acceptable | LOW |
| AC-W5a-3-036 | "Recent" chip: does it replace "Queued" or is it a fifth chip? | Designer confirmation | YES — affects chip count and ordering |
