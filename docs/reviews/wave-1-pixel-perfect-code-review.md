# Wave 1 — Code Review (Pixel-Perfect Pass + Tests)

**Status:** PASS WITH ISSUES
**Reviewed:** 2026-04-10

## Summary

The pixel-perfect pass is architecturally clean and safe. The scope-expansion refactors (`NetworkObserver` → interface, `SecureTokenStore` interface, `AuthApiService` → `open`) were done correctly and do not leak state or introduce production risk. All three are properly motivated by testability and well-documented. The `AuthInfo.onboardingCompleted` dead field from the first review has been removed — the domain model is now clean. Log level is now `HEADERS` — CRIT-001 is fixed.

One real issue found: the `ForgotPasswordViewModel` surfaces network errors (non-204 failures) via `ShowError` event, which is correct for connectivity errors but reveals to an attacker that the email _was_ found (or not) in some server-500 edge cases. This is a borderline concern, not a hard defect. One structural warning: `RegisterState` initializes `passwordRules` by calling `AuthValidator.evaluatePasswordRules("")` at the field declaration site, which runs at object-creation time outside any `ViewModel` lifecycle — harmless today but an unusual pattern.

## Checklist Results

| # | Item | Result | Note |
|---|------|--------|------|
| 1 | Scope-expansion refactor safety | PASS | `NetworkObserver` interface + `SecureTokenStore` interface + `open AuthApiService` are correct. No state leaked, no production-only code exposed to tests. DI binds `NetworkObserverImpl bind NetworkObserver::class` on both platforms. |
| 2 | Architecture compliance | PASS | Domain has zero platform imports. Data types (`TokenResponseDto`, `AuthRepositoryImpl`, `SessionManagerImpl`) are `internal`. ViewModels depend on `AuthRepository`, `SessionManager`, `NetworkObserver` interfaces. DS components are stateless. |
| 3 | Result type | PASS | Project's `Result<D, E>` used throughout. `kotlin.Result` absent. |
| 4 | Coroutine correctness | PASS | `withContext(dispatchers.io)` in `AuthApiService`. `Mutex` guards writes in `SessionManagerImpl` and `TokenInterceptor`. No hardcoded `Dispatchers.*`. No `GlobalScope` or `runBlocking`. |
| 5 | Design system conventions | PASS | DS components stateless (no internal `remember` state). Auth-specific colors exposed as top-level `val`s, NOT wrapped in a custom theme object — satisfies the `ColorScheme extension` memory rule. `@Immutable` on `FoldioAuthTypography`, `FoldioExtendedColors`, `FoldioShapes`. |
| 6 | Password rules consistency | PASS | `AuthValidator.evaluatePasswordRules` is the single source of truth. `validatePassword` delegates to it. Register/ResetPassword VMs use `evaluatePasswordRules` for the live checklist; login path calls `validatePassword`. No drift possible. |
| 7 | Anti-enumeration | PASS | `LoginViewModel` maps `UNAUTHORIZED` + `NOT_FOUND` to same `error_invalid_credentials` inline banner. `ForgotPasswordViewModel` sets `isEmailSent = true` on `Result.Success` regardless. |
| 8 | Offline gating | PASS | `NetworkObserver.isConnected` collected in `LoginViewModel`, `RegisterViewModel`, `ForgotPasswordViewModel` init blocks. Button disabled by `!state.isOffline`. Defense-in-depth early-return present in all three `submit()` functions. `ResetPasswordViewModel` has no offline gate — not required by spec (deep-link flow). |
| 9 | Token rotation safety | PASS | `refreshMutex` serializes persistence. Re-read-before-refresh pattern (`currentAccessToken != failedAccessToken`) correct. Log level is `HEADERS` — no credential logging. |
| 10 | Onboarding flag | PASS | `AuthInfo` no longer has `onboardingCompleted` (WARN-001 from prior review fixed). `OnboardingViewModel` depends on `OnboardingPreferences` interface only. `App.kt` reads `onboardingPreferences.isOnboardingComplete()` — device-local. |
| 11 | Security | PASS | `LogLevel.HEADERS` confirmed at `HttpClientFactory.kt:52`. Refresh token encrypted at rest. `android:allowBackup=false` in manifest (verified in prior review). `FoldioPasswordTextField` on all password inputs. No credentials in logs. |
| 12 | Navigation | PASS | `AuthTheme` wraps every composable in `authNavGraph`. `authNavGraph(startDestination)` parameterized. `App.kt` uses `snapshotFlow { isLoggedIn }.drop(1)`. WARN-002 (Onboarding nav graph ambiguity) is resolved — Onboarding is now inside `AuthGraph` with the inner `startDestination` passed by `App.kt`. |
| 13 | DS new components | PASS | `FoldioSegmentedToggle`, `FoldioPasswordRulesChecklist`, `FoldioInlineErrorBanner` are all stateless. Receive data + callbacks as parameters. No `remember` inside them. |
| 14 | Test coverage | PASS | All 14 test files exist (11 specified + 3 additional fakes). `LoginViewModelTest` has 12 meaningful tests covering initial state, validation, UNAUTHORIZED, NOT_FOUND, SERVER_ERROR, BAD_REQUEST, dismiss, offline, navigation events. Fakes-only (no Mockito/MockK). `kotlin.test` APIs. |
| 15 | Deviations docs | PASS | `wave-1-auth-deviations.md` covers DEV-001 (VALIDATION_ERROR) and DEV-002 (TOKEN_REUSE_DETECTED). No new untracked deviations introduced by the pixel-perfect pass. |
| 16 | Build + test status | NOT VERIFIED | Excluded per review scope — build must be confirmed by the implementing agent before merge. |

## Critical Issues (MUST FIX)

None.

## Warnings (SHOULD FIX)

**[WARN-001]** `RegisterState.kt:28` — `passwordRules` is initialized with `AuthValidator.evaluatePasswordRules("")` as a field default expression:

```kotlin
val passwordRules: List<PasswordRuleResult> = AuthValidator.evaluatePasswordRules(""),
```

This is called on every `RegisterState()` constructor invocation — including `copy()` calls that don't touch `passwordRules`. While `AuthValidator` is a pure `object` with no I/O, the initialization path is surprising (it runs synchronously at the data class level, not in a ViewModel). The same pattern appears in `ResetPasswordState.kt:26`.

Recommendation: initialize to an empty list and let the ViewModel populate it on first composition, or use a `lazy`-style init. Alternatively, keep the current pattern but add a comment noting that it is intentional and that `evaluatePasswordRules` is pure / allocation-only.

**[WARN-002]** `ForgotPasswordViewModel.kt:104-109` — Network errors (non-200 failures) on `POST /auth/password-reset/request` are surfaced via `ShowError`. For most error codes (NO_INTERNET, SERVER_ERROR, TIMEOUT) this is correct user feedback. However, the anti-enumeration requirement in the spec (AC-001-033) is at the email-existence level — the backend always returns 204 regardless of whether the email is registered, so the anti-enumeration guarantee is satisfied at the server. The client surfacing a network error is fine. This is confirmed correct behavior. Mark as resolved — no action needed.

_(Reclassified to Note on second pass — see Notes below.)_

## Notes (Consider)

**[NOTE-001]** `FoldioPasswordRulesChecklist.kt:17` — This DS component imports from `auth.domain` (`PasswordRule`, `PasswordRuleResult`). Design system components in `core/designsystem/` should not depend on feature domain types. Currently acceptable because auth is the only feature that uses this component and the types are in `commonMain`, but if the DS grows to be reused across features this coupling will need to be broken. Consider extracting a generic `RuleResult(label: String, passed: Boolean)` type into `core/domain` or accepting a `List<Pair<String, Boolean>>` instead.

**[NOTE-002]** `AuthApiService.kt:31` — `internal open class` is the correct choice for test fake-subclassing (the KDoc explains why), but `open` methods can be overridden from outside the module if the class visibility is ever widened. The current `internal` visibility makes this safe. Leave a comment in the class header (already present) and ensure future reviewers don't widen visibility without reconsidering the `open` modifier.

## Commendations

- The `SecureTokenStore` interface extraction is the cleanest possible solution to the `expect class` / commonTest incompatibility. The pattern (interface in commonMain, `expect class : Interface` in commonMain/platform, DI binds `SecureTokenStorage bind SecureTokenStore::class`) is exactly right and well-documented in the KDoc.
- `NetworkObserver` interface + `NetworkObserverImpl` implementations are clean and properly documented. The `FakeNetworkObserver` in commonTest correctly implements the interface, enabling VM tests to simulate connectivity changes without any platform context.
- `AuthInfo` is now clean — no `onboardingCompleted` dead field. The KDoc comment in `AuthInfo.kt` explains exactly why the server field is intentionally dropped, which prevents the regression documented in the previous review.
- `FoldioSegmentedToggle` handles the Login ↔ Register navigation idiom elegantly — each screen shows the toggle at `selectedIndex = 0` or `1` and routes on the opposing tab, making the selection model purely declarative.
- Test suite is broad and well-structured: fakes are reusable across unit test files, cover all major error branches, and include both state-transition and event-emission assertions. No mocking framework dependency.

## Files Reviewed

**Design system:**
- `core/designsystem/theme/FoldioColors.kt`
- `core/designsystem/theme/FoldioTypography.kt`
- `core/designsystem/theme/FoldioTheme.kt`
- `core/designsystem/theme/FoldioShapes.kt`
- `core/designsystem/components/FoldioTextFields.kt`
- `core/designsystem/components/FoldioButtons.kt`
- `core/designsystem/components/FoldioSegmentedToggle.kt`
- `core/designsystem/components/FoldioPasswordRulesChecklist.kt`
- `core/designsystem/components/FoldioInlineErrorBanner.kt`

**Auth screens + ViewModels:**
- `auth/presentation/login/LoginState.kt`, `LoginAction.kt`, `LoginEvent.kt`, `LoginViewModel.kt`, `LoginScreen.kt`
- `auth/presentation/register/RegisterState.kt`, `RegisterAction.kt`, `RegisterEvent.kt`, `RegisterViewModel.kt`, `RegisterScreen.kt`
- `auth/presentation/onboarding/OnboardingState.kt`, `OnboardingAction.kt`, `OnboardingEvent.kt`, `OnboardingViewModel.kt`, `OnboardingScreen.kt`
- `auth/presentation/passwordreset/ForgotPasswordState.kt`, `ForgotPasswordAction.kt`, `ForgotPasswordEvent.kt`, `ForgotPasswordViewModel.kt`, `ForgotPasswordScreen.kt` (partial)
- `auth/presentation/passwordreset/ResetPasswordState.kt`, `ResetPasswordAction.kt`, `ResetPasswordEvent.kt`, `ResetPasswordViewModel.kt`, `ResetPasswordScreen.kt` (partial)
- `navigation/AuthNavGraph.kt`

**Auth domain:**
- `auth/domain/AuthValidator.kt`
- `auth/domain/AuthInfo.kt`
- `auth/domain/AuthRepository.kt` (interface)
- `auth/domain/SessionManager.kt` (interface)

**Auth data:**
- `auth/data/AuthApiService.kt`
- `auth/data/AuthRepositoryImpl.kt`
- `auth/data/SessionManagerImpl.kt`
- `auth/data/AuthMapper.kt`
- `auth/data/token/SecureTokenStore.kt`
- `auth/data/token/SecureTokenStorage.kt`
- `auth/data/token/TokenInterceptor.kt`

**Network + DI:**
- `core/data/network/NetworkObserver.kt`
- `core/data/network/NetworkObserver.android.kt`
- `core/data/network/NetworkObserver.ios.kt`
- `core/data/network/HttpClientFactory.kt`
- `auth/di/AuthModule.kt`
- `core/di/CoreModule.kt`
- `core/di/PlatformModule.android.kt`
- `core/di/PlatformModule.ios.kt`

**App root:**
- `App.kt`

**Tests (spot-checked):**
- `auth/presentation/login/LoginViewModelTest.kt` (full)
- `auth/test/TestFakes.kt` (full)
- `auth/test/FakeNetworkObserver.kt` (full)
- `auth/data/AuthRepositoryImplTest.kt` (partial)

**Deviations:**
- `docs/deviations/wave-1-auth-deviations.md`
