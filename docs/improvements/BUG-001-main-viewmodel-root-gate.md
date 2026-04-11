---
id: BUG-001
slug: main-viewmodel-root-gate
severity: P2
classification: SPEC_VIOLATION
resolves:
related_deviations:
reported_by: juandgaines (PR #5 inline review comment on App.kt:61)
reported_at: 2026-04-11
---

# BUG-001: Root session gate uses koinInject inside composable instead of a hoisted ViewModel

## Reproduction

1. Open `composeApp/src/commonMain/kotlin/com/plcoding/foldio/App.kt`, lines 48–61.
2. Observe: the root composable calls `koinInject<SessionManager>()` and `koinInject<OnboardingPreferences>()` directly, then reads `onboardingPreferences.isOnboardingComplete()` from a `LaunchedEffect(Unit)` block and stores the result in a composition-local `remember { mutableStateOf<Boolean?>(null) }`.
3. Observed: the root graph's routing state (`isLoggedIn`, `isOnboardingComplete`, `isHydrated`) is owned by the composition itself, not by a ViewModel.
4. Expected per project convention: state for non-trivial screens is owned by a `ViewModel` (auth flows already follow this — `LoginViewModel`, `RegisterViewModel`, `ForgotPasswordViewModel`, `ResetPasswordViewModel`, `OnboardingViewModel`). The root session gate is the single most important stateful "screen" in the app and it is the only one without a ViewModel owner.

## Environment

- Platform: both Android and iOS (the code lives in `commonMain`)
- Build: `feature/wave-1-auth` @ `94c9e3c` (just after fix-loop-1b merge)
- State: any cold start (affects every user)
- User segment: ALL users — the root gate runs on every app launch

## Root-cause hypothesis

Wave 1 shipped the root session gate as a "Step 1.5" composable-local block rather than introducing a `MainViewModel`, and the internal Phase 6 code review + Phase 7 acceptance verifier both passed it because:

1. The `kmp-architecture` skill does not explicitly codify "state for root composables must be hoisted to a ViewModel". A grep for `ViewModel.*composable|inject.*composable|hoist.*state|MainViewModel` in `.claude/skills/kmp-architecture/` returns zero matches.
2. The acceptance-verifier scopes its checks to behavioral ACs (AC-001-001 through AC-001-060ish), not architectural patterns.

The defect is latent because Koin returns the `SessionManager` singleton on every `koinInject` call, so recomposition does not create multiple instances. The harm is architectural, not functional:

- **Testability** — the gate can only be exercised via Compose UI tests; no unit test can target the routing decision logic in isolation.
- **Configuration-change semantics** — `var isOnboardingComplete by remember { mutableStateOf<Boolean?>(null) }` loses its value on process death + restore, forcing a re-read of `onboardingPreferences.isOnboardingComplete()`. Not a user-visible bug, but it's state that has no clear owner.
- **Wave 2 friction** — Wave 2 will add SSE `SESSION_REVOKED` handling, token-refresh failure routing, and deep-link interception, all of which want to plug into the root gate. A ViewModel is the natural owner; plugging them into composable-local `LaunchedEffect` blocks is fragile.
- **Pattern leakage** — future contributors will see `App.kt` doing DI inside a composable and may copy the pattern. The inconsistency with the 5 existing ViewModels teaches the wrong convention.

Cited by the user in PR #5 review comment (2026-04-11):

> "These things shouldn't be injected directly in a composable. Please create a main view model if these things are global for the overall navigation of the application. [...] at the later presentation we need to use also the benefits of the view model so when screen rotation or any other configuration changes take effect, we will reload this."

Originally caught in Phase 6c external review intake as finding #25 and dropped by the classifier as `actionable-minor` (rationale: "big refactor, defer"). Reclassifying: scope is not severity. This is a real architectural defect and needs to be fixed before Wave 2.

## Classification: SPEC_VIOLATION

- **Spec source:** implicit — the project's own convention, embodied by the 5 existing `*ViewModel.kt` files in `auth/presentation/**` and the `ViewModel` pattern documented across the feature-pipeline skill. The `kmp-architecture` skill does not explicitly state the rule, which is a separate gap (see "Out of scope" below).
- **Current implementation:** `composeApp/src/commonMain/kotlin/com/plcoding/foldio/App.kt:48-61` — `koinInject` calls inside the root `@Composable`, state stored in composition-local `remember`.
- **Why this is a SPEC_VIOLATION:** every other stateful screen in the auth feature uses `koinViewModel<...>()` plus state hoisting; only the root gate does not. The pattern is inconsistent with the rest of the codebase, and configuration-change semantics, testability, and Wave 2 extensibility all suffer. The code works but does not follow the implicit architectural contract.

## Related deviations

None. This bug does not overlap with any entry in `docs/deviations/wave-1-auth-deviations.md`. The 4 DEFERRED items in that file (DEV-001, DEV-002, GAP-002, GAP-003) are unrelated.

## Affected ACs

No AC currently **FAILs** because of this defect — the app functions correctly. However, the fix should not cause any AC to regress. The ACs most likely to be touched by the refactor:

| AC ID | Spec source | Relationship |
|---|---|---|
| AC-001-002 | `docs/spec-sections/001-auth-sessions-spec.md` | Onboarding-first routing on fresh install — must still PASS |
| AC-001-014 | same | Logged-in users route to Home — must still PASS |
| AC-001-022 | same | SESSION_REVOKED routes to login (DEFERRED in Wave 1) — MainViewModel should provide the same hook point |
| AC-001-056 | same | Onboarding-incomplete routes to Onboarding — must still PASS |
| AC-001-058 | same | Onboarding-complete routes to Login — must still PASS |
| AC-001-059 | same | Onboarding flag is device-local (not derived from server) — must still PASS |

Post-fix acceptance-verifier must reconfirm all of the above.

## Proposed fix scope

- **Root-cause layer:** presentation (`composeApp/src/commonMain/kotlin/com/plcoding/foldio/App.kt` + new `MainViewModel.kt`)
- **Owning agent:** `presentation-dev`
- **Strategy:**
  1. Create `composeApp/src/commonMain/kotlin/com/plcoding/foldio/MainViewModel.kt` exposing a single `uiState: StateFlow<MainUiState>` that combines `sessionManager.isLoggedIn`, `sessionManager.isHydrated`, and a one-shot read of `onboardingPreferences.isOnboardingComplete()`.
  2. Define `sealed interface MainUiState { object Loading; data class Ready(val isLoggedIn: Boolean, val isOnboardingComplete: Boolean) }` — or a simpler `data class` with nullable onboarding flag — either works as long as the `App()` composable receives a single observable state.
  3. Register `MainViewModel` in the auth Koin module (or a new root module) via `viewModelOf(::MainViewModel)`.
  4. Refactor `App.kt` to call `val mainViewModel: MainViewModel = koinViewModel()` (from `org.koin.compose.viewmodel.koinViewModel`), collect `uiState`, and drive the loading/NavHost branches off it. Drop the `koinInject<SessionManager>()`, `koinInject<OnboardingPreferences>()`, the local `remember { mutableStateOf<Boolean?>(null) }`, and the `LaunchedEffect(Unit)` that reads `isOnboardingComplete()`.
  5. The existing `SESSION_REVOKED` LaunchedEffect on `snapshotFlow { isLoggedIn }` stays — it reads from the ViewModel state now, but its behavior is unchanged.
- **Multi-agent needed?** NO. Single `presentation-dev` agent. The refactor does not cross the domain/data boundary; `SessionManager` + `OnboardingPreferences` interfaces are already stable and will be injected into the new ViewModel.

## Regression test plan

- **Test file:** `composeApp/src/commonTest/kotlin/com/plcoding/foldio/MainViewModelTest.kt` (new)
- **Test names:**
  1. `initial state is Loading`
  2. `ready state emits once both onboarding and session are hydrated`
  3. `ready state reflects isLoggedIn from SessionManager`
  4. `ready state reflects isOnboardingComplete from preferences`
  5. `ready state updates when session flips from logged-in to logged-out`
- **Failing condition (pre-fix):** the tests cannot even be WRITTEN today — there is no `MainViewModel` class to instantiate. That is the regression test for this bug: the existence of a unit-testable `MainViewModel` is the behavioral contract being pinned. The pre-fix state would be "compile error: unresolved reference MainViewModel".
- **Passing condition (post-fix):** all 5 tests compile and pass. The existence + contract of the ViewModel is the regression guard against regressing to composable-local state.
- **Fakes:** reuse `FakeSessionManager` from `composeApp/src/commonTest/kotlin/com/plcoding/foldio/auth/test/TestFakes.kt` (already has the `isHydrated` StateFlow per EXT-006 fix). Reuse `FakeOnboardingPreferences` from the same directory. Use `TestDispatcherProvider` where relevant.

## Out of scope (follow-up)

1. **Add the rule to `kmp-architecture` skill.** The gap that let Phase 6 pass this should be closed — add a rule like "Root composables must not call `koinInject<T>()` for state-owning dependencies. Hoist to a ViewModel via `koinViewModel<T>()`. Exceptions: stateless design-system components, theme providers." Deferred to a separate skill-update commit after BUG-001 lands.
2. **Fix my Phase 6c classifier heuristic.** Save a feedback memory so future runs do not drop architectural findings just because the refactor looks big. "Architecture findings with measurable correctness/testability/survival implications are actionable-critical regardless of refactor size; scope-compression belongs at dispatch time, not triage time." Deferred to a separate memory write after BUG-001 lands.

These two follow-ups are the reason the bug shipped in Wave 1 despite three layers of review. They are tracked here but do not block BUG-001's fix loop.
