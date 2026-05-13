# AC-W45-home — Home Dashboard Acceptance Criteria

**Spec source:** docs/implementation-plan/replan-2026-05-07.md § W4.5
**Design cache:** docs/design-cache/home.md + docs/design-cache/home-figma-responsive.md
**Branch:** feature/w4.5-home
**Pipeline:** kmp-feature-pipeline (net-new surface)
**Date:** 2026-05-12

---

## Gaps (must resolve before Phase 3)

- GAP-W45-home-001 — `StorageUsageDto` at `/storage/usage` has no `breakdown` field in the current DTO (`composeApp/.../filemanagement/data/dto/StorageUsageDto.kt` — 3 fields only). The backend API (`docs/backend-api/08-storage.md`) returns a `breakdown: Map<FileKind, Long>` field and `versionHistoryBytes`. The DTO must be extended to include `breakdown` before the domain mapper for per-kind segments can be written. Shared-dev must add this field and update `StorageUsage` domain model to carry a `Map<FileKind, Long>` breakdown as well.
- GAP-W45-home-002 — `HomeRoute` typed route does not exist in `Routes.kt` (current routes: `FileBrowserRoute`, `RecentsRoute`, `SettingsRoute`, `SearchRoute`). It must be added as a `@Serializable data object HomeRoute` before nav wiring can proceed.
- GAP-W45-home-003 — The existing `FoldioBrandTopBar` presence/API needs verification (`FoldioBrandTopBar.kt` exists but its trailing-slot API must be confirmed to accept a `@Composable` lambda before the SyncStatusPill can be wired into it). Non-blocking for domain/data work but presentation-dev must verify before building `HomeScreen`.

---

## Acceptance Criteria

### Module structure

- AC-W45-home-001 — A new `home/` feature package exists under `composeApp/src/commonMain/kotlin/com/plcoding/foldio/home/` with sub-packages `domain/`, `data/`, `presentation/`, and `di/` matching the feature-module structure used by `filemanagement/`.
  | Source: replan § W4.5 + kmp-feature-module skill | Test: build compilation | P0

- AC-W45-home-002 — No source files from the `home/` package import anything from `filemanagement/presentation/` (domain and data cross-module reuse are permitted; presentation layer must not).
  | Source: kmp-architecture layer constraints | Test: Grep / build | P0

### Domain layer

- AC-W45-home-003 — A `HomeRepository` interface (or equivalent composed-aggregator) in `home/domain/` declares at minimum `getStorageSummary(): Result<StorageSummary, DataError>` and `getRecentFiles(limit: Int): Result<List<Item>, DataError>`, where `StorageSummary` carries `totalBytes`, `usedBytes`, `versionHistoryBytes`, and `breakdown: Map<FileKind, Long>`.
  | Source: replan § W4.5 + design-cache home.md § Data flow | Test: unit (fake impl) | P0

- AC-W45-home-004 — `StorageSummary` is a data class in `home/domain/` (or `filemanagement/domain/` if shared — whichever is chosen must be consistent and not duplicated). It must include all fields needed to derive storage card segments (`breakdown`), the critical-threshold flag (`usedBytes / totalBytes > 0.95`), and the version-history row (`versionHistoryBytes`).
  | Source: design-cache home.md § Data flow, backend-api/08-storage.md | Test: unit | P0

- AC-W45-home-005 — Domain layer reuses the existing `Item` model from `filemanagement/domain/Item.kt` for recent file entries — no duplicate `RecentFile` class is introduced.
  | Source: replan § W4.5 ("reuses R3 sort=date") | Test: Grep for duplicate model | P0

- AC-W45-home-006 — `HomeRepository` interface introduces no new `DataError` subtypes; all errors map to existing `DataError.Remote` / `DataError.Local` / `DataError.Connection` categories.
  | Source: CLAUDE.md cross-cutting / feedback_error_layer_boundaries | Test: Grep / code review | P0

### Data layer

- AC-W45-home-007 — `HomeRepositoryImpl` in `home/data/` calls `GET /files?sort=date&order=desc&limit=10` (no `parentId` = root, no `kind` filter) to fetch recent files. The `sort` wire value must be `"date"` (not `"updatedAt"`) per the API contract in `docs/backend-api/03-items.md`.
  | Source: backend-api/03-items.md, replan § W4.5 | Test: unit with fake Ktor engine | P0

- AC-W45-home-008 — `HomeRepositoryImpl` calls `GET /storage/usage` (route confirmed in `StorageApiService.kt`) and maps the response DTO — including the `breakdown` map — into `StorageSummary`. If the `breakdown` field is absent from the DTO response, the mapper must not crash (treat as empty map, surface `DataError.Remote.Unknown`).
  | Source: backend-api/08-storage.md, GAP-W45-home-001 | Test: unit | P0

- AC-W45-home-009 — `HomeRepositoryImpl` reuses the existing `StorageApiService` singleton from `filemanagement/di/FileManagementModule.kt` (already registered in Koin) rather than creating a second instance.
  | Source: filemanagement/di/FileManagementModule.kt | Test: Koin graph validation / code review | P0

- AC-W45-home-010 — All network calls in `HomeRepositoryImpl` are main-safe: Ktor's coroutine engine dispatches off-main automatically; no explicit `withContext(io)` wrapper is added (per feedback_data_layer_patterns).
  | Source: feedback_data_layer_patterns | Test: code review | P1

- AC-W45-home-011 — `CancellationException` is re-thrown in any `try/catch` block in `HomeRepositoryImpl` (not swallowed into a `DataError`).
  | Source: feedback_data_layer_patterns | Test: code review | P0

### DI module

- AC-W45-home-012 — A `homeModule` Koin module in `home/di/HomeModule.kt` registers `HomeRepositoryImpl` bound to `HomeRepository` and `HomeViewModel` using `singleOf` / `viewModelOf` DSL. It must be included in the app's module list (wherever the root Koin init lives).
  | Source: kmp-di-module skill, filemanagement/di/FileManagementModule.kt pattern | Test: Koin graph validation / startup smoke test | P0

- AC-W45-home-013 — `HomeModule.kt` does NOT re-register `StorageApiService` or `FilesApiService` (already registered in `fileManagementModule`); it references them via `get()`.
  | Source: filemanagement/di note about duplicate definitions | Test: Koin graph validation | P0

### Presentation layer

- AC-W45-home-014 — Five presentation files exist at `home/presentation/`: `HomeScreen.kt`, `HomeViewModel.kt`, `HomeState.kt`, `HomeAction.kt`, `HomeEvent.kt` — matching the kmp-screen skill 5-file convention.
  | Source: kmp-screen skill, replan § W4.5 | Test: file existence / build | P0

- AC-W45-home-015 — `HomeViewModel` exposes `StateFlow<HomeState>` and uses a `Channel<HomeEvent>` consumed via the `ObserveAsEvents` pattern in `HomeScreen`. No `SharedFlow` or `LiveData`.
  | Source: kmp-screen skill, kmp-observe-events skill, feedback_presentation_patterns | Test: code review / unit | P0

- AC-W45-home-016 — `HomeViewModel.onStart()` is called from a `LaunchedEffect(Unit)` inside `HomeScreen`. It triggers parallel loading of storage summary and recent files (both coroutines launched, not sequential).
  | Source: feedback_presentation_patterns | Test: unit (assert both loads triggered) | P0

- AC-W45-home-017 — `MutableStateFlow.update {}` lambdas in `HomeViewModel` are kept pure (no suspend calls or I/O inside the update block); suspend work is computed outside and the result is passed in.
  | Source: feedback_presentation_patterns | Test: code review | P0

- AC-W45-home-018 — `HomeState` contains at minimum the following fields: `isLoading: Boolean`, `syncStatus: SyncStatus`, `activeOperationsCount: Int`, `storageSummary: StorageSummary?`, `recentFiles: List<Item>`, `isOffline: Boolean`, `inlineError: UiText?`, `inlineWarning: UiText?`, `dialog: HomeDialogState?`.
  | Source: design-cache home.md § Data flow | Test: code review / compile | P0

### Surfaces

- AC-W45-home-019 — `HomeScreen` uses `FoldioScaffold` as its root (not a raw `Scaffold`). The top bar is `FoldioBrandTopBar` with a trailing slot containing `FoldioSyncStatusPill(status = state.syncStatus)`. No nested `Scaffold` is introduced.
  | Source: design-cache home.md § Layout shell, feedback_root_column_not_scaffold | Test: golden / code review | P0

- AC-W45-home-020 — Between the Storage breakdown card and the "Recent" section header, the layout renders a 14dp `Spacer` only. **No `QuickActionsRow` exists in the Home composition** (designer's per-frame correction 2026-05-13 verified no 3-button action cluster lives in this region of Figma `755:3`; the spec previously inferred this incorrectly from the section overview). The corresponding `HomeAction.OnUploadClick / OnTakePhotoClick / OnNewFolderClick` actions and their `home_quick_action_*` strings are also absent.
  | Source: design-cache home.md § Per-frame correction (2026-05-13), BUG-W45-home-001 | Test: golden (HomePhonePortraitDefault) | P0

- AC-W45-home-021 — `FoldioStorageCard(layout = ROW, breakdown = state.segments)` renders in the `HomeScreen` body between the top bar and the breakdown card. When `usedBytes / totalBytes > 0.95f`, the overflow segment tints to `extended.warning` and the bytes label color flips to `extended.warning`.
  | Source: design-cache home.md § HomeScreen — storage critical | Test: golden (HomePhonePortraitStorageCritical) | P0

- AC-W45-home-022 — `FoldioStorageBreakdownCard` renders immediately below the storage card, using `layout = PHONE` on phone portrait and `layout = TABLET` on tablet portrait / tablet landscape.
  | Source: design-cache home.md + home-figma-responsive.md | Test: golden per variant | P0

- AC-W45-home-023 — `FoldioOperationsPill` renders between the breakdown card spacer and the `FoldioListSectionHeader` ONLY when `state.activeOperationsCount > 0`. When count is 0, the pill has zero height (not hidden with `Visibility.Invisible`).
  | Source: design-cache home.md § Live activity tile | Test: unit (state.activeOperationsCount = 0 vs 1) | P1

- AC-W45-home-024 — The Recents section renders a `FoldioListSectionHeader(title = stringResource(R.string.home_recent_section_title), trailing = { TextButton("See all") })` followed by up to 10 `FileItemRow` entries driven by `state.recentFiles`. Tapping a row emits `HomeEvent.NavigateToFile(item.parentId)`.
  | Source: design-cache home.md § HomeScreen composition | Test: unit + golden (default state) | P0

- AC-W45-home-025 — When `state.recentFiles.isEmpty()` and `state.isLoading == false`, the Recents section renders `FoldioEmptyState(density = CARD)` with `title = stringResource(R.string.home_empty_title)` instead of the file list.
  | Source: design-cache home.md § HomeScreen — empty state | Test: golden (HomePhonePortraitEmpty) | P0

### State handling

- AC-W45-home-026 — When `state.syncStatus == ERROR`, a `FoldioInlineCard(kind = ERROR)` banner renders between the top bar and the storage card. `FoldioSyncStatusPill` is absent in this state. Tapping the banner emits `HomeAction.RetrySyncConnection`.
  | Source: design-cache home.md § sync error | Test: golden (HomePhonePortraitSyncError) | P0

- AC-W45-home-027 — When `state.isOffline == true`, a full-width `FoldioInlineCard(kind = WARNING)` offline banner renders between `FoldioBrandTopBar` and the Storage card (orange tint per BUG-W45-home-003 user resolution 2026-05-13). `FoldioSyncStatusPill` shows the offline state. Storage card renders with `syncState = OFFLINE`. No QuickActionsRow exists (per AC-W45-home-020 update).
  | Source: design-cache home.md § offline state, BUG-W45-home-003 | Test: golden (HomePhonePortraitOffline) | P0

- AC-W45-home-028 — When `state.storageSummary == null` and `state.isLoading == true`, the screen renders loading skeleton/placeholder state (no blank white/dark screen, no NPE crash).
  | Source: CLAUDE.md reliability ("Never show blank screen for previously loaded data") | Test: unit + golden (loading state) | P0

- AC-W45-home-029 — When both storage and recents network calls fail, `HomeState.inlineError` is populated with a `UiText` from the standard `DataErrorToUiText` mapper and the UI surfaces a retry affordance. Previously cached data (if any) remains visible.
  | Source: CLAUDE.md reliability ("Surface failures with actionable recovery") | Test: unit | P0

### Bottom-nav rewire

- AC-W45-home-030 — `HomeRoute` is added to `Routes.kt` as `@Serializable data object HomeRoute`.
  | Source: GAP-W45-home-002, design-cache home.md § Bottom-nav | Test: build / code review | P0

- AC-W45-home-031 — `FoldioBottomBar` is updated so `bottomNavItems` contains **five** items in order: Home (`Icons.Default.Home`, `HomeRoute`), Files (`Icons.Default.Folder`, `FileBrowserRoute()`), Recents (`Icons.AutoMirrored.Default.List`, `RecentsRoute`), **Sync (`Icons.Default.CloudSync`, `SyncRoute`)**, Settings (`Icons.Default.Settings`, `SettingsRoute`). The Files-tab conflict dot stays (intentional UX per designer audit 2026-05-13). On `widthSizeClass >= MEDIUM` (tablet/desktop), `FoldioNavigationRail` renders the SAME 5 items in a left rail instead of the bottom bar (gated via `DeviceConfiguration.isWideScreen`).
  | Source: design-cache home.md § Bottom-nav, current FoldioBottomBar.kt | Test: golden (bottom bar) | P0

- AC-W45-home-032 — The app's `startDestination` in `HomeNavGraph.kt` is changed from `FileBrowserRoute` to `HomeRoute`. Existing back-stack pop-up logic (`findStartDestination`) still resolves correctly with the new first tab.
  | Source: design-cache home.md § Bottom-nav | Test: navigation integration test / manual | P0

### Responsive variants

- AC-W45-home-033 — `HomeScreen` calls `currentDeviceConfiguration()` (NOT manual `WidthClass` comparisons) and branches on the 5-config `DeviceConfiguration` enum: `MOBILE_PORTRAIT` → `StorageBreakdownLayout.PHONE`; `TABLET_PORTRAIT` / `TABLET_LANDSCAPE` / `DESKTOP` → `StorageBreakdownLayout.TABLET`; `MOBILE_LANDSCAPE` → two-pane Row split (AC-034). Per recurrent reviewer pattern (`review_patterns.md` W4.5 Home Review), no hardcoded breakpoint comparisons are allowed.
  | Source: home-figma-responsive.md § Tablet portrait | Test: golden (HomeTabletPortraitDefault) | P0

- AC-W45-home-034 — On `DeviceConfiguration.MOBILE_LANDSCAPE`, the `HomeScreen` body switches to a two-pane `Row` split: left pane fixed at 360dp (`LandscapeLeftPaneWidth`) containing the **Storage card COLUMN variant** (per Figma `828:293` — NOT Row); right pane `Modifier.weight(1f)` containing the breakdown card in `StorageBreakdownLayout.PHONE_LANDSCAPE`, the Recent section header, and the scrollable `LazyColumn`. Banners span full width above the split. NavigationRail does NOT appear in mobile-landscape (rail is for `isWideScreen` configs only).
  | Source: home-figma-responsive.md § Tablet landscape | Test: golden (HomeTabletLandscapeDefault) | P1

- AC-W45-home-035 — Inline error/warning banners in tablet landscape render above the two-pane `Row` spanning full width (not inside a pane).
  | Source: home-figma-responsive.md § Tablet landscape rules | Test: code review | P1

### String resources

- AC-W45-home-036 — All 13 new string keys listed in `docs/design-cache/home.md § String resources` are added to the shared string resource file. No string is hardcoded in Kotlin source. None of the keys duplicate existing DS-provided string keys (`ds_storage_card_sync_*`, `ds_file_kind_*`, etc.).
  | Source: design-cache home.md § String resources | Test: Grep for hardcoded strings / lint | P0

### Goldens and previews

- AC-W45-home-037 — `HomeScreenshots.kt` provides `@PreviewTest` previews for these phone-portrait (360×800) states: default, empty, sync error, storage critical, offline, **full-error (no cache)** — 6 dark goldens minimum. Plus a phone-landscape (900×360) golden exercising the `MOBILE_LANDSCAPE` two-pane Row split. All must pass `validateDebugScreenshotTest`.
  | Source: home-figma-responsive.md § Goldens checklist | Test: screenshot test run | P0

- AC-W45-home-038 — `HomeScreenshots.kt` includes a tablet-portrait golden (`HomeTabletPortraitDefault`, 600×1024) and a tablet-landscape golden (`HomeTabletLandscapeDefault`, 1280×800). Both must pass `validateDebugScreenshotTest`.
  | Source: home-figma-responsive.md § Goldens checklist | Test: screenshot test run | P1

- AC-W45-home-039 — No populated-list golden is written for the Recents `LazyColumn` (paged or non-paged with >0 items) because first-frame rendering is unreliable with `LazyColumn`. Empty-state and loading-state goldens are acceptable substitutes (per feedback_paging3_screenshot_limitation — note: Recents in Home is a fixed `List<Item>` of at most 10, not `PagingData`, so a non-empty golden IS feasible but the screenshot infra must be validated before committing to it; P2 to add populated golden).
  | Source: feedback_paging3_screenshot_limitation | Test: code review | P2

### ViewModel unit tests

- AC-W45-home-040 — `HomeViewModelTest` covers the loading-to-loaded state transition: starting with `isLoading = true`, both `getStorageSummary` and `getRecentFiles` return `Success` → state transitions to `isLoading = false`, `storageSummary != null`, `recentFiles.isNotEmpty()`.
  | Source: replan § W4.5 | Test: unit | P0

- AC-W45-home-041 — `HomeViewModelTest` covers the network-error state: `getStorageSummary` returns `Failure(DataError.Remote.SERVER_ERROR)` → `state.inlineError` is non-null with a `UiText` value; `isLoading = false`.
  | Source: CLAUDE.md reliability | Test: unit | P0

- AC-W45-home-042 — `HomeViewModelTest` covers offline state: `state.isOffline == true` when the network observer reports disconnected. Per BUG-W45-home-001 / fix-loop-1 resolution, no QuickActionsRow exists, so this AC no longer asserts button-disabled state — it asserts the offline banner renders (`InlineCardKind.WARNING`) and the sync pill / storage card OFFLINE state propagate.

- AC-W45-home-043 — `HomeViewModelTest` covers **full-error-no-cache** state: when BOTH `getStorageSummary()` AND `getRecentFiles()` fail AND `state` has no prior data, the VM sets `state.isFullErrorNoCache = true`. The screen renders `HomeFullErrorState` (a `FoldioErrorState` with `ErrorIconPlate(96dp, #3A1820)` + title "Couldn't load Home" + subtitle "Check your connection..." + primary CTA "Try again" → `HomeAction.OnRetryAll` + secondary CTA "Go to Offline files" → `HomeAction.OnGoToOfflineFiles`).

- AC-W45-home-044 — `HomeViewModel` MUST NOT expose a public `onStart()` method. Bootstrap (network observer + sync observer + initial `loadAll()`) happens via the `StateFlow.onStart { ... }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), HomeState())` operator. Per recurrent reviewer pattern (`review_patterns.md` W4.5 Home Review).

- AC-W45-home-045 — `HomeBody` is a SINGLE composable that branches on `DeviceConfiguration` (NOT 3 separate body composables). KDoc on `HomeBody` documents the consolidation rationale.

- AC-W45-home-046 — `FoldioBrandTopBar` trailing slot defaults to `FoldioAvatar(initial, onClick)` (NOT `FoldioSyncStatusPill`). Avatar uses `colorScheme.primary` (`FoldioPrimary = #4F8EF7`) for background fill. `HomeAction.OnAccountClick` routes via `HomeEvent.NavigateToAccount` to `SettingsRoute` (placeholder; dedicated Account screen is a follow-up).
  | Source: CLAUDE.md offline | Test: unit | P0

- AC-W45-home-043 — `HomeRepositoryTest` covers the `getRecentFiles` happy path using a fake Ktor engine that returns a valid `FileListDto`; verifies that items are sorted by `updatedAt` descending (server orders them; client must not re-sort).
  | Source: backend-api/03-items.md | Test: unit | P1

### Cross-cutting

- AC-W45-home-044 — No I/O or blocking calls are made on the main thread. All `HomeRepository` calls are `suspend` functions dispatched by Ktor's engine (no manual `Dispatchers.IO` wrapper needed per feedback_data_layer_patterns).
  | Source: CLAUDE.md performance | Test: code review | P0

- AC-W45-home-045 — The screen scrolls jank-free with 10 `FileItemRow` items; no `measure`/`layout` violations introduced by the two-pane Row gate logic.
  | Source: CLAUDE.md performance ("Jank-free scrolling on 100+ items") | Test: manual / Macrobenchmark | P1

- AC-W45-home-046 — No auth tokens, session tokens, or master-key material are stored in `HomeState`, logged via `FoldioLogger`, or emitted as part of `HomeEvent`.
  | Source: CLAUDE.md security | Test: code review | P0

- AC-W45-home-047 — When offline, previously fetched `state.recentFiles` and `state.storageSummary` remain visible in the UI (stale data retained); only new network requests are blocked.
  | Source: CLAUDE.md offline ("Previously downloaded files remain accessible") | Test: unit (offline state with prior data) | P0

- AC-W45-home-048 — `HomeScreen` contains no delete-data paths, no file-eviction calls, and no version-history-clearing calls. The Home module is read-only from a data-durability perspective.
  | Source: CLAUDE.md data durability | Test: Grep / code review | P0

### Hard rules

- AC-W45-home-049 — No new `DEV-NNN` deviation entries are introduced by W4.5 (all ACs above must be fully implemented; any genuine spec deviation must be discussed with the user before creating a deviation record).
  | Source: task brief | Test: docs/deviations/ post-merge check | P0

- AC-W45-home-050 — No existing tests (auth, file management, sync) are modified. If `HomeModule.kt` introduces a Koin binding conflict with an existing module, it must be resolved by removing the conflicting registration from the newer module — not by altering the existing module's test.
  | Source: task brief | Test: `./gradlew :composeApp:allTests` must pass with zero failures on HEAD before merge | P0

---

## Out of scope (explicit)

- **Files polish** (15 PARTIAL Wave 2 items) — separate `kmp-improvement-pipeline` run; not part of this checklist.
- **Light theme variants** — dark-only this iteration per `feedback_dark_only_this_iteration`.
- **Recents as a standalone tab** — the existing `RecentsRoute` tab is unchanged; W4.5 only adds the strip on Home. Full Recents screen is W7.
- **Global Search** — W6 scope.
- **Conflict UI / banners** — W5' scope (R4 only stubbed the data layer).
- **`FoldioOperationsPill` live data from R5** — R5 not yet merged; W4.5 may wire `activeOperationsCount = 0` temporarily. The pill simply never renders; no visual regression.
- **Phone-landscape golden** (`HomePhoneLandscapeDefault`) — optional; may ship in a follow-up if Phase 7 does not block on it.
- **Background download scheduling** — out of scope until W5b.
