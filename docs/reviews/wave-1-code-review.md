# Wave 1 — Code Review

**Status:** PASS WITH ISSUES
**Reviewed:** 2026-04-10

## Summary

The Wave 1 authentication implementation is architecturally sound and satisfies the
critical security requirements (Keystore/Keychain-backed token storage, mutex
serialization, double-refresh prevention, anti-enumeration pattern). Two issues need
fixing before merge: a body-level HTTP logger that will log request bodies including
credentials in non-production builds, and a dead field (`AuthInfo.onboardingCompleted`)
that leaked from the DTO into the domain model but is never consumed by any logic,
creating misleading code and a latent risk that future code reads the wrong source of
truth for onboarding state.

## Checklist Results

1. **Token rotation** — PASS. `refreshMutex` serializes the persistence step; the re-read-before-refresh pattern (`currentAccessToken != failedAccessToken`) prevents double-refresh. No credential logging found in auth code.
2. **Onboarding flag** — PARTIAL PASS. `OnboardingPreferences` interface is in `core/preferences/` with platform impls (DataStore on Android, NSUserDefaults on iOS). The flag is never derived from `TokenDto.onboardingCompleted` in any routing logic. However, `AuthInfo.onboardingCompleted` exists in the domain model and is mapped from the DTO, even though nothing in the presentation layer reads it. The field is unused but creates a confusing signal. See WARN-001.
3. **Session persistence** — PASS. `SessionManagerImpl.init` hydrates `_currentToken` from `SecureTokenStorage` on startup. `setSession`/`clearSession` are mutex-guarded writes to encrypted storage.
4. **Session inactivity expiry** — PASS. `TokenInterceptor.refreshTokens` calls `sessionManager.clearSession()` on refresh failure, which flips `isLoggedIn` to false and the root `snapshotFlow` collector routes to login.
5. **Data isolation** — PASS. No 403 handling in auth code. 404 is mapped to `NOT_FOUND` and treated as `UNAUTHORIZED` in the anti-enumeration block in `LoginViewModel`.
6. **Architecture compliance** — PASS. Domain layer (`auth/domain/`) imports only `core.domain.util`. Data layer depends on domain. ViewModels depend on `AuthRepository` and `OnboardingPreferences` interfaces. `TokenResponseDto` is `internal`. Mapper is an extension function.
7. **Result type usage** — PASS. All async returns use the project's `Result<T, DataError.Remote>` or `EmptyResult<DataError.Remote>`. `kotlin.Result` is absent.
8. **Coroutine correctness** — PASS. `withContext(dispatchers.io)` used in `AuthApiService`. `writeMutex` in `SessionManagerImpl` guards concurrent writes. No hardcoded `Dispatchers.*` in auth code.
9. **Error handling** — PASS. `UNAUTHORIZED`+`NOT_FOUND` collapsed to generic credential error in `LoginViewModel`. `CONFLICT` shows field-level error in `RegisterViewModel`. `BAD_REQUEST` shows invalid-token state in `ResetPasswordViewModel`. `ForgotPasswordViewModel` always shows success on `Result.Success` path.
10. **Security** — PARTIAL PASS. Refresh token encrypted at rest (AES-256 via Keystore on Android, Keychain on iOS). Access token never written to plaintext disk. No credential logging in auth code. `allowBackup=false` confirmed. HTTPS base URL confirmed. `FoldioPasswordTextField` used on all password inputs. One issue: `LogLevel.BODY` in `HttpClientFactory.kt` will log full request/response bodies in all builds — login and register request bodies contain plaintext passwords. See CRIT-001.
11. **Navigation** — PASS. `snapshotFlow { isLoggedIn }.drop(1)` used in `App.kt`. Auth graph routes match spec. `launchSingleTop = true` on session-triggered navigations. All routes are `@Serializable`.
12. **Koin DI graph** — PASS. `authModule` registered in `initKoin`. All 5 ViewModels registered. `ResetPasswordViewModel` uses `viewModel { params -> }`. `SessionManager`, `AuthRepository`, `AuthApiService`, `SecureTokenStorage`, `OnboardingPreferences` all bound. Platform modules provide platform-specific bindings.
13. **ObserveAsEvents pattern** — PASS. All screens use `ObserveAsEvents` for one-time events.
14. **State management** — PASS. State data classes use `val` fields. Actions are `sealed interface`. Events use `Channel<Event>()` + `receiveAsFlow()`.

## Critical Issues (MUST FIX before merge)

**[CRIT-001]** `HttpClientFactory.kt:47` — `LogLevel.BODY` logs full HTTP request and response bodies. The `POST /auth/login` and `POST /auth/register` bodies contain plaintext `email` and `password`. Ktor's default logger does redact the `Authorization` header, but it does NOT redact request bodies. In any build where Ktor logging output is visible (debug, CI, crash reporting integrations), this means credentials flow through the logger.

Fix: Change `level = LogLevel.BODY` to `LogLevel.HEADERS` for all builds, or conditionally set `LogLevel.NONE` in release and `LogLevel.HEADERS` (not BODY) in debug. If body logging is needed for non-auth endpoints, use a `filter` block to exclude `/auth/` paths:
```kotlin
install(Logging) {
    level = LogLevel.HEADERS
    // Never log bodies — auth endpoints contain plaintext credentials
}
```

## Non-critical Issues (SHOULD FIX)

**[WARN-001]** `AuthInfo.kt:7` and `AuthMapper.kt:14` — `AuthInfo.onboardingCompleted` exists in the domain model and is mapped from `TokenResponseDto.onboardingCompleted`, but nothing in the presentation layer reads this field. The actual onboarding gate in `App.kt` correctly reads `OnboardingPreferences.isOnboardingComplete()` (device-local). The dead field creates a risk: a future developer reading `AuthInfo` may conclude it is the right source of truth for routing and introduce a regression (the spec explicitly forbids deriving the device-local flag from the server value after reinstall).

Fix: Remove `onboardingCompleted` from `AuthInfo`, `AuthMapper`, and `TokenResponseDto`. If the server field is needed in a future server-driven flow, reintroduce it at that point with explicit documentation distinguishing it from the device-local flag.

**[WARN-002]** `AuthNavGraph.kt:22` — The `authNavGraph` registers `OnboardingRoute` inside the `AuthGraph` nested graph, but `AuthGraph` has `startDestination = LoginRoute`. When a first-time user needs onboarding, `App.kt` sets `startDestination = OnboardingRoute` on the root `NavHost` directly — this works but navigates to `OnboardingRoute` outside the `AuthGraph` wrapper, so `OnboardingRoute` is not a child of `AuthGraph` in the back-stack sense. This means `popUpTo(AuthGraph)` in the session-gate handler will not pop Onboarding if the user somehow ends up there after the graph is running. Low risk in Wave 1 since onboarding only runs once, but should be clarified with a comment or restructured so `startDestination` on `AuthGraph` is `OnboardingRoute` when onboarding is incomplete.

## Commendations

- The double-refresh prevention pattern in `TokenInterceptor` (re-read token after acquiring mutex, compare against `oldTokens?.accessToken`) is exactly correct and well-commented. This is a common source of bugs in token-interceptor implementations.
- `SessionManagerImpl` hydrating from encrypted storage in `init` before `isLoggedIn` is observed avoids the cold-start flash of "logged out" state. The fallback in `getAccessToken()` for the race between the `init` coroutine and the first Ktor request is also handled correctly.
- `ForgotPasswordViewModel` never surfaces a failure to the snackbar when `result.error` arrives — it only shows success. The spec requires this for anti-enumeration. The error path does pass failures through via `ShowError`, which is correct (network-down is a legitimate error to surface; only email-not-found should be hidden, and the backend already hides it by always returning 204).
- `AuthInfo.onboardingCompleted` is never read by any routing logic — the correct `OnboardingPreferences` source of truth is used exclusively.
- All platform-specific implementations (`SecureTokenStorage`, `OnboardingPreferencesImpl`) use `withContext(dispatchers.io)` to ensure main-safety of synchronous OS APIs (Keychain C interop, NSUserDefaults).
