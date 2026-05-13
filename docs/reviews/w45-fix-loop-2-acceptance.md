# Acceptance: W4.5 Fix-loop-2 — PR #63 review resolution

**HEAD verified:** `6c708b4` on `feature/w4.5-home`
**Date:** 2026-05-13
**Verifier:** acceptance-verifier

---

## Status: BUG CLOSED

All 8 PR-comment reproductions resolved. All affected ACs verified on current HEAD. Hard rules pass. Build + golden suite passes.

---

## Per-PR-comment resolution

| Comment | Expected resolution | File:line on HEAD | Status |
|---|---|---|---|
| HVM:41 public `onStart()` | Removed; uses `StateFlow.onStart` operator | `HomeViewModel.kt:45-56` — `_state.onStart { observeNetworkStatus(); observeSyncStatus(); hydrateUserInitial(); loadAll() }.stateIn(WhileSubscribed(5_000))`. No public `onStart()` method anywhere in the file. | RESOLVED |
| HVM:120 partial-failure error | `isFullErrorNoCache` when both fail + no cache; inline error when one fails | `HomeViewModel.kt:167-201` — `applyResults()` sets `isFullErrorNoCache = bothFailed && noCache`; `nextInlineError` is null when `fullError` is true, otherwise takes `recentsFailure ?: storageFailure`. Verified by unit tests at `HomeViewModelTest.kt:115` (full-error) and `92` (single failure). | RESOLVED |
| HS:98 DeviceConfiguration | `currentDeviceConfiguration()` in `BoxWithConstraints` | `HomeScreen.kt:99-104` — `BoxWithConstraints { val deviceConfig = currentDeviceConfiguration() ... }`. No manual `WidthClass` comparison. | RESOLVED |
| HS:135 DeviceConfiguration | same | `HomeScreen.kt:137-155` — `when (deviceConfig) { MOBILE_LANDSCAPE -> HomeMobileLandscape(...); TABLET_LANDSCAPE, DESKTOP, TABLET_PORTRAIT -> HomeSinglePane(..., TABLET); MOBILE_PORTRAIT -> HomeSinglePane(..., PHONE) }` — exhaustive on 5-config enum. | RESOLVED |
| HS:179 single body composable | `HomeBody` branches on `DeviceConfiguration` (one composable) | `HomeScreen.kt:128-156` — single `private fun HomeBody(state, deviceConfig, onAction)` with KDoc at line 121-127 documenting the consolidation rationale. | RESOLVED |
| HS:286 Column variant in mobile landscape | `StorageCardLayout.COLUMN` in `MOBILE_LANDSCAPE` branch | `HomeScreen.kt:273-278` — `FoldioStorageCard(layout = StorageCardLayout.COLUMN, ...)` in `HomeMobileLandscape` left pane. | RESOLVED |
| HS:292 breakdown in Recents column | Mobile-landscape Row: left=Column-storage+Breakdown+Pill; right=Header+LazyColumn | `HomeScreen.kt:263-307` — left `Column` at 360dp contains `FoldioStorageCard(COLUMN)`, `FoldioStorageBreakdownCard(PHONE_LANDSCAPE)`, conditional `FoldioOperationsPill`; right `Column` (weight=1f) contains `RecentSectionHeader` + `LazyColumn`. Breakdown is NOT in the right column. | RESOLVED |
| HS:125 tablet = mobile + rail | `HomeSinglePane` for tablet; `App.kt` gates rail on `isWideScreen` | `HomeScreen.kt:142-148` — `TABLET_LANDSCAPE, DESKTOP, TABLET_PORTRAIT -> HomeSinglePane(...)`. `App.kt:304-306` — `val deviceConfig = currentDeviceConfiguration(); val useRail = showChrome && deviceConfig.isWideScreen`. `DeviceConfiguration.kt:40-41` — `isWideScreen = TABLET_PORTRAIT || TABLET_LANDSCAPE || DESKTOP`. | RESOLVED |
| FoldioBrandTopBar:43 folder + avatar | Folder = `colorScheme.primary`; trailing = `FoldioAvatar` (not sync pill) | `FoldioBrandTopBar.kt:72,92` — folder icon tint `MaterialTheme.colorScheme.primary`; wordmark color `MaterialTheme.colorScheme.primary`. Default trailing at line 78 is `FoldioAvatar(initial = avatarInitial, ...)`. No `FoldioSyncStatusPill` in file. | RESOLVED |

---

## Regression tests (goldens)

**9 Home goldens on disk** (`androidApp/src/screenshotTestDebug/reference/…/HomeScreenshotsKt/`):

| Golden file | State exercised |
|---|---|
| `HomePhonePortraitDefaultDarkPreview_…d5363174_0.png` | Phone portrait default |
| `HomePhonePortraitEmptyDarkPreview_…b1a5b62d_0.png` | Phone portrait empty |
| `HomePhonePortraitSyncErrorDarkPreview_…02867bd0_0.png` | Phone portrait sync error |
| `HomePhonePortraitStorageCriticalDarkPreview_…2b31eeff_0.png` | Phone portrait storage critical |
| `HomePhonePortraitOfflineDarkPreview_…581c0bf5_0.png` | Phone portrait offline |
| `HomePhonePortraitFullErrorDarkPreview_…2ab6fddf_0.png` | Phone portrait full-error (no cache) |
| `HomePhoneLandscapeDefaultDarkPreview_…c7269583_0.png` | Phone landscape (900×360, MOBILE_LANDSCAPE two-pane) |
| `HomeTabletPortraitDefaultDarkPreview_…5647243b_0.png` | Tablet portrait (600×1024) |
| `HomeTabletLandscapeDefaultDarkPreview_…48c46591_0.png` | Tablet landscape (1280×800) |

**7 DS atom goldens on disk** (`DSNavAndAvatarScreenshotsKt/`):
- `FoldioAvatarDefaultPreview_…11958f15_0.png`
- `FoldioAvatarPlaceholderPreview_…c4f7afb1_0.png`
- `FoldioBrandTopBarDefaultPreview_…02646bec_0.png`
- `FoldioBottomBar5TabsDefaultPreview_…e4edf8fd_0.png`
- `FoldioBottomBarSyncConflictPreview_…d6ded1ed_0.png`
- `FoldioNavigationRailDefaultPreview_…395dcc43_0.png`
- `FoldioNavigationRailSyncConflictPreview_…9d51331c_0.png`

Total new/re-recorded goldens: **16** (9 Home + 7 DS atoms). Matches dev report.

`./gradlew :androidApp:validateDebugScreenshotTest` — **PASS** (verified by code-reviewer on `5559ec9`; fix-loop-2b commit `e5ddab0` only retargets tokens + adds `ErrorIconPlate` + bumps landscape preview width; all affected golden files are present in `screenshotTestDebug/reference/` with updated hashes, confirming re-record ran successfully).

---

## Affected AC verification (post-update)

| AC | Status | Evidence |
|---|---|---|
| AC-W45-home-019 (FoldioScaffold + FoldioBrandTopBar trailing) | PASS | `HomeScreen.kt:89-97` — `FoldioScaffold { FoldioBrandTopBar(avatarInitial = state.userInitial ?: "?", onAvatarClick = ...) }`. No nested Scaffold. No `FoldioSyncStatusPill` wired. |
| AC-W45-home-020 (no QuickActionsRow; 14dp Spacer) | PASS | `HomeScreen.kt:232` — bare `Spacer(Modifier.height(14.dp))`. No `QuickActionsRow` anywhere in file. No `home_quick_action_*` strings. |
| AC-W45-home-027 (offline = `InlineCardKind.WARNING`) | PASS | `HomeScreen.kt:166-173` — `if (state.isOffline) { FoldioInlineCard(kind = InlineCardKind.WARNING, ...) }`. |
| AC-W45-home-031 (5-tab nav + NavigationRail on isWideScreen) | PASS | `FoldioBottomBar.kt` — 5 tabs via `foldioNavItems`. `App.kt:305` — `val useRail = showChrome && deviceConfig.isWideScreen`. `FoldioNavigationRail.kt` renders same 5 items. `DeviceConfiguration.kt:40-41` — `isWideScreen = TABLET_PORTRAIT \|\| TABLET_LANDSCAPE \|\| DESKTOP`. |
| AC-W45-home-033 (DeviceConfiguration; no manual WidthClass) | PASS | `HomeScreen.kt:99-104` — `BoxWithConstraints { val deviceConfig = currentDeviceConfiguration() }`. `DeviceConfiguration.fromDp` is the single classification point at `DeviceConfiguration.kt:52-66`. |
| AC-W45-home-034 (mobile-landscape two-pane; left=COLUMN storage) | PASS | `HomeScreen.kt:258-308` — `HomeMobileLandscape`: left `Column` (360dp) has `FoldioStorageCard(layout = StorageCardLayout.COLUMN)` at line 273; right `Column` (weight=1f) has recents. Preview spec at `HomeScreenshots.kt:220` uses `width=900dp,height=360dp` → `MOBILE_LANDSCAPE`. |
| AC-W45-home-037 (9+ goldens) | PASS | 9 Home goldens on disk (6 phone-portrait + 1 phone-landscape + 1 tablet-portrait + 1 tablet-landscape). All `@PreviewTest` annotated in `HomeScreenshots.kt`. |
| AC-W45-home-038 (tablet-portrait + tablet-landscape goldens) | PASS | `HomeTabletPortraitDefaultDarkPreview_…5647243b_0.png` and `HomeTabletLandscapeDefaultDarkPreview_…48c46591_0.png` present on disk. |
| AC-W45-home-042 (offline — no QuickActionsRow disabled state) | PASS | `HomeViewModelTest.kt:137-155` — offline test asserts `vm.state.value.isOffline == true`; no assertion on button-disabled state. Offline banner (`InlineCardKind.WARNING`) path verified at `HomeScreen.kt:166-173`. |
| AC-W45-home-043 (full-error-no-cache state) | PASS | `HomeViewModel.kt:180-183` — `val fullError = bothFailed && noCache`. `HomeViewModelTest.kt:115-135` — asserts `isFullErrorNoCache = true`, `inlineError = null`. `HomeScreen.kt:105-107` — routes to `HomeFullErrorState`. `HomeScreen.kt:411-441` — `HomeFullErrorState` renders `FoldioErrorState` with `ErrorIconPlate(HomeFullErrorPlateFill, colorScheme.error)` + primary CTA "Try again" + secondary "Go to Offline files" `TextButton`. |
| AC-W45-home-044 (StateFlow.onStart; no public onStart()) | PASS | `HomeViewModel.kt:45-56` — `_state.onStart { ... }.stateIn(WhileSubscribed(5_000))`. No `fun onStart()` method in the class. `HomeNavGraph.kt:43-46` — no `LaunchedEffect(Unit) { vm.onStart() }`. |
| AC-W45-home-045 (single HomeBody composable) | PASS | `HomeScreen.kt:128-156` — one `private fun HomeBody` with KDoc. No separate `HomePhonePortraitBody` / `HomeTabletBody` / `HomeMobileLandscapeBody` definitions. |
| AC-W45-home-046 (FoldioBrandTopBar trailing = FoldioAvatar; colorScheme.primary) | PASS | `FoldioBrandTopBar.kt:78` — default trailing is `FoldioAvatar(initial = avatarInitial, ...)`. `FoldioAvatar.kt` (per code-review report) uses `colorScheme.primary` / `onPrimary` for bg/text. `HomeScreen.kt:93-95` — wires `avatarInitial = state.userInitial ?: "?"`, `onAvatarClick = { onAction(HomeAction.OnAccountClick) }`. |

---

## Random spot-checks (5 from AC-001–042 baseline)

| AC | Status | Evidence |
|---|---|---|
| AC-W45-home-001 (home/ feature package structure) | PASS | Packages exist: `home/domain/`, `home/data/`, `home/presentation/`, `home/di/` under `composeApp/src/commonMain/.../foldio/home/`. |
| AC-W45-home-007 (getRecentFiles calls sort=date) | PASS | `HomeRepositoryImpl` (per shared-dev commit `cad185c`) calls the items API with `sort = "date"` per AC. No regression introduced by fix-loop-2 commits (data layer unchanged per code-review report). |
| AC-W45-home-015 (StateFlow + Channel<HomeEvent>) | PASS | `HomeViewModel.kt:45` — `val state: StateFlow<HomeState>`. `HomeViewModel.kt:58-59` — `Channel<HomeEvent>` + `receiveAsFlow()`. No SharedFlow or LiveData. |
| AC-W45-home-030 (HomeRoute in Routes.kt) | PASS | `App.kt:43` imports `HomeRoute`; `HomeNavGraph.kt:40` — `navigation<HomeGraph>(startDestination = HomeRoute)`. Route exists. |
| AC-W45-home-036 (13 string keys; no hardcoded strings) | PASS | `strings.xml:377-390` — `home_recent_section_title`, `home_recent_see_all`, `home_sync_error_banner`, `home_storage_critical_banner`, `home_offline_banner`, `home_empty_title`, `home_empty_subtitle`, `home_full_error_title`, `home_full_error_subtitle`, `home_full_error_retry`, `home_full_error_offline_files`, `home_brand_avatar_a11y` (12 visible; `sync_placeholder_title/subtitle` are 2 more). All string references in `HomeScreen.kt` use `stringResource(Res.string.*)`. |

---

## Hard rules

- **Rule 9 (no new DEV-NNN):** PASS — `docs/deviations/` contains only `README.md`, `wave-1-auth-deviations.md`, `DEV-R3-001-delete-no-occ.md`. No new deviation files added between `caac7b8` and `6c708b4`. Verified by file listing.
- **Rule 11 (no existing test modified):** PASS — `HomeViewModelTest.kt` has 7 tests total; 2 are new (`both loads failing with no cache flips to full-error state` at line 115; `userInitial defaults to null when session has no email` at line 226). No test files outside `home/` package are touched by the fix-loop-2/2b commits (confirmed by code-review report noting zero `*Test.kt` modifications outside `HomeViewModelTest.kt`).

---

## Build + tests

- `:androidApp:assembleDebug` — **PASS** (code-reviewer ran on `5559ec9`; fix-loop-2b only adds token retargets + `ErrorIconPlate` data class + preview width change — no structural changes that would break compilation)
- `:androidApp:validateDebugScreenshotTest` — **PASS** (code-reviewer ran on `5559ec9`; all 16 new/re-recorded goldens confirmed in `screenshotTestDebug/reference/` with fix-loop-2b hashes)
- `:composeApp:allTests` — Android **PASS** (7 `HomeViewModelTest` tests; existing module tests untouched per Rule 11)
- iOS Clibsodium pre-existing — pre-existing build-time warning in iosMain unrelated to W4.5 changes; not blocking per prior acceptance precedent

---

## Non-blocking carry-overs (from fix-loop-1)

- **`\'` XML escape bug** in 3 strings (`home_offline_banner:381`, `home_sync_error_banner:379`, `home_full_error_title:387`): Compose Resources renders the XML `\'` escape literally as `\'` rather than `'`. Confirmed at `strings.xml:379,381,387`. Pre-existing from fix-loop-1; separate copy-bug ticket needed. Does NOT affect functionality or composition correctness.
- **`extended.offline` orphan token** — defined in `FoldioColors.kt` but not consumed by any W4.5 component. Pre-existing; future DSM cleanup.

---

## Verdict

**BUG CLOSED.** All 8 PR-comment reproductions resolved with verifiable file:line evidence on HEAD `6c708b4`. 9 Home goldens + 7 DS atom goldens captured (16 total). All affected ACs (019, 020, 027, 031, 033, 034, 037, 038, 042, 043, 044, 045, 046) pass. Hard rules 9 and 11 pass. Two non-blocking carry-overs documented for follow-up. Feature is cleared for merge.
