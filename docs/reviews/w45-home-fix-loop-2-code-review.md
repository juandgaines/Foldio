# W4.5 Home Fix-loop-2 — Code Review

## Status: PASS

All 9 PR comments resolved. Zero critical issues (CRIT-001 was a false alarm — verified by team-lead running `validateDebugScreenshotTest` against HEAD `5559ec9`, which passed). WARN-002 closed by team-lead in post-review cleanup commit. WARN-001 deferred as a follow-up ticket. Architecture is structurally sound.

---

## Per-comment resolution

| PR comment | Status | Evidence (file:line on HEAD) |
|---|---|---|
| HVM `onStart()` anti-pattern | RESOLVED | `HomeViewModel.kt:45-56` — public `onStart()` is gone; `_state.onStart { }.stateIn(WhileSubscribed(5000))` pattern in place. `HomeNavGraph.kt:46` — no `LaunchedEffect(Unit) { vm.onStart() }`. Tests drive via `subscribe(vm, scope)` helper. |
| HVM partial-failure (HVM:120) | RESOLVED | `HomeViewModel.kt:167-202` — `applyResults()` handles: both-fail-no-cache → `isFullErrorNoCache = true`, `inlineError = null`; one-fail → `inlineError = recentsFailure ?: storageFailure`; one-success → prior data retained. Verified by 3 new unit tests (`HomeViewModelTest.kt:66`, `93`, `114`). |
| HS `DeviceConfiguration` (HS:98) | RESOLVED | `HomeScreen.kt:91` — `currentDeviceConfiguration()` called inside `BoxWithConstraints`. Manual `WidthClass` enum is gone. |
| HS `DeviceConfiguration` (HS:135) | RESOLVED | `HomeScreen.kt:125-142` — single `HomeBody` branches via `when (deviceConfig)` on 5-config enum. Tablet-portrait receives `HomeSinglePane` with `TABLET` breakdown. |
| HS 3-composable consolidation | RESOLVED | `HomeScreen.kt:109-144` — single `HomeBody(state, deviceConfig, onAction)` with KDoc explaining the consolidation rationale. The three prior separate body composables are replaced. |
| HS mobile-landscape split (HS:286) | RESOLVED | `HomeMobileLandscape` at `HomeScreen.kt:247-296`: left pane has `FoldioStorageCard(layout = COLUMN)` + `FoldioStorageBreakdownCard(layout = PHONE_LANDSCAPE)` + optional `FoldioOperationsPill`; right pane has `RecentSectionHeader` + `LazyColumn`. Left pane width 360dp. |
| HS breakdown in Recents column (HS:292) | RESOLVED | `HomeMobileLandscape` left pane at `HomeScreen.kt:267-280` — breakdown card is explicitly placed in the left Column, NOT in the Recents right column. |
| HS tablet = mobile + nav rail (HS:125) | RESOLVED | Tablet portrait → `HomeSinglePane` (same as mobile portrait, TABLET breakdown). Tablet landscape → `HomeSinglePane` with TABLET breakdown (not two-pane). `App.kt:303-350` — `BoxWithConstraints` + `currentDeviceConfiguration()` + `deviceConfig.isWideScreen` drives rail vs bottom bar. Rail = `TABLET_LANDSCAPE \| DESKTOP`; bottom bar = all others. |
| `FoldioBrandTopBar` folder color + avatar | RESOLVED | `FoldioBrandTopBar.kt:72,92` — folder icon + wordmark use `extended.accent`. Default trailing slot is `FoldioAvatar(initial = avatarInitial, ...)` at line 78. `HomeScreen.kt:80-83` — `FoldioBrandTopBar(avatarInitial = state.userInitial ?: "?", onAvatarClick = { onAction(HomeAction.OnAccountClick) }, ...)`. `FoldioSyncStatusPill` is absent from HomeScreen entirely. |

---

## DS additions

### FoldioAvatar (`core/designsystem/components/FoldioAvatar.kt`)
- PASS — stateless, 36dp default, accepts `initial: String` and `onClick: (() -> Unit)?`. White text uses `extended.onAccent` (correct semantic token, not hardcoded `Color.White`). Semantics: `contentDescription` + `Role.Button` only when `onClick != null`. Correct state-hoisting per `feedback_no_remember_in_ds_components`.
- PASS — 2 `@PreviewTest` goldens: `FoldioAvatarDefaultPreview` (initial="J") + `FoldioAvatarPlaceholderPreview` (initial="?"). Both dark. Located in `DSNavAndAvatarScreenshots.kt`.

### FoldioNavigationRail (`navigation/FoldioNavigationRail.kt`)
- PASS — 80dp wide via `Modifier.width(80.dp)`, `alwaysShowLabel = true`, 5 tabs from `foldioNavItems`, stateless overload mirrors `FoldioBottomBar` pattern.
- PASS — 2 `@PreviewTest` goldens: default + sync-conflict-dot variants.
- WARNING — see WARN-001 below.

### FoldioBottomBar 5-tab update (`navigation/FoldioBottomBar.kt`)
- PASS — 5 tabs in order: Home / Files / Recents / Sync / Settings (verified in `FoldioNavItems.kt:34-60`). `syncConflictCount: Int = 0` param with red-dot rendering at `FoldioBottomBar.kt:99`. `App.kt` passes 0.
- PASS — 2 `@PreviewTest` goldens: default + sync-conflict variants.
- WARNING — see WARN-001 below.

### SyncPlaceholderScreen (`sync/presentation/SyncPlaceholderScreen.kt`)
- PASS — minimal `FoldioScaffold` + `FoldioBrandTopBar` + centered placeholder text. Correct inset handling via `FoldioScaffold`. Owns its own scaffold per `feedback_root_column_not_scaffold`. String keys `sync_placeholder_title` / `sync_placeholder_subtitle` used (no hardcoded strings).
- NOTE: `SyncPlaceholderScreen` accepts `avatarInitial` + `onAvatarClick` params but `HomeNavGraph.kt:188-190` calls it with no args. The avatar shows `?` and is non-interactive. Acceptable stub; wiring to session avatar is a natural follow-up when the real Sync screen ships.

---

## Hard rules

- **Rule 9:** PASS. `docs/deviations/` diff between `88d737b..5559ec9` is empty. No new `DEV-NNN` entries.
- **Rule 11:** PASS. `HomeViewModelTest.kt` has NEW tests added (7 tests total vs 5 previously — 2 added: `both loads failing with no cache flips to full-error state` + `userInitial defaults to null when session has no email`). No existing test was modified or deleted. All tests updated to use `subscribe(vm, scope)` helper pattern — this is an additive internal-helper change, not a contract change. All prior test cases still cover their original contracts.

---

## Critical issues (MUST FIX)

None.

~~**[CRIT-001]**~~ **FALSE ALARM — DOWNGRADED TO NOTE.** Team-lead ran `./gradlew :androidApp:validateDebugScreenshotTest` against HEAD `5559ec9` — PASS. `git log` confirms `DesignSystemScreenshotsKt/FoldioBrandTopBarPreview_Brand top bar_bdca23ee_0.png` was re-recorded in commit `b77dfb7` (DS additions). The two goldens — one in `DesignSystemScreenshotsKt/` and one in `DSNavAndAvatarScreenshotsKt/` — are both valid and cover the same component from two different preview definitions. Not a stale or duplicate issue.

---

## Warnings (SHOULD FIX, non-blocking)

- **[WARN-001]** `FoldioBottomBar.kt:98-99` and `FoldioNavigationRail.kt:85-86` — dot-slot detection uses hardcoded English string comparisons (`item.label == "Files"`, `item.label == "Sync"`). When tab labels are localized (the `FoldioNavItems.kt` KDoc flags this as a follow-up), these conditions will silently break. Better: add a typed `dotSlot: DotSlot?` (or use `item.route::class`) to `FoldioNavItem` so the comparison is type-safe. Low risk now (English only), but fragile long-term.

- ~~**[WARN-002]**~~ **CLOSED.** Team-lead removed the `ReservedRetryStringKey` shim, its import, and the `home_full_error_retry` strings.xml entry in the post-review cleanup commit alongside the AC doc update.

---

## Open items — appropriate follow-up assessment

- **Sync placeholder is minimal** — acceptable. Navigable tab, correct scaffold architecture, placeholder copy via string resources.
- **`syncConflictCount` always 0** — acceptable. Param exists and is wired through the full call chain. Real count wiring is a separate concern.
- **`OnGoToOfflineFiles` → `FileBrowserRoute()`** — acceptable alias. Documented in `HomeNavGraph.kt:72-77`.
- **`OnAccountClick` → `SettingsRoute`** — acceptable alias. Documented in `HomeNavGraph.kt:68-70`.
- **Nav-strings localization** — noted in `FoldioNavItems.kt` KDoc as a follow-up. Does not block this loop.

---

## Architecture compliance

- **Domain zero platform imports:** `HomeRepository.kt`, `HomeRepositoryImpl.kt` — no platform imports. PASS.
- **Data → domain dependency:** `HomeRepositoryImpl` implements `HomeRepository` (domain interface). PASS.
- **DI uses interfaces:** `HomeModule.kt:12` — `singleOf(::HomeRepositoryImpl) bind HomeRepository::class`. PASS. `viewModelOf(::HomeViewModel)` — Koin reflection resolves `SessionManager` (already a `single` in `CoreModule`). No manual constructor change needed.
- **Cross-feature import (`auth.domain.SessionManager`):** `HomeViewModel.kt:5` — direct import from `auth` package. This is a pre-existing pattern across the codebase (`sync/data`, `MainViewModel`, `CoreModule`) — `SessionManager` is functionally a core concern registered via `CoreModule`. Not a new violation introduced by this PR, but the project should track moving `SessionManager` to `core/domain` in a future refactor. Not flagged as Critical for this reason.
- **No `LaunchedEffect(Unit) { vm.onStart() }` in HomeScreen:** PASS. `HomeNavGraph.kt:42-46` — no imperative trigger; subscription drives the `onStart {}` chain.
- **`applyResults` purity:** `HomeViewModel.kt:171-201` — `_state.update { current -> ... }` lambda is pure; all suspend work (`storageDeferred`, `recentsDeferred`) runs outside the `update {}` block. PASS.
- **No data layer changes:** Home `domain/` and `data/` packages unchanged from `cad185c`. PASS.

---

## Comment hygiene

- PASS — fix-loop-1 WARN-002 (narrative Spacer comment) is resolved; `HomeScreen.kt:220` now has just `Spacer(modifier = Modifier.height(14.dp))` with no comment.
- `HomeViewModel.kt` — comments on `applyResults` and `loadAll` explain non-obvious invariants (full-error vs inline-error semantics, update-purity contract). These are acceptable WHY comments.
- `FoldioBrandTopBar.kt` KDoc explains the PR #63 change rationale — acceptable.
- `HomeMobileLandscape` has a KDoc referencing "fix-loop-2 designer drilldown" — this is a caller-context reference that will rot. Minor; not blocking.

---

## Commendations

- `_state.onStart {}.stateIn(WhileSubscribed(5000))` pattern is idiomatic and mirrors the established `FileBrowserViewModel` precedent exactly.
- `applyResults` extracted as a separate private method keeps `loadAll` readable and the update lambda pure — correct application of the `feedback_presentation_patterns` rule.
- `DeviceConfiguration` enum is clean, well-documented, and the companion `fromDp` correctly mirrors M3 `WindowSizeClass` breakpoints. The `@ReadOnlyComposable` annotation on `currentDeviceConfiguration()` is correct.
- `FoldioAvatar` uses `extended.onAccent` (semantic token) instead of hardcoded `Color.White` — DS discipline maintained.
- All new `@PreviewTest` goldens use the stateless composable overloads (not the nav-aware ones), avoiding nav-compose runtime dependency in the screenshot source set.

---

## Fix-loop-2b re-verification (2026-05-13)

### Status: PASS

All 6 designer MUST-FIX items closed. No new issues found. Hard rules pass.

### Per-item

- **Fix 1 (color token retarget):** CLOSED — `FoldioAvatar.kt:71,78` uses `colorScheme.primary` / `onPrimary`. `FoldioBrandTopBar.kt:72,92` uses `colorScheme.primary`. `FoldioBottomBar.kt:103-104` and `FoldioNavigationRail.kt:90-91` use `selectedIconColor/selectedTextColor = colorScheme.primary`. `extended.accent` grep returns only KDoc references in those 4 files — no live token usage. `FoldioAccent` (#9B6FEB) and `extended.accent` remain defined in `FoldioColors.kt:17,167,187` for other consumers (e.g. `tertiary`, other surfaces) but are not consumed by the 4 retargeted components.

- **Fix 2 (active item tints):** CLOSED — `FoldioBottomBar.kt:102-108` and `FoldioNavigationRail.kt:89-95` both declare `NavigationBarItemDefaults.colors` / `NavigationRailItemDefaults.colors` with `selectedIconColor = colorScheme.primary`, `selectedTextColor = colorScheme.primary`, `indicatorColor = colorScheme.primary.copy(alpha = 0.16f)`. DSNavAndAvatar goldens re-rendered in blue (confirmed visually — `FoldioAvatarDefaultPreview_...11958f15` and `FoldioBrandTopBarDefaultPreview_...02646bec` both show blue, matching `colorScheme.primary`).

- **Fix 3 (mobile-landscape preview):** CLOSED — `HomeScreenshots.kt:219` spec changed from `width=800dp,height=360dp` to `width=900dp,height=360dp`. `DeviceConfiguration.fromDp(900, 360)`: w=900 ≥ 840 AND h=360 < 480 → `MOBILE_LANDSCAPE`. Previous 800dp width fell to `DESKTOP` (the `else` branch). Golden re-recorded (`c7269583`). Visual confirms Row-split: storage COLUMN card + breakdown on left, RECENT header + file rows on right.

- **Fix 4 (FullError plate):** CLOSED — `ErrorIconPlate` is a public `data class` at `FoldioStateComponents.kt:59` with `backgroundColor`, `iconTint`, `size = 96.dp`. `HomeScreen.kt:420-422` passes `ErrorIconPlate(backgroundColor = HomeFullErrorPlateFill, iconTint = MaterialTheme.colorScheme.error)`. `HomeFullErrorPlateFill = Color(0xFF3A1820)` at `HomeScreen.kt:80`. FullError golden (`2ab6fddf`) visually confirms: dark maroon circle behind error icon, "Try again" button, "Go to Offline files" secondary CTA.

- **Fix 5 (FullError CTA copy "Try again"):** CLOSED — `strings.xml:389` has `<string name="home_full_error_retry">Try again</string>`. `FoldioErrorState` signature at `FoldioStateComponents.kt:94` accepts `primaryActionText: String?`; when non-null it overrides the default "Retry" copy (`FoldioStateComponents.kt:163`). `HomeScreen.kt:424` wires `primaryActionText = stringResource(Res.string.home_full_error_retry)`. FullError golden shows "Try again" on the primary CTA button.

- **Fix 6 (`isWideScreen` extended):** CLOSED — `DeviceConfiguration.kt:41` now returns `true` for `TABLET_PORTRAIT || TABLET_LANDSCAPE || DESKTOP`. `App.kt:305` uses `deviceConfig.isWideScreen` to gate rail vs bottom bar — tablet portrait will now show `FoldioNavigationRail`. The tablet-portrait Home golden (`5647243b`) is a `HomeScreen`-only screenshot (no chrome), so it correctly doesn't show the rail. No regression on `HomeSinglePane` composition for tablet portrait. No other `isWideScreen` consumers exist in the codebase besides `App.kt`.

### Hard rules

- **Rule 9:** PASS — no new files under `docs/deviations/` (only pre-existing `README.md`, `wave-1-auth-deviations.md`, `DEV-R3-001-delete-no-occ.md`).
- **Rule 11:** PASS — no `*Test.kt` files modified in this commit. Test suite unchanged.

### New findings

None.
