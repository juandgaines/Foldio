# Code Review — BUG-001 — main-viewmodel-root-gate

**Phase:** 6 (kmp-improvement-pipeline Bugfix track)
**Scope:** 5 files, single-agent refactor (presentation-dev-bug001)
**Reviewer:** code-reviewer (solo, no team, no designer peer)
**Status:** PASS

## Summary

All 5 files are clean. The `MainViewModel` refactor correctly hoists the root session-gate state out of the composable and into a unit-testable ViewModel. No architecture violations were introduced, all EXT-006/EXT-007 fixes are preserved, and the 5-test regression suite is sound.

---

## Per-concern verification

### MainViewModel contract
- **Status:** OK
- `uiState` is declared as `val uiState: StateFlow<MainUiState>` (line 41). The backing value is the result of `.stateIn(...)` which returns a read-only `StateFlow<T>`, not a `MutableStateFlow`. The `MutableStateFlow<Boolean?>` (`_onboardingComplete`) is `private` (line 39).
- `combine` logic at lines 45-53: emits `Loading` when `!isHydrated || onboardingComplete == null` (both guard conditions), and `Ready(isLoggedIn, onboardingComplete)` only when both are resolved. Correct.
- `stateIn` at lines 54-58 uses `SharingStarted.WhileSubscribed(5_000L)` — matches the pattern in `DeviceInfoViewModel.kt:27` (the only other ViewModel in the project that uses `stateIn` + `WhileSubscribed`). Convention confirmed.
- `init` block (lines 60-63): launches `viewModelScope.launch { _onboardingComplete.value = onboardingPreferences.isOnboardingComplete() }`. The suspend call is properly wrapped in a coroutine — no blocking call on the main thread.
- Leakage check: `sessionManager` is a ctor parameter not stored as a field (received as a value, passed directly into `combine`). `onboardingPreferences` is `private val`. `_onboardingComplete` is `private`. The only public member is `uiState`. Clean.
- Package: `com.plcoding.foldio` root — correct per triage doc rationale.

### App.kt consumer refactor
- **Status:** OK
- **EXT-006 / EXT-007 regressions:** none
- `koinViewModel()` import is `org.koin.compose.viewmodel.koinViewModel` (line 33) — correct. `koinInject`, `remember`, `mutableStateOf`, `setValue`, `SessionManager`, `OnboardingPreferences` are absent from the import block.
- `mapNotNull`, `distinctUntilChanged`, `drop` are all imported (lines 30-32). `MainViewModel` and `MainUiState` are in the same `com.plcoding.foldio` package as `App.kt` — no import needed, and none is present.
- `when (val state = uiState)` at line 55 correctly dispatches to `Loading` and `Ready` branches.
- `Loading` branch (lines 56-68): `Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center)` — EXT-007 `contentAlignment = Alignment.Center` is preserved at line 64.
- `SESSION_REVOKED` collector (lines 105-128): pattern is `mainViewModel.uiState.mapNotNull { (it as? MainUiState.Ready)?.isLoggedIn }.distinctUntilChanged().drop(1).collect { ... }`. `.drop(1)` is present (line 109). `mapNotNull` filters `Loading` emissions correctly. `LaunchedEffect(navController)` key is correct. `popUpTo(AuthGraph) { inclusive = true } + launchSingleTop` and `popUpTo(HomeGraph) { inclusive = true } + launchSingleTop` navigation actions are preserved exactly.

### MainViewModelTest
- **Status:** OK
- **Test count:** 5 — all present and correctly named per triage doc:
  1. `initial state is Loading` (line 46)
  2. `ready state emits once both onboarding and session are hydrated` (line 62)
  3. `ready state reflects isLoggedIn from SessionManager` (line 76)
  4. `ready state reflects isOnboardingComplete from preferences` (line 93)
  5. `ready state updates when session flips from logged-in to logged-out` (line 106)
- **Dispatcher setup:** `@BeforeTest` sets `Dispatchers.setMain(UnconfinedTestDispatcher())`, `@AfterTest` calls `Dispatchers.resetMain()` — same pattern as `OnboardingViewModelTest`. Correct.
- **No Turbine:** confirmed. All state collection uses `.first { ... }` (lines 58, 68, 86, 100, 116, 124).
- **Assertion quality:** all 5 tests have meaningful assertions. No hollow tests.
  - Test 1: `assertEquals(MainUiState.Loading, viewModel.uiState.value)` — checks `.value` directly before any subscriber, which is correct for `WhileSubscribed` semantics: the `initialValue = MainUiState.Loading` is what `.value` returns before collection begins.
  - Test 2: `assertIs<Ready>`, `assertFalse(isLoggedIn)`, `assertTrue(isOnboardingComplete)`.
  - Test 3: `assertIs<Ready>`, `assertTrue(isLoggedIn)`.
  - Test 4: `assertIs<Ready>`, `assertFalse(isOnboardingComplete)`.
  - Test 5: two-phase assertion — first Ready with `isLoggedIn = true`, then after `sessionManager.setLoggedIn(false)` a second `.first { Ready && !isLoggedIn }` confirms the combine re-emits. Also asserts `isOnboardingComplete` is still `true` (no regression on the flag).

### FakeSessionManager additive changes
- **Status:** OK
- **Rule 11 compliance:** OK
- `initialIsHydrated: Boolean = true` added as a ctor param with a default value (line 147). All pre-existing call sites in `AuthRepositoryImplTest.kt` use `FakeSessionManager()` or `FakeSessionManager(initialAccessToken = ..., initialRefreshToken = ..., initialUserId = ...)` — none pass `initialIsHydrated`, so they all resolve to the `true` default and compile unchanged. Backward-compatible.
- `setHydrated(value: Boolean)` (lines 166-168) and `setLoggedIn(value: Boolean)` (lines 174-177) are plain `fun`, not `var`. They mutate `_isHydrated` and `_isLoggedIn` directly.
- Only `MainViewModelTest` uses `setLoggedIn`. No existing test file was edited to use `setHydrated` or `setLoggedIn` — confirmed by grep.
- No existing assertion in `AuthRepositoryImplTest` was weakened. The only changes to `TestFakes.kt` are additive: new ctor param with default + two new helper funs + their KDoc.

### Koin DI wiring
- **Status:** OK
- `viewModelOf(::MainViewModel)` is present at `AuthModule.kt:60`.
- `viewModelOf` import is `org.koin.core.module.dsl.viewModelOf` (line 20). Present.
- Tech-debt comment is present at line 58-59: `// MainViewModel — root session gate, lives here alongside auth for DI convenience. // Move to a dedicated appModule if Wave 2 adds more root-level state.`
- `SessionManager` is bound via `singleOf(::SessionManagerImpl) bind SessionManager::class` (line 47). `OnboardingPreferences` is bound in both platform modules (`PlatformModule.android.kt:60-64`, `PlatformModule.ios.kt:30-31`). Both dependencies are resolvable by the DI graph.

### Architecture boundaries
- **Status:** OK
- `MainViewModel.kt` imports:
  - `androidx.lifecycle.ViewModel` / `viewModelScope` — presentation layer, correct.
  - `com.plcoding.foldio.auth.domain.SessionManager` — domain interface, presentation-to-domain reference, allowed.
  - `com.plcoding.foldio.core.preferences.OnboardingPreferences` — domain interface in `core`, allowed.
  - `kotlinx.coroutines.*` — cross-cutting, allowed.
  - No imports from `auth.data`, `core.data`, `auth.data.*`, or any infrastructure layer.
- `MainUiState` is a sealed interface with `data object Loading` and `data class Ready(val isLoggedIn: Boolean, val isOnboardingComplete: Boolean)` — pure Kotlin types, no Compose types, no Android/iOS types. Compiles and is testable in `commonTest`.
- `MainViewModelTest` lives in `commonTest` package `com.plcoding.foldio` — correct.

### Regression check
- **EXT-006 isHydrated gate:** preserved. `MainViewModel` still gates on `sessionManager.isHydrated` (line 46) before emitting `Ready`. The `combine` of all three sources is semantically identical to the pre-refactor logic.
- **EXT-007 if/else + center alignment:** preserved. `App.kt:62-67` shows `Box(contentAlignment = Alignment.Center)` wrapping `FoldioLoadingIndicator()`, unchanged from the EXT-007 fix.
- **Other ACs:** no regression expected. The routing inputs (`isLoggedIn`, `isOnboardingComplete`) are the same values, now owned by the ViewModel instead of composable-local state. AC-001-002, AC-001-014, AC-001-056, AC-001-058, AC-001-059 routing logic is intact. Acceptance-verifier will confirm in Phase 7.

---

## New issues found

None. The refactor is contained, correct, and introduces no new violations.

---

## Decision

**PASS** — proceed to Phase 7 (acceptance-verifier).
