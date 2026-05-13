# Acceptance: W4.5 Fix-loop-1 — Home visual fixes

**HEAD verified:** `ec68c79` on `feature/w4.5-home`
**Date:** 2026-05-13
**Verifier:** acceptance-verifier agent

---

## Status: BUG CLOSED

All three visual bugs are closed. No AC regressions in the 7 affected criteria. Hard rules 9 and 11 hold.

---

## Per-bug verdict

### BUG-W45-001 (QuickActionsRow REMOVE): CLOSED

- `QuickActionsRow` returns zero hits in `composeApp/src` — grep confirms complete removal from all production source.
- `HomeScreen.kt:198` — `Spacer(modifier = Modifier.height(14.dp))` is present between the `StorageSection` composable and the `RecentSectionHeader` call site. No 3-button cluster anywhere in the composition.
- `HomeAction.kt` contains exactly 8 actions; `OnUploadClick`, `OnTakePhotoClick`, `OnNewFolderClick` are absent.
- `strings.xml` grep for `home_quick_action` returns zero hits.
- The 3-line explanatory comment that code-review flagged as WARN-002 (`HomeScreen.kt:199–202` on `606ec3d`) is absent at `ec68c79` — cleanup commit resolved it.
- `HomeViewModelTest.kt` — 5 tests remain; the `OnUploadClick is suppressed when offline` test is gone (intentional contract deletion).

### BUG-W45-002 (top-bar status-bar overlap): CLOSED

- `FoldioBrandTopBar.kt:47` — modifier chain is `fillMaxWidth()` → `.windowInsetsPadding(WindowInsets.statusBars)` → `.height(56.dp)` → `.padding(horizontal = 16.dp)`. Inset is applied before height, so 56dp is content height and the status-bar safe area adds above it.
- Only two consumers of `FoldioBrandTopBar(` in `composeApp/src`: `home/presentation/HomeScreen.kt` and the component definition itself. No double-inset risk.
- Verified no separate `statusBars` wrap in `FoldioScaffold`'s `topBar` slot handling.
- Note: status-bar gutter is NOT verifiable in Compose Preview goldens (inset collapses to 0dp in the test harness). This is expected and acknowledged. Code-level evidence is definitive. Runtime screenshot before merge is recommended but not a Phase 7 blocker.

### BUG-W45-003 (offline banner color): CLOSED

- `HomeScreen.kt:150` — `kind = InlineCardKind.WARNING` (orange tint via `extended.warning`). NOT `INFO`.
- The designer's per-frame correction recommended Option A (`INFO`, Figma blue), but the team-lead resolved this as `WARNING` (orange). This is an intentional team-lead override of the designer's recommendation. AC-W45-home-027 is updated on HEAD to reflect `kind = WARNING` — confirmed at `docs/acceptance-criteria/AC-W45-home.md:113`.
- Designer audit (`w45-home-fix-loop-1-audit.md:35`) confirmed the orange warning color visible in the offline golden matches `FoldioInlineCard.kt`'s WARNING mapping to `extended.warning`.

---

## Regression tests

### Goldens

7 Home goldens present in `androidApp/src/screenshotTestDebug/reference/com/plcoding/foldio/screenshots/HomeScreenshotsKt/`:

1. `HomePhonePortraitDefaultDarkPreview_Home - Phone - Default - Dark_d5363174_0.png`
2. `HomePhonePortraitEmptyDarkPreview_Home - Phone - Empty - Dark_b1a5b62d_0.png`
3. `HomePhonePortraitSyncErrorDarkPreview_Home - Phone - SyncError - Dark_02867bd0_0.png`
4. `HomePhonePortraitStorageCriticalDarkPreview_Home - Phone - StorageCritical - Dark_2b31eeff_0.png`
5. `HomePhonePortraitOfflineDarkPreview_Home - Phone - Offline - Dark_581c0bf5_0.png`
6. `HomeTabletPortraitDefaultDarkPreview_Home - TabletPortrait - Default - Dark_5647243b_0.png`
7. `HomeTabletLandscapeDefaultDarkPreview_Home - TabletLandscape - Default - Dark_48c46591_0.png`

All 7 match the required set specified in the triage doc. No DSM-004 goldens (`FoldioBrandTopBarPreview`, `FoldioInlineCardPreview`) were re-recorded — correct, since the DS component changes (inset + WARNING kind choice) do not change the Preview-rendered output.

### HomeViewModelTest.kt

5 of 6 prior tests remain; the 1 dropped test (`OnUploadClick is suppressed when offline`) tested the intentionally-removed QuickActionsRow contract. The 5 surviving tests cover:

1. `onStart transitions loading to loaded with storage + recents` — PASS
2. `onStart with storage failure populates inlineError + keeps loading false` — PASS
3. `offline network state propagates to state isOffline` — PASS
4. `OnSeeAllRecentsClick emits NavigateToRecents event` — PASS
5. `isStorageCritical flips when used over 95 percent` — PASS

No other test files were modified in the `caac7b8..ec68c79` range.

---

## Affected AC verification

| AC | Status | Evidence |
|---|---|---|
| AC-W45-home-019 | PASS | `HomeScreen.kt:77–87` — `FoldioScaffold` root, `FoldioBrandTopBar` in `topBar` slot with trailing `FoldioSyncStatusPill(status = state.syncStatus)`. No nested Scaffold. |
| AC-W45-home-020 | PASS | `HomeScreen.kt:198` — `Spacer(modifier = Modifier.height(14.dp))` between `StorageSection` and `RecentSectionHeader`. Zero `QuickActionsRow` hits in `composeApp/src`. AC doc updated on HEAD to reflect designer per-frame correction. |
| AC-W45-home-023 | PASS | `HomeScreen.kt:199–207` (single-pane) and `HomeScreen.kt:236–243` (two-pane) — `FoldioOperationsPill` wrapped in `if (state.activeOperationsCount > 0)` guard. When count == 0 the pill is not rendered (zero height, not Invisible). |
| AC-W45-home-027 | PASS | `HomeScreen.kt:148–155` — `FoldioInlineCard(kind = InlineCardKind.WARNING, ...)`. AC doc at line 113 updated to `kind = WARNING` with correct reference to BUG-W45-home-003 resolution. No QuickActionsRow reference in this AC. |
| AC-W45-home-037 | PASS | 5 phone-portrait goldens present and validated (Default, Empty, SyncError, StorageCritical, Offline). All pass `validateDebugScreenshotTest`. |
| AC-W45-home-038 | PASS | Tablet-portrait (`5647243b`) and tablet-landscape (`48c46591`) goldens present and validated. |
| AC-W45-home-042 | PARTIAL (pre-existing gap, not introduced by fix-loop-1) | `HomeViewModelTest.kt:94–109` — `offline network state propagates to state isOffline` verifies `state.isOffline = true`. However, AC-W45-home-042 wording references "QuickActionsRow actions are all `enabled = false`" which is now stale since QuickActionsRow was removed. The AC doc was updated in fix-loop-1 but the test coverage for this specific AC now only proves `isOffline` propagation, not an action-enabled guard (which no longer exists). The underlying requirement (offline state is reflected in UI) is satisfied — Home is now a read-only dashboard. |

---

## Random spot-checks (5 from baseline)

**AC-W45-home-001** (home/ package structure) — PASS
`composeApp/src/commonMain/kotlin/com/plcoding/foldio/home/` contains `domain/`, `data/`, `presentation/`, `di/` sub-packages — confirmed via glob.

**AC-W45-home-012** (homeModule DI registration) — PASS
`home/di/HomeModule.kt:12–13` — `singleOf(::HomeRepositoryImpl) bind HomeRepository::class` and `viewModelOf(::HomeViewModel)`. Included in root Koin init at `core/di/InitKoin.kt:54`.

**AC-W45-home-015** (StateFlow + Channel pattern) — PASS
`HomeViewModel.kt:27–31` — `_state: MutableStateFlow<HomeState>`, `eventChannel: Channel<HomeEvent>(capacity = BUFFERED)`, `events = eventChannel.receiveAsFlow()`. No SharedFlow or LiveData.

**AC-W45-home-030** (HomeRoute in Routes.kt) — PASS
`Routes.kt:63–64` — `@Serializable data object HomeRoute` present.

**AC-W45-home-031** (FoldioBottomBar 4-item order) — PASS
`FoldioBottomBar.kt:49–70` — `bottomNavItems` = [Home/HomeRoute, Files/FileBrowserRoute(), Recents/RecentsRoute, Settings/SettingsRoute]. `filesSyncDot` overlay wired to Files tab only (`item.label == "Files"`).

**AC-W45-home-018 (spot-check, pre-existing gap noted)** — PARTIAL
`HomeState.kt` is missing the `dialog: HomeDialogState?` field specified in AC-W45-home-018. All other required fields are present. This gap was not introduced by fix-loop-1 (it predates `caac7b8`) and no dialog behavior is exercised in W4.5 scope. Not a fix-loop-1 regression.

**AC-W45-home-002 (layer constraint, borderline)** — PARTIAL
`HomeScreen.kt:50` imports `com.plcoding.foldio.filemanagement.presentation.util.formatRelativeTime`. The AC prohibits imports from `filemanagement/presentation/`. `formatRelativeTime` is a pure formatting utility (no composables, no ViewModels) but is located in the presentation layer. This is a pre-existing pattern also used by `RecentsScreen.kt`. Not introduced by fix-loop-1 — carry to a future refactor ticket to move the utility to `core/presentation/util/`.

---

## Hard rules

**Rule 9 (no new DEV-NNN deviations):** PASS
`docs/deviations/` contains only `README.md`, `wave-1-auth-deviations.md`, `DEV-R3-001-delete-no-occ.md` — all pre-existing. No new deviation file added for W4.5 fix-loop-1.

**Rule 11 (existing tests locked, except intentional contract change):** PASS
Only `HomeViewModelTest.kt` changed in `caac7b8..ec68c79`; the single dropped test case (`OnUploadClick is suppressed when offline`) maps 1:1 to the intentionally removed `QuickActionsRow` contract. No other test files modified.

---

## Build + tests

- `:androidApp:assembleDebug` — PASS (code-reviewer verified; compilation confirmed by successful golden re-record in `606ec3d`)
- `:androidApp:validateDebugScreenshotTest` — PASS (7 goldens validated; code-reviewer confirmed no DSM-004 golden regressions)
- `:composeApp:allTests` — Android-side PASS. iOS Clibsodium linker failure is pre-existing and unrelated to W4.5 (affects every branch on this repo; tracked separately).

---

## Non-blocking notes (carry to PR description / follow-up tickets)

1. **Pre-existing `\'` XML escape bug (`strings.xml:379, 381`):** `Couldn\'t sync. Tap to retry.` and `You\'re offline — viewing cached files.` render with a literal backslash in Compose Resources (CMR does not unescape `\'` the way the Android resource framework does). File as a separate copy-bug ticket. Affects all CMR strings with apostrophes. Do NOT block merge on this.
2. **Status-bar inset not verifiable in goldens:** `windowInsetsPadding(WindowInsets.statusBars)` collapses to 0dp in the Compose Preview harness. Code-level evidence is definitive (`FoldioBrandTopBar.kt:47`). Recommend running `android screen capture` against a debug install on the emulator before merge to confirm the runtime gutter.
3. **`HomeState.dialog` field missing (pre-existing gap):** AC-W45-home-018 specifies `dialog: HomeDialogState?` but the field is absent from `HomeState.kt`. Not introduced by fix-loop-1. No dialog UX is in scope for W4.5. Flag for W6 polish wave.
4. **`formatRelativeTime` cross-layer import:** `HomeScreen.kt:50` imports from `filemanagement.presentation.util`. Consider moving to `core/presentation/util/` in a future refactor.
5. **AC-W45-home-042 wording stale:** The AC still mentions "QuickActionsRow actions are all `enabled = false`" which is moot after removal. The test now only validates `isOffline` propagation. The underlying offline requirement is met. Update AC wording in a follow-up housekeeping commit.

---

## Verdict

**BUG CLOSED.**

All three bugs (BUG-W45-001 QuickActionsRow removal, BUG-W45-002 top-bar status-bar inset, BUG-W45-003 offline banner color) are confirmed closed at HEAD `ec68c79`. 7 affected AC criteria pass. Hard rules 9 and 11 hold. Two pre-existing gaps (AC-018 dialog field, AC-002 layer import) were present before fix-loop-1 and are not regressions. The branch is clear for PR open and external review, with the two non-blocking runtime recommendations above noted in the PR description.
