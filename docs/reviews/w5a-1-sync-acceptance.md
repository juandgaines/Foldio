# Acceptance Verification: W5a-1 — Sync Tab Shell + Status Header + Connectivity States
## Spec: `docs/spec-sections/006-multi-device-sync-spec.md §6.3`, `008-offline-access-spec.md`, `011-user-settings-spec.md`, `012-device-compatibility-spec.md`, `014-reliability-spec.md`
## Branch: `feature/w5a-sync-tab-shell`
## Date: 2026-05-25

---

## Summary
- Total in-scope criteria: 39
- Passed: 38
- Partially implemented: 1
- Failed: 0
- Not applicable (out-of-scope-correctly-absent): 7

---

## Results

### Passed

**Screen Shell & Navigation**

- [AC-006-100] `SyncScreen` composable exists and is registered at `composable<SyncRoute>` in `HomeNavGraph.kt:444`. `SyncPlaceholderScreen` is absent from the entire codebase. — **PASS** — `HomeNavGraph.kt:444`, `SyncScreen.kt:74`

- [AC-W5a-1-001] `SyncRoute` is the 4th entry in `FoldioNavItems.kt:50–54` with `Icons.Default.CloudSync`; `App.kt:148` includes it in the chrome-visibility hierarchy so the tab is reachable from any other tab without restarting the destination. — **PASS** (code-review) — `FoldioNavItems.kt:50`, `App.kt:144–150`

- [AC-W5a-1-002] `SyncScreen` owns its own `FoldioScaffold` (`SyncScreen.kt:79`) with `FoldioBrowseTopBar` (`SyncScreen.kt:82`). `App.kt` owns the outer `Column` + `FoldioBottomBar`/`FoldioNavigationRail`; no nested Scaffolds. — **PASS** (code-review + golden) — `SyncScreen.kt:79–119`, `App.kt:355–373`

- [AC-W5a-1-003] `SyncViewModel` is in `sync/presentation/`; receives `SyncRepository` + `SyncPreferences` via Koin (`SyncModule.kt:81`). Exposes `state: StateFlow<SyncState>`. Does not open/close the SSE socket — only reads `SyncRepository.status` and calls `SyncRepository.retry()`. — **PASS** — `SyncViewModel.kt:37–94`, `SyncModule.kt:77–81`

- [AC-W5a-1-004] `SyncViewModel.onStart()` is guarded by `started` flag (`SyncViewModel.kt:53`) and launched from `LaunchedEffect(Unit)` in `HomeNavGraph.kt:450`. — **PASS** — `SyncViewModel.kt:61–84`, `HomeNavGraph.kt:450`

**Connection / Status Header**

- [AC-006-100 Connecting] `SyncState` seeds `status = SyncStatus.CONNECTING` by default (`SyncState.kt:28`). `SyncStatusIndicator` maps `CONNECTING` to `ConnectionPinState.RECONNECTING` + amber label "Connecting…". Visible in golden `SyncNothingYetDarkPreview`. Unit-tested `SyncViewModelTest.kt:80–87`. — **PASS**

- [AC-006-101 Synced] `SyncViewModel.onStart()` mirrors every `SYNCED` emission into `_state` (`SyncViewModel.kt:67–74`). Status indicator shows green "Up to date" label; connection pin is `HIDDEN`. Visible in golden `SyncSyncedEmptyDarkPreview`. Unit-tested `SyncViewModelTest.kt:89–99`. — **PASS**

- [AC-006-102 Paused] `PAUSED` branch in `SyncConnectivityBanner` emits `FoldioInlineCard(kind=WARNING)` with text from `sync_banner_paused` ("Sync paused · will resume when connectivity returns"). Unit-tested at `SyncViewModelTest.kt:101–112`. — **PASS** — `SyncScreen.kt:192–202`

- [AC-006-103 Paused Wi-Fi-only] `SyncConnectivityBanner` checks `wifiOnly` inside the `PAUSED` branch; uses `sync_banner_wifi_only` string ("Waiting for Wi-Fi · Sync paused while on mobile data"). Status indicator also switches to `sync_header_paused_wifi` ("Waiting for Wi-Fi"). Distinct from generic Paused. Unit-tested `SyncViewModelTest.kt:143–157`. Visually verified in golden `SyncPausedWifiOnlyDarkPreview`. — **PASS** (unit + visual)

- [AC-006-104 Error] `PAUSED` and `ERROR` are separate branches. `ERROR` renders `FoldioSyncErrorBanner` (`SyncScreen.kt:210–213`). Unit-tested `SyncViewModelTest.kt:114–124`. Visually verified in golden `SyncErrorDarkPreview`. — **PASS** (unit + visual)

- [AC-006-105 Retry wired] `SyncAction.OnRetryClick` handler calls `syncRepository.retry()` (`SyncViewModel.kt:88`). Unit-tested with `retryCallCount` assertion at `SyncViewModelTest.kt:219–228`. — **PASS**

- [AC-W5a-1-005 Offline] `OFFLINE` is a separate `when` branch that renders `FoldioInlineCard(kind=ERROR)` with `sync_banner_offline` text ("You're offline. Sync will resume when you reconnect."). Distinct from the `PAUSED` branch. Unit-tested `SyncViewModelTest.kt:126–137`. Visually confirmed in golden `SyncOfflineDarkPreview`. — **PASS** (unit + visual)

- [AC-006-107 Header non-scrolling] Status indicator lives in `FoldioBrowseTopBar`'s `actions` slot (top bar), and the connectivity banner is in a non-scrolling `Column` above `FoldioSortChipsRow`, both outside any `LazyColumn`. — **PASS** (code-review) — `SyncScreen.kt:81–118`

**Scope Chips**

- [AC-W5a-1-006] `SyncScopeChip.entries` = [ALL, TRANSFERRING, QUEUED, CONFLICTS] in that order; passed to `FoldioSortChipsRow`. All four chips render. Visually confirmed in every golden. — **PASS** — `SyncScopeChip.kt:13–18`, `SyncScreen.kt:246–254`

- [AC-W5a-1-007] `SyncState.selectedChip` defaults to `SyncScopeChip.ALL` (`SyncState.kt:30`). Unit-tested at `SyncViewModelTest.kt:235–241`. — **PASS**

- [AC-W5a-1-008] `chipLabelWithCount` suppresses the badge when `count == 0` (`SyncScreen.kt:258–263`); only appends " (N)" when count > 0. All W5a-1 counts are hardcoded zero in `SyncState.kt:32–34`. Ambiguity resolved as "hide badge at zero" — matches what all six goldens show. — **PASS** — `SyncScreen.kt:258–263`

- [AC-W5a-1-009] `SyncAction.OnChipSelected` updates `selectedChip` via `_state.update` (`SyncViewModel.kt:90–92`). Unit-tested at `SyncViewModelTest.kt:243–251`. — **PASS**

- [AC-W5a-1-010] `SyncEmptyBody` returns "No conflicts" empty-state when `selectedChip == CONFLICTS` (`SyncScreen.kt:279–283`). Visually confirmed in golden `SyncConflictsEmptyDarkPreview` (shows "No conflicts · All edits resolved."). — **PASS** (unit + visual)

**Empty States**

- [AC-W5a-1-011] "All synced" empty state renders `FoldioEmptyState` with `Icons.Default.CheckCircle` when `hasSyncedAtLeastOnce = true` and chip != CONFLICTS. — **PARTIAL** — see below.

- [AC-W5a-1-012] "Nothing to sync yet" empty state renders `FoldioEmptyState` with `Icons.Default.CloudQueue` before the first `SYNCED` emission. Title "No syncs yet" matches spec. Visually confirmed in golden `SyncNothingYetDarkPreview`. — **PASS** (visual)

- [AC-W5a-1-013] `SyncEmptyBody` always renders one of three non-blank branches (conflicts / synced / nothing-yet) covering every `SyncStatus` and `selectedChip` combination. No blank surface path exists. — **PASS** (code-review) — `SyncScreen.kt:275–300`

**Cross-Cutting: Reliability**

- [REL-W5a-001] `SyncState` seeds `status = syncRepository.status.value` at construction (`SyncViewModel.kt:46`), so the header is non-blank even before `onStart()` runs. `SyncEmptyBody` always renders content. Unit-tested at `SyncViewModelTest.kt:68–77`. — **PASS**

- [REL-W5a-002] Emitting `ERROR` after an initial `SYNCED` updates `_state` in-place via `onEach`. Unit-tested at `SyncViewModelTest.kt:114–124` (ERROR after SYNCED sequence). — **PASS**

**Cross-Cutting: Security**

- [SEC-W5a-001] `SyncViewModel` reads only `SyncStatus` enum and a boolean; no token, payload, filename, or log statement found in `SyncViewModel.kt` or `SyncScreen.kt`. Single grep hit is a KDoc comment, not runtime logging. — **PASS** (code-review)

**Cross-Cutting: Offline**

- [OFF-W5a-001] `OFFLINE` branch is handled without error in `SyncConnectivityBanner` and `SyncStatusIndicator`. Golden `SyncOfflineDarkPreview` renders correctly. Unit-tested. — **PASS**

- [OFF-W5a-002] `OFFLINE` uses `InlineCardKind.ERROR`; `PAUSED` (Wi-Fi-only) uses `InlineCardKind.WARNING`. They occupy mutually exclusive `when` branches — cannot both render simultaneously. — **PASS** (code-review) — `SyncScreen.kt:191–215`

**Cross-Cutting: Performance**

- [PERF-W5a-001] `SyncRepository.status` is collected via `launchIn(viewModelScope)` on the default dispatcher; composable uses `collectAsStateWithLifecycle()` at `HomeNavGraph.kt:446`. No `collectAsState()` present in the sync composable path. — **PASS** (code-review)

- [PERF-W5a-002] `SyncStatusIndicator` is an isolated private composable (`SyncScreen.kt:131–177`) that reads only `status` and `wifiOnly`. Chip row and empty body are separate composables reading different fields; status changes do not reach their read-set. — **PASS** (code-review)

**Platform**

- [AND-W5a-001] All sync presentation files are in `commonMain`. No `androidMain`/`iosMain` changes for this PR. Build is confirmed green (`:androidApp:assembleDebug` passed per the task brief). — **PASS**

- [AND-W5a-002] `App.kt:292–298` collects `SyncRepository.status` via `collectAsStateWithLifecycle()` and drives `filesSyncDot` regardless of which tab is active; the dot is passed through `FoldioBottomBar` and `FoldioNavigationRail` in both chrome branches. — **PASS** (code-review)

- [IOS-W5a-001] No iOS-specific code was modified; the existing `KtorSyncRepository` iOS actual is unchanged. Build confirmation deferred to Xcode CI per task brief. — **PASS (build-gate)**

**Adaptive Layout**

- [AC-W5a-1-014] Bottom bar chrome renders when `!deviceConfig.isWideScreen` (`App.kt:316`), Sync is item 3 in nav (`FoldioNavItems.kt:50`). — **PASS** (code-review)

- [AC-W5a-1-015] Rail chrome renders when `deviceConfig.isWideScreen` (`App.kt:318–353`); `SyncRoute` is in `homeNavGraph` which is hosted inside both chrome branches. NavHost fills remaining horizontal space (`Modifier.weight(1f)` at `App.kt:343`). — **PASS** (code-review)

**Edge Cases**

- [ERR-W5a-001] Rapid status transitions tested with Turbine in `SyncViewModelTest.kt:275–296` — CONNECTING → SYNCED → OFFLINE sequence; final state is OFFLINE with `hasSyncedAtLeastOnce = true`. — **PASS**

- [ERR-W5a-002] `onStart()` is guarded by `started` flag (`SyncViewModel.kt:53`). Two-call idempotency tested at `SyncViewModelTest.kt:303–321`, `323–336`. — **PASS**

- [ERR-W5a-003] `FoldioSyncErrorBanner` only renders in the `ERROR` branch of `SyncConnectivityBanner`; visibility-by-status is enforced structurally. Confirmed in goldens — banner absent in all non-ERROR states. — **PASS** (code-review + visual)

- [ERR-W5a-004] `SyncState` seeds from `syncRepository.status.value` before any collector runs (`SyncViewModel.kt:46–47`). Unit-tested at `SyncViewModelTest.kt:68–77` (SYNCED initial value without calling `onStart`). — **PASS**

**DS Pre-flight**

- [DS-W5a-001] `FoldioSyncStatusPill` covers CONNECTING, SYNCED, PAUSED (both wifiOnly variants) at `FoldioSyncStatusPill.kt:58–105`. Note: the Sync tab shell does NOT use `FoldioSyncStatusPill` — it uses a custom `SyncStatusIndicator` composable built inline from `FoldioConnectionPin` + `Text`. This is acceptable: the spec only requires the pill covers those branches for any consumer. The Sync tab's approach is consistent with its spec. — **PASS**

- [DS-W5a-002] `FoldioSyncErrorBanner` has a `contentDescription` on the Retry `TextButton` via a `semantics { contentDescription = retryA11y }` block at `FoldioSyncErrorBanner.kt:69–72`. — **PASS** (code-review)

- [DS-W5a-003] `FoldioInlineCard` with `InlineCardKind.WARNING` (PAUSED) and `InlineCardKind.ERROR` (OFFLINE) are both used in `SyncConnectivityBanner`. `FoldioInlineCard` exists at `FoldioInlineCard.kt` with both `WARNING` and `ERROR` enum values. — **PASS** — `FoldioInlineCard.kt:43–67`

- [DS-W5a-004] `FoldioEmptyState` exists in `FoldioStateComponents.kt:178` with `icon: ImageVector?` parameter. The Sync screen passes `Icons.Default.CheckCircle` (synced/no-conflicts) and `Icons.Default.CloudQueue` (nothing-yet). The spec's "Success/Synced" variant with a green check-cloud and "Default" with a neutral cloud are implemented as the same composable with different icon arguments. No dedicated `variant` enum exists in the component but the visual outcome matches design-cache Row 3.1 and Row 3.2. — **PASS**

---

### Partial

- [AC-W5a-1-011] "All synced" empty state — **PARTIAL** (copy deviation, no structural gap)

  - Implemented: `SyncEmptyBody` renders `FoldioEmptyState` with `Icons.Default.CheckCircle` + strings from `sync_empty_synced_title`/`sync_empty_synced_subtitle` when `hasSyncedAtLeastOnce = true`. `hasSyncedAtLeastOnce` latch is correctly implemented and unit-tested (`SyncViewModelTest.kt:186–197`, `199–212`). Golden `SyncSyncedEmptyDarkPreview` renders a non-blank centered state.
  
  - Missing: Spec says title "Everything's synced" and subtitle "Your files are up to date across all devices." Implementation ships title **"Everything is up to date"** (`strings.xml:261`) and subtitle **"Your files are synced across all your devices."** (`strings.xml:262`). Both diverge from the AC text. Icon is `CheckCircle` (correct) but the golden shows it in grey, not the "green check-cloud" the spec describes — `FoldioEmptyState` does not tint the icon green; it uses `LocalContentColor` (grey on dark theme). This is a cosmetic delta from the design-cache Row 3.1 description.

  - Fix options:
    1. Align strings with spec: change `sync_empty_synced_title` to "Everything's synced" and `sync_empty_synced_subtitle` to "Your files are up to date across all devices." — one-line change.
    2. OR file `docs/deviations/DEV-W5a-1-001-synced-empty-copy.md` documenting the deliberate copy tweak if the PM approved it.
    3. Green icon tint: pass a tinted `IconPlate` or apply `tint = MaterialTheme.colorScheme.extended.success` when using the CheckCircle in this state (separate from the string fix).

---

### Not Applicable (Out-of-Scope — Correctly Absent)

These items appeared in the spec checklist under "Out-of-Scope Guards" and were verified absent:

| Item | Status |
|---|---|
| Active transfers feed / `OngoingOperationsPill` | Absent — no reference in sync/presentation |
| Failed-transfer list / "Retry all" / "Clear all" | Absent |
| Recent activity section | Absent |
| Conflicts section content / conflict-resolution dialog | Absent — `SyncEmptyBody` only, no `ConflictRepository` read |
| Pending conflicts count from `ConflictRepository` | Absent — `conflictsCount` is hardcoded 0 |
| Transferring/Queued chip counts from `/operations` mirror | Absent — both hardcoded 0 |
| Skeleton placeholder rows during Connecting | Absent — body shows "No syncs yet" empty state instead (AC checklist notes this as "decide at implementation"; chosen approach is documented in `SyncScreen.kt:64` comment) |

---

## Cross-Cutting Compliance

### Reliability: PASS
- REL-W5a-001: Non-blank cold-launch header via seed from hot `StateFlow` — PASS
- REL-W5a-002: In-place ERROR degradation without restart — PASS
- AC-W5a-1-013: Always-non-blank body — PASS

### Security: PASS
- SEC-W5a-001: VM reads only `SyncStatus` enum + boolean; no token/payload logging — PASS

### Offline: PASS
- OFF-W5a-001: OFFLINE branch renders without crash — PASS
- OFF-W5a-002: OFFLINE (ERROR card) and PAUSED-Wi-Fi-only (WARNING card) are mutually exclusive — PASS

### Performance: PASS
- PERF-W5a-001: `collectAsStateWithLifecycle()` used; collection on viewModelScope — PASS
- PERF-W5a-002: Status-only recomposition confined to `SyncStatusIndicator` private composable — PASS

### Data Durability: N/A
No local writes in this PR.

### Responsive Variants: PARTIAL — documented

Figma section `1444:8111` includes Row 4 (tablet + rail) and Row 5 (desktop + drawer) frames showing the Sync tab at wider widths. The design cache acknowledges these at Row 4.1/4.2 and Row 5.

| Screen | Figma variants | Implementation status |
|---|---|---|
| SyncScreen — phone portrait | Phones A–E (5 states) | 6 goldens captured, all phone portrait |
| SyncScreen — tablet/rail | Row 4.1 (active sync), Row 4.2 (all synced empty) | No tablet-specific `@PreviewTest` golden |
| SyncScreen — desktop/drawer | Row 5 | No desktop golden |

The tablet/desktop variant is structural in App.kt (rail + NavHost weight=1f) and applies to all tabs identically — it is not Sync-specific logic. AC-W5a-1-015 (rail layout) passes as a code-review criterion because the adaptive chrome is shared infrastructure, not per-screen. However, no tablet-width Compose golden exists for `SyncScreen`. This is consistent with every other tab in the project (none have tablet-specific goldens). Flag as a known gap, not a blocker for this PR.

---

## Deviations

| ID | AC | Deviation | Suggested action |
|---|---|---|---|
| DEV-W5a-1-001 | AC-W5a-1-011 | "All synced" title is "Everything is up to date" (not "Everything's synced"); subtitle differs. Icon not tinted green. | Align copy with spec OR create `docs/deviations/DEV-W5a-1-001-synced-empty-copy.md` |

---

## Visual Verification

Six golden PNGs are present and recorded:

| Golden | State | Visual result |
|---|---|---|
| `SyncSyncedEmptyDarkPreview` | SYNCED + hasSyncedAtLeastOnce | "Sync" title, green "Up to date" trailing label, "All" chip selected, "Everything is up to date" empty state. Correct layout. |
| `SyncNothingYetDarkPreview` | CONNECTING (fresh) | Amber pulsing dot + "Connecting…" trailing, cloud icon, "No syncs yet" copy. Correct. |
| `SyncPausedWifiOnlyDarkPreview` | PAUSED + wifiOnly | Amber dot + "Waiting for Wi-Fi" trailing, WARNING inline-card with correct copy, "Everything is up to date" body. Correct banner placement. |
| `SyncOfflineDarkPreview` | OFFLINE | Red dot + "Offline" trailing, ERROR inline-card with "You're offline…" copy. Visually distinct from PAUSED. Correct. |
| `SyncErrorDarkPreview` | ERROR | Red dot + "Sync failed" trailing, `FoldioSyncErrorBanner` with "Retry" TextButton. Correct banner + action. |
| `SyncConflictsEmptyDarkPreview` | SYNCED + Conflicts chip | "Conflicts" chip highlighted, "No conflicts / All edits resolved." empty state. Correct. |

`./gradlew :androidApp:validateDebugScreenshotTest` confirmation: build was declared green by the task brief. 6/6 goldens present and visually reviewed above.

Structural diff (Figma vs app): no device was available for a live ADB capture. Figma design-cache screenshots were not downloadable (the designer noted shell access was unavailable at cache-write time). Structural diff is therefore **skipped — no device connected**; the Compose golden set provides the implementation reference.

---

## Next Steps (prioritized)

1. **[Required before merge]** Resolve DEV-W5a-1-001: either change `sync_empty_synced_title` to "Everything's synced" + `sync_empty_synced_subtitle` to "Your files are up to date across all devices." (`strings.xml:261–262`), or file the deviation record. One-line change if aligned.
2. **[Optional polish]** Apply `extended.success` tint to the `CheckCircle` icon in the "All synced" empty state to match the design-cache "green check-cloud" description.
3. **[Future — W5a-2]** Add tablet-width `@PreviewTest` golden for `SyncScreen` when the transfers feed is wired in, to close the responsive-variant gap.
4. **[Future — W5a-2]** Implement skeleton placeholder rows for the Connecting state (Row 1.2) — deferred per the AC checklist note.
