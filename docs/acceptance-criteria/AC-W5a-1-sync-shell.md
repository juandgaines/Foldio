# Feature: Sync Tab — Screen Shell + Status Header + Connectivity States
## Primary Spec: `docs/spec-sections/006-multi-device-sync-spec.md` §6.3
## Related Specs: `docs/spec-sections/008-offline-access-spec.md`, `docs/spec-sections/011-user-settings-spec.md`, `docs/spec-sections/012-device-compatibility-spec.md`, `docs/spec-sections/014-reliability-spec.md`

> Wave: W5a-1 (PR 1 of the W5a Sync Tab stacked wave)
> Date: 2026-05-25
> Design cache: `docs/design-cache/sync.md` (Figma `1444:8111`, node IDs `1444:8115`–`1444:8483`)

---

## Scope boundary

**In scope for this PR:**
- Replacing `SyncPlaceholderScreen` with a real `SyncScreen` + `SyncViewModel`
- Connection/sync state header (connection-pin + status text) driven by the existing `SyncRepository.status: StateFlow<SyncStatus>`
- Inline-card banners for Paused, Offline, and Wi-Fi-only states
- Sync error state: `FoldioSyncErrorBanner` visible + `retry()` wired
- Scope chips (All / Transferring / Queued / Conflicts) rendering with static-zero counts (chip sections empty)
- Empty states: "All synced" and "Nothing to sync yet"

**Out of scope — do NOT verify in this PR:**
- Active transfers feed / progress bars / ongoing-operations-pill (W5a-2)
- Failed-transfer list, Recent activity section (W5a-3)
- Conflicts section content, conflict-resolution dialog (W5a-4 / W5')
- Change-propagation correctness between devices (sync engine behavior, already shipped)

---

## Acceptance Criteria

### Functional Requirements — Screen Shell & Navigation

- [ ] **AC-006-100** The Sync tab screen exists as a proper composable (`SyncScreen`) and is registered in `homeNavGraph` at `composable<SyncRoute>`; it no longer renders `SyncPlaceholderScreen`. — `006-multi-device-sync-spec.md §6.3`, design-cache Row 1 (all phones)

- [ ] **AC-W5a-1-001** Tapping the 4th bottom-nav item ("Sync", `CloudSync` icon) navigates to `SyncRoute` from any other tab without restarting the destination or losing back-stack state. — `navigation/Routes.kt`, `FoldioNavItems.kt` (4th item)

- [ ] **AC-W5a-1-002** The Sync screen owns its own `FoldioScaffold` with a `FoldioBrandTopBar` (title "Sync") per the root-column-not-scaffold rule; the bottom bar / nav-rail chrome from `App.kt` renders correctly around it. — `feedback_root_column_not_scaffold`, design-cache §chrome desc.

- [ ] **AC-W5a-1-003** A `SyncViewModel` is introduced in `sync/presentation/`; it receives `SyncRepository` via Koin injection and exposes `state: StateFlow<SyncState>`. The VM does NOT own the SSE lifecycle — it only observes `SyncRepository.status` and calls `SyncRepository.retry()`. — `006-multi-device-sync-spec.md §6.3` (AC-006-105), `replan-2026-05-07.md §W5a`

- [ ] **AC-W5a-1-004** `SyncViewModel` subscribes to `SyncRepository.status` via `onStart()` (called from `LaunchedEffect(Unit)` in the nav-graph composable), following the `feedback_vm_onstart_pattern`. — `feedback_vm_onstart_pattern`

### Functional Requirements — Connection / Status Header

- [ ] **AC-006-100** (Connecting) On cold launch, before the SSE connection is established, the status header shows the Connecting indicator (`connection-pin` Connecting variant / `FoldioSyncStatusPill` with `SyncStatus.CONNECTING`). — `006-multi-device-sync-spec.md §6.3`, design-cache Row 1.2 (phone `1444:8208`-ish Connecting state)
  > **Verification note:** Unit-testable — set a fake `SyncRepository.status` to `CONNECTING` and assert the header renders the connecting label.

- [ ] **AC-006-101** (Synced) Once `SyncRepository.status` emits `SYNCED`, the status header transitions to the Synced/Online indicator without requiring any user action. — `006-multi-device-sync-spec.md §6.3`, design-cache Row 1.1 (phone E `1444:8483`)
  > **Verification note:** Unit-testable via fake status flow.

- [ ] **AC-006-102** (Paused — network drop) When `SyncRepository.status` emits `PAUSED` (caused by a network drop), an `inline-card` variant=Warning (`FoldioSyncStatusPill` with `wifiOnly = false`) is shown at the top of the body. The banner text communicates that sync is paused and will resume when connectivity returns. — `006-multi-device-sync-spec.md §6.3`, design-cache Row 2.2 (phone C `1444:8291`)
  > **Verification note:** Unit-testable. Also visually verifiable against phone-C screenshot.

- [ ] **AC-006-103** (Paused — Wi-Fi-only on cellular) When `SyncRepository.status` emits `PAUSED` **and** the Wi-Fi-only preference is active, the status header/banner shows "Waiting for Wi-Fi" text — **distinct** from the generic "Paused" message. The banner uses the Warning inline-card variant. — `006-multi-device-sync-spec.md §6.3`, `011-user-settings-spec.md §11.3`, design-cache Row 2.1 (phone B `1444:8208`)
  > **Verification note:** Unit-testable via (PAUSED, wifiOnly=true) vs (PAUSED, wifiOnly=false) state distinction. VISUAL — compare against phone-B screenshot.

- [ ] **AC-006-104** (Error) When `SyncRepository.status` emits `ERROR`, the existing `FoldioSyncErrorBanner` (full-width warning-tinted row with error icon + body text) is shown — this component already exists and must be rendered in the Sync tab body, not suppressed. — `006-multi-device-sync-spec.md §6.3`, `FoldioSyncErrorBanner.kt`, design-cache Row 1 phone D (`1444:8385`)
  > **Verification note:** Unit-testable — assert banner is present in composition when status = ERROR.

- [ ] **AC-006-105** (Retry wired) Tapping the "Retry" button in `FoldioSyncErrorBanner` calls `SyncRepository.retry()` exactly once. — `006-multi-device-sync-spec.md §6.3`, `SyncRepository.kt`
  > **Verification note:** Unit-testable — mock `SyncRepository`, assert `retry()` called on button tap.

- [ ] **AC-W5a-1-005** (Offline) When `SyncRepository.status` emits `OFFLINE`, the body shows an `inline-card` variant=Error (or equivalent offline banner) with the text "You're offline. Sync will resume when you reconnect." — the banner is rendered via the `OFFLINE` branch in the screen, not the Wi-Fi-only PAUSED branch. — `006-multi-device-sync-spec.md §6.3`, `008-offline-access-spec.md §8.3`, design-cache Row 2.2
  > **Verification note:** Unit-testable via (OFFLINE) vs (PAUSED) status distinction.

- [ ] **AC-006-107** The status header (connection-pin / pill / banner) is visible while the Sync screen is on screen. It is not hidden by scroll — it sits in a non-scrolling header zone above the chip strip and the list body. — `006-multi-device-sync-spec.md §6.3`
  > **Verification note:** VISUAL — scroll the (future) list and confirm the header remains anchored.

### Functional Requirements — Scope Chips

- [ ] **AC-W5a-1-006** Four scope chips render in a horizontally scrollable chip row below the status header: "All", "Transferring", "Queued", "Conflicts". Their order matches the design-cache sub-header (`scope-chips` 1204:6736 variants). — design-cache §Row 1 chrome description, Row 2.3/2.4
  > **Verification note:** Unit-testable — assert all four chip labels exist in composition.

- [ ] **AC-W5a-1-007** Exactly one chip is selected at a time. On first open, "All" is selected by default. — design-cache §Row 2.3 (Conflicts selected), Row 2.4 (Recent selected)
  > **Verification note:** Unit-testable — assert initial selected chip = "All".

- [ ] **AC-W5a-1-008** Each chip renders a count badge. In this PR the counts are hard-coded to zero (0) because the Transferring, Queued, and Conflicts feeds ship in W5a-2/W5a-4. The "All" chip either shows no badge or shows "0". — `replan-2026-05-07.md §W5a` (sections empty in this PR)
  > **[AMBIGUOUS]** Design cache does not show a zero-count chip variant — it is unclear whether zero-count chips show "0" or suppress the badge entirely. Confirm with designer before implementation; until resolved, hide badge when count = 0.
  > **Verification note:** Unit-testable given a known count.

- [ ] **AC-W5a-1-009** Tapping a scope chip updates the selected state in `SyncState`; the selection persists across recompositions without jumping back to "All". — design-cache Row 2.3/2.4
  > **Verification note:** Unit-testable via state mutation assertions.

- [ ] **AC-W5a-1-010** When "Conflicts" chip is selected and the Conflicts section is empty (as it is in this PR), the empty-state for "no conflicts" renders — not a blank screen. — design-cache Row 3.3 ("No conflicts · All edits resolved.")
  > **Verification note:** Unit-testable — set selected chip = Conflicts, assert empty-state content description present.

### Functional Requirements — Empty States

- [ ] **AC-W5a-1-011** ("All synced" empty state) When `SyncRepository.status` is `SYNCED` and there are no active transfers, no queued items, and no conflicts, the screen body shows the "All synced" `empty-state` variant: centered illustration with green check-cloud, title "Everything is up to date", subtitle "Your files are synced across all your devices." — `006-multi-device-sync-spec.md §6.3` (completed state shown), design-cache Row 3.1 (phone E `1444:8483`). _(Copy corrected 2026-05-25 to match Figma after Phase 6 finding F3; design source-of-truth supersedes the original AC transcription "Everything's synced".)_
  > **Verification note:** VISUAL — compare against phone-E screenshot. Unit-testable for label strings.

- [ ] **AC-W5a-1-012** ("Nothing to sync yet" empty state) When the user has never had any sync activity (e.g., fresh account, no files uploaded), the screen body shows the "Nothing to sync yet" `empty-state` variant: neutral cloud illustration, title "No syncs yet". — design-cache Row 3.2
  > **[AMBIGUOUS]** The spec does not define a trigger condition for "No syncs yet" vs "All synced". Treat "No syncs yet" as the initial empty state before the first `SYNCED` emission; "All synced" as the state after at least one `SYNCED`. Confirm with product.
  > **Verification note:** VISUAL — compare against Row 3.2 frame.

- [ ] **AC-W5a-1-013** Neither empty state shows a blank white/dark area with no content — a reliability guarantee per CLAUDE.md §Reliability. — `CLAUDE.md §Reliability`, `014-reliability-spec.md §14.2`
  > **Verification note:** Unit-testable — assert composition is non-empty for all `SyncStatus` values.

### Cross-Cutting: Reliability

- [ ] **REL-W5a-001** The Sync screen never shows a blank body while `SyncRepository.status` is being observed — the initial `CONNECTING` state renders a non-blank header and a skeleton or empty-state body immediately. — `014-reliability-spec.md §14.2`, CLAUDE.md §Reliability, design-cache Row 1.2 (skeleton placeholder rows during Connecting)
  > **Verification note:** Unit-testable — collect from a `SyncRepository` stub that never emits; assert composition is non-blank.

- [ ] **REL-W5a-002** If `SyncRepository.status` emits `ERROR` after the screen is already visible, the error banner appears without any navigation or app restart — the screen degrades gracefully in-place. — `014-reliability-spec.md §14.3`
  > **Verification note:** Unit-testable — inject ERROR after SYNCED and assert banner present.

### Cross-Cutting: Security

- [ ] **SEC-W5a-001** The Sync screen does not directly read auth tokens, event payloads, or file-name data from `SyncRepository` in a way that would expose them to logs. The VM only reads `SyncStatus` (an enum) and calls `retry()`. — `015-security-spec.md §15.2`, `CLAUDE.md §Security`
  > **Verification note:** Code review — grep for any token/payload logging in `SyncViewModel` or `SyncScreen`.

### Cross-Cutting: Offline

- [ ] **OFF-W5a-001** When the device is offline (`SyncStatus.OFFLINE`), the Sync screen remains navigable and shows the offline banner — it does not crash or show an error dialog. — `008-offline-access-spec.md §8.3`, CLAUDE.md §Offline
  > **Verification note:** Unit-testable — emit OFFLINE from fake repository, assert screen renders without exception.

- [ ] **OFF-W5a-002** The offline banner is visually distinct from the Paused-Wi-Fi-only banner (different label text, both use the `inline-card` Error vs Warning variant respectively). They are never shown simultaneously. — `008-offline-access-spec.md §8.3`, design-cache Row 2.1 vs Row 2.2
  > **Verification note:** Unit-testable — assert mutually exclusive banner presence per status.

### Cross-Cutting: Performance

- [ ] **PERF-W5a-001** Collecting `SyncRepository.status` in `SyncViewModel` is done on the default coroutine dispatcher; the main thread is not blocked. The ViewModel uses `collectAsStateWithLifecycle()` in the composable (not `collectAsState()`). — CLAUDE.md §Performance, `013-performance-spec.md §13.2`
  > **Verification note:** Code review.

- [ ] **PERF-W5a-002** Recompositions triggered by `SyncStatus` changes are confined to the status-header zone; the chip row and empty-state body do not recompose unnecessarily when only the status changes. — CLAUDE.md §Performance
  > **Verification note:** Code review — check for unnecessary state reads in non-status-dependent composables.

### Cross-Cutting: Data Durability

No data durability criteria apply to the screen shell (no local writes in this PR).

---

## Platform-Specific Requirements

### Android

- [ ] **AND-W5a-001** The Sync screen composable is in `commonMain`; no Android-specific `actual` is needed for this PR. The existing `SyncRepository` Android actual (`KtorSyncRepository`) is consumed unchanged. — `replan-2026-05-07.md §W5a`
  > **Verification note:** `./gradlew :composeApp:assembleDebug` passes without platform-specific changes to the sync domain.

- [ ] **AND-W5a-002** On a compact-width Android device (portrait phone), the bottom nav bar renders correctly with "Sync" selected when on the Sync tab — the `SyncDot` on the Files tab continues to update from `SyncRepository.status` while the Sync tab is active. — `App.kt` (existing `filesSyncDot` wiring), `FoldioBottomBar.kt`
  > **Verification note:** VISUAL — navigate to Sync tab, simulate CONNECTING status, verify Files-tab dot activates.

### iOS

- [ ] **IOS-W5a-001** The Sync screen builds and runs on the iOS target without errors. The existing `KtorSyncRepository` iOS actual provides the `status` flow correctly. — CLAUDE.md §iOS Build Hygiene
  > **Verification note:** Xcode build succeeds; Sync tab is tappable in Simulator.

---

## Adaptive Layout Requirements

- [ ] **AC-W5a-1-014** On a compact-width device (phone portrait), the bottom navigation bar is shown with "Sync" as the selected tab. — design-cache Row 1 (all phones use BottomBar), `012-device-compatibility-spec.md §12.3`
  > **Verification note:** VISUAL.

- [ ] **AC-W5a-1-015** On a medium/expanded-width device (tablet, wide foldable, phone landscape), the navigation rail is shown with "Sync" selected; the Sync screen body fills the remaining horizontal space. — design-cache Row 4 (tablet Rail layout), `012-device-compatibility-spec.md §12.3`, `App.kt useRail` branch
  > **Verification note:** VISUAL — run on a tablet emulator and compare against design-cache Row 4.

---

## Edge Cases & Error Paths

- [ ] **ERR-W5a-001** When `SyncRepository.status` transitions rapidly (e.g., CONNECTING → SYNCED → OFFLINE within one second), the UI reflects only the latest emitted status with no visual flicker or stuck intermediate state. — `006-multi-device-sync-spec.md §6.3`
  > **Verification note:** Unit-testable — emit rapid sequence from a turbine/test-flow, assert final state.

- [ ] **ERR-W5a-002** If `SyncViewModel.onStart()` is called multiple times (e.g., due to back-stack re-entry), the status subscription is not duplicated — the VM guards collection with a `started` flag or uses `stateIn` so only one collector runs. — `feedback_vm_onstart_pattern`
  > **Verification note:** Unit-testable — call `onStart()` twice, assert `retry()` count on subsequent button tap is still 1.

- [ ] **ERR-W5a-003** Tapping the "Retry" button while `SyncStatus` is NOT `ERROR` is a no-op — the button is only visible when status = ERROR, so this is enforced by visibility not by guard logic. — `006-multi-device-sync-spec.md §6.3` (AC-006-105)
  > **Verification note:** Unit-testable — assert `FoldioSyncErrorBanner` is absent from composition when status ≠ ERROR.

- [ ] **ERR-W5a-004** Navigating away from the Sync tab and returning restores the correct status header state (the ViewModel is scoped to the nav back-stack entry, so it is recreated on return; it re-collects the latest status from the hot `SyncRepository.status` `StateFlow` immediately). — `SyncRepository.kt` (`status: StateFlow<SyncStatus>`)
  > **Verification note:** Unit-testable — recreate ViewModel with a pre-seeded `SyncRepository` stub status and assert initial state is correct.

---

## DS Component Pre-flight Checks

Before this PR merges, the following components flagged as `drift: yes` in the design-cache must be verified in Compose to cover the states used by W5a-1:

- [ ] **DS-W5a-001** `FoldioSyncStatusPill` covers all three branches needed by this PR: `CONNECTING`, `SYNCED`, and `PAUSED` (both `wifiOnly=false` and `wifiOnly=true`). — design-cache §Drift flags, `FoldioSyncStatusPill.kt` (already exists — verify strings are correct)
  > **Verification note:** `@PreviewTest` screenshots cover all three pill variants.

- [ ] **DS-W5a-002** `FoldioSyncErrorBanner` renders and the "Retry" `TextButton` has a non-empty `contentDescription` for accessibility. — `FoldioSyncErrorBanner.kt` (already exists — verify a11y)
  > **Verification note:** Code review of semantics block.

- [ ] **DS-W5a-003** The `inline-card` Warning variant (paused/Wi-Fi-only) and Error/Offline variant are implemented as a shared composable (e.g., `FoldioInlineCard`) or as separate banners consistent with Figma `813:293`. If not yet implemented, they must be introduced in this PR. — design-cache §Variable bindings, `inline-card` (813:293)
  > **[AMBIGUOUS]** The design cache references `inline-card` (813:293) for both Row 2.1 (Warning) and Row 2.2 (Error/Offline) but the existing codebase has `FoldioSyncErrorBanner` (ERROR-specific) and `FoldioSyncStatusPill` (PAUSED-specific pill) — neither matches the full-width `inline-card` Warning layout shown for the Wi-Fi-only paused state. Confirm whether the existing components satisfy the Row 2.1 design or whether a new `FoldioInlineCard` (Warning variant) must be introduced. Resolve before implementation.

- [ ] **DS-W5a-004** The `empty-state` component covers the `Success/Synced` variant (green check-cloud, Row 3.1) and the `Default` variant (neutral cloud, Row 3.2). Verify both variants exist in `empty-state` (813:324) before wiring. — design-cache §Drift flags
  > **Verification note:** VISUAL — @PreviewTest of both empty-state variants against design-cache Row 3.1 and Row 3.2 frames.

---

## Out-of-Scope Guards (do NOT implement in this PR)

The following items appeared during spec extraction and belong to later PRs. They must not be introduced here to keep the diff under ~400 lines:

| Item | Deferred to |
|---|---|
| Active transfers feed / per-item progress rows | W5a-2 |
| `ongoing-operations-pill` (footer pill) | W5a-2 |
| Failed-transfer list, "Retry all" / "Clear all" chips | W5a-3 |
| Recent activity section (last N SyncEvents) | W5a-3 |
| Conflicts section content, file rows with conflict badges | W5a-4 |
| Conflict-resolution dialog (`ResolveEditEdit` / `ResolveEditDelete`) | W5' |
| Pending conflicts count wired from `ConflictRepository` | W5a-4 |
| Transferring/Queued chip counts wired from `/operations` mirror | W5a-2 |
| Skeleton placeholder rows during Connecting (Row 1.2) | W5a-2 (or can be a static shimmer in this PR — decide at implementation) |
