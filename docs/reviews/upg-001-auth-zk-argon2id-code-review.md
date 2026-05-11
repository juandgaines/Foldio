# Code Review: UPG-001-auth-zk-argon2id

**Reviewer:** code-reviewer
**Status:** PASS WITH ISSUES
**Reviewed:** commits 280f1d5 through 64df3e4 on `feature/auth-zk-argon2id`

---

## Summary

The UPG-001 ZK/Argon2id retrofit is structurally sound. Clean architecture boundaries are
respected throughout: domain primitives live in `core/domain/crypto/`, the repository hides
all ZK orchestration behind the `AuthRepository` interface, and ViewModels never import data
types or navigation Route classes. The crypto implementation (Argon2id via BouncyCastle on
Android, libsodium on iOS) and the AES-256-GCM wrap/unwrap are correct, the 60-byte blob
layout is consistent across both platforms, and the `MasterKeyVault` / `MasterKeyStore`
lifecycle semantics are well-defined and consistently enforced.

Issues requiring attention before merge: two criticals and one code-correctable UX bug
surfaced by the parallel design audit. The most impactful critical is `currentUserEmail()`
in `AuthRepositoryImpl` hardcoded to return `null`, making `changePassword()` always
short-circuit before any network call. The second critical is `TokenInterceptorTest` covering
deleted endpoints. The design-audit UX bug (`PasswordChangeScreen` Pending-stage CTA labels
"Back to sign in" but routes to Settings) is a one-line code fix. Warnings cover
`MasterKeyStore` not being cleared inside `clearSession()` and a dispatcher mismatch in the
repo's test-facing fallback scope.

---

## Critical Issues (MUST FIX before merge)

- **[CRIT-001]** `AuthRepositoryImpl.kt:293` — `currentUserEmail()` always returns `null`.

  The function body is:
  ```kotlin
  private suspend fun currentUserEmail(): String? = null
  ```
  `changePassword()` calls it at line 197 and returns `AuthError.InvalidCredentials`
  immediately when it is null:
  ```kotlin
  val email = currentUserEmail()
      ?: return Result.Failure(AuthError.InvalidCredentials)
  ```
  This means **`POST /auth/password-change` is never reached**. The test suite in
  `AuthRepositoryImplTest` does not cover `changePassword()` (no test method exists for it),
  so the gap is not caught. The KDoc acknowledges this is a known follow-up ("A follow-up
  will persist the email…"), but the PR comment in `PasswordChangeViewModel.kt:40-42` says
  the placeholder "until shared-dev-r2 lands" — it did land in this same branch. The
  implementation must be completed before merge.

  **Suggested fix:** Persist the user's email in `SecureTokenStore` / `SessionManager` on
  login (alongside the access/refresh token), then read it here. Alternatively, have
  `PasswordChangeViewModel` supply the email to the repository call (since it is available
  from user input or a stored session field); the VM currently shows an email field for the
  user's current password, so the email could be passed in from Settings.

- **[CRIT-002]** `TokenInterceptorTest.kt:258-271` — "auth routes do not carry a Bearer
  header" test covers stale endpoints.

  The test exercises five paths:
  ```
  /auth/login
  /auth/register
  /auth/refresh
  /auth/password-reset/request    ← deleted in this PR
  /auth/password-reset/confirm    ← deleted in this PR
  ```
  The two password-reset paths no longer exist. The new `/auth/password-change` and
  `/auth/password-change/confirm` paths are not tested. This matters because
  `changePassword()` explicitly sets `Authorization: Bearer <accessToken>` via the `builder`
  parameter even though the route is under `/auth/`. The `sendWithoutRequest` filter in
  the interceptor suppresses the interceptor-attached header for `/auth/` routes, but the
  explicit header set in `AuthApiService.changePassword()` bypasses that — which is
  intentional (the endpoint requires an authenticated session). The test, however, should
  be updated to reflect the current endpoints so the invariant is documented. This commit
  message for `d359b6c` claims "update auth-layer tests for the ZK contract" but does not
  justify leaving the stale URL strings — this falls under the rule-11 test modification
  check.

  **Suggested fix:** Replace the stale endpoint strings in the bearer-header test with the
  active set: `/auth/params`, `/auth/register`, `/auth/verify`, `/auth/verify/resend`,
  `/auth/login`, `/auth/refresh`, `/auth/logout`. Add a separate test that asserts the
  explicit `Authorization` header IS present on `/auth/password-change` (it is intentionally
  set by the caller, not the interceptor).

---

## Warnings (SHOULD FIX, non-blocking)

- **[WARN-001]** `SessionManagerImpl.kt:85-99` — `clearSession()` clears `MasterKeyVault`
  but does NOT clear `MasterKeyStore` (the biometric-wrapped blob).

  The comment at line 90 delegates `MasterKeyStore.clear()` to the call sites
  (`AuthRepositoryImpl.logout()`, `confirmPasswordChange()`, `TokenInterceptor`). This is
  intentional and documented, but it creates a latent risk: if a future code path calls
  `sessionManager.clearSession()` directly (e.g. an SSE `SESSION_REVOKED` handler in Wave
  3, or a future logout-all-devices feature) without first calling `masterKeyStore.clear()`,
  the biometric-wrapped key survives and the next cold start will offer biometric unlock for
  a session that no longer has valid tokens — resulting in a masterKey in the vault but a
  401 on the first API call.

  The pattern that `clearSession()` clears the vault but not the store is asymmetric. Either:
  (a) move `MasterKeyStore.clear()` into `SessionManagerImpl.clearSession()` (requires
  injecting `MasterKeyStore` into `SessionManagerImpl`; feasible since both are singletons),
  or (b) document the invariant more visibly at the `SessionManager` interface contract so
  future SSE/logout call sites cannot miss it.

- **[WARN-002]** `AuthRepositoryImpl.kt:64-67` — fallback `applicationScope` constructed
  inline with a hardcoded `Dispatchers.Default`.

  ```kotlin
  private val applicationScope: CoroutineScope =
      CoroutineScope(SupervisorJob() + Dispatchers.Default),
  ```
  This scope is the default parameter value. In production Koin wiring it is always
  overridden (via `ApplicationScopeQualifier`), but in tests the repository is constructed
  without passing `applicationScope`, so tests exercise the inline scope — which uses
  `Dispatchers.Default` rather than `TestCoroutineDispatcher`. The current tests use
  `runTest` + `UnconfinedTestDispatcher` and the `async.await()` in `logout()` still
  resolves correctly under test, so this is not failing now, but it introduces a subtle
  dispatcher mismatch that could cause intermittent test hangs if `logout()` tests are ever
  run with a controlled scheduler.

  **Suggested fix:** Remove the default parameter, always require `applicationScope` in the
  constructor, and update `AuthRepositoryImplTest` to supply
  `CoroutineScope(UnconfinedTestDispatcher(testScheduler))`.

- **[WARN-003]** `AuthApiService.kt:44-45` — comment at line 44 says refresh + logout "will
  be migrated to auth-aware helpers in a follow-up commit when the interceptor branches on
  `DataError.Auth.*`" — but the interceptor already does branch on `DataError.Auth.*` in
  this PR (`TokenInterceptor.kt:131-136`).

  Specifically, `refreshToken()` uses `postAuth` (which does parse `ApiErrorDto`), so the
  comment is out of date. `logout()` uses `postEmpty` (which does not parse `ApiErrorDto`),
  but logout only returns `DataError.Remote` anyway and the typed auth errors are never
  meaningful there — so that half of the comment is correct. Update the KDoc to remove the
  "follow-up" note for refresh and clarify that logout intentionally stays on the plain
  helper.

- **[WARN-004]** `MasterKeyStore.android.kt:79-85` — `unwrap()` uses `postAuth`-pattern
  pattern **not applicable here; noting a different concern**: after biometric authentication
  succeeds (line 112, `authenticatedCipher`), `doFinal(ctAndTag)` may throw an
  `AEADBadTagException` if the ciphertext was tampered. That exception propagates up as a
  raw `javax.crypto.AEADBadTagException` rather than being mapped to
  `BiometricUnwrapException(KEY_INVALIDATED)`. Callers catch `BiometricUnwrapException`
  specifically; any `AEADBadTagException` will therefore bypass the error-branch logic in
  `BiometricUnlockViewModel` and surface as `_: Throwable` in the generic catch. The user
  sees `biometric_unlock_failed` (correct UX, not a crash), but the failure reason is
  silently promoted from `KEY_INVALIDATED` to `UNKNOWN`. Low-severity in production, but
  worth fixing for diagnostic clarity.

  **Suggested fix:** Wrap `authenticatedCipher.doFinal(ctAndTag)` in a try-catch for
  `Exception` and map any AEADBadTagException to `BiometricUnwrapException(KEY_INVALIDATED)`.

---

## Design Audit Cross-Cutting Findings

The following findings were surfaced by `designer-upg001` during the Phase 6 parallel design
audit. Included here because DESIGN-WARN-001 is a code-correctable UX bug; the rest are
DS-cleanup notes with no architecture impact.

- **[DESIGN-WARN-001]** `PasswordChangeScreen.kt:287-288` — **String resource mismatch in
  Pending-stage CTA (UX bug).**

  ```kotlin
  FoldioPrimaryButton(
      text = stringResource(Res.string.email_verify_back_to_login),    // renders "Back to sign in"
      onClick = { onAction(PasswordChangeAction.OnBackToSettingsClick) } // routes to Settings
  )
  ```
  The label says "Back to sign in" but the click handler dispatches `OnBackToSettingsClick`,
  which emits `PasswordChangeEvent.NavigateToSettings` and calls `navController.navigateUp()`
  back to Settings. The user is shown a label that promises Login and gets Settings. GAP-B
  specifies the Pending/success state should route to Login; this CTA should route there too
  and the existing string resource is then correct.

  **Suggested fix:** Replace `OnBackToSettingsClick` with a `NavigateToLogin`-emitting action
  in `PendingContent`, or swap the string to a `password_change_back_to_settings` resource if
  Settings routing is intentional. The ViewModel already emits `NavigateToLogin` from other
  `onAction` paths, so wiring it from `PendingContent` is a one-line change.

- **[DESIGN-NOTE-001]** `PasswordChangeScreen.kt:250-263`, `BiometricUnlockScreen.kt:87-100`,
  `EmailVerifyScreen.kt:350-369`, `PasswordChangeConfirmScreen.kt:222-241` — **76dp icon-plate
  `Box` duplicated 4×.**
  Same 76dp size / 22dp corner radius / configurable icon pattern in all four screens, each
  as a private composable or inline block. DS-promotion candidate (`FoldioIconPlate`); not
  blocking. Log as tech debt.

- **[DESIGN-NOTE-002]** `PasswordChangeScreen.kt:212-220`, `BiometricUnlockScreen.kt:123-132` —
  **Offline/error state uses plain `Text`, not `FoldioInlineErrorBanner`.**
  Same pattern as the pre-existing LoginScreen / RegisterScreen (tracked in DEV-005). Not a
  UPG-001 regression.

---

## Notes / Questions

- **[NOTE-001]** `AuthRepositoryImpl.kt` — the `async.await()` pattern in `logout()` (line
  252) wraps the entire body of logout in `applicationScope.async { ... }.await()`. This
  ensures the logout sequence is not cancelled by caller-scope teardown. The pattern is
  correct but unusual — most other repositories would use
  `applicationScope.launch { ... }` with a Deferred or a shared result mechanism. The
  current implementation works correctly and is well-commented; flagging for awareness only.

- **[NOTE-002]** `IosMasterKeyStore.kt:93-127` — `hasEnrolledKey()` sets
  `interactionNotAllowed = true` on the `LAContext` to check presence without prompting.
  The comment at line 119 hardcodes `-25308` for `errSecInteractionNotAllowed` because the
  constant is not exposed by the K/N Security bindings. This is a safe workaround (the
  OSStatus value is stable as an Apple platform constant), but it should be verified against
  the Security framework header if/when the binding becomes available.

- **[NOTE-003]** `PasswordChangeViewModel.kt:39-42` — the KDoc comment says "NOTE: this
  VM currently calls `AuthRepository.confirmPasswordReset` as a placeholder…" This appears
  to be stale — the VM actually calls `authRepository.changePassword()` at line 157, which
  is the correct UPG-001 method. The stale note should be removed to avoid confusion in
  future readers.

- **[NOTE-004]** `TokenInterceptorTest.kt` — the test `refresh failure clears session and
  propagates original 401` at line 201 stubs `FakeRefreshService` with
  `DataError.Remote.UNAUTHORIZED` (not a typed `AuthError`). This means the interceptor's
  `else -> SessionEvent.TokenInvalid` branch is exercised. A companion test for the
  `DataError.Remote.UNAUTHORIZED` fallback is useful, but it is worth noting that the
  real `refreshToken()` call via `postAuth` will always return one of the typed variants
  (TokenReuse, InactivityExpired, TokenExpired, TokenInvalid) for a 401 — never the raw
  `DataError.Remote.UNAUTHORIZED`. This test covers a path that can't occur in production
  but is still a valid defensive test; no action required.

- **[NOTE-005]** `SessionEvent.kt:41` — `SessionEventBus` uses `extraBufferCapacity = 1`,
  which means a second rapid event can overwrite the first if the consumer hasn't collected
  yet. The comment correctly documents this trade-off. Flagging that the Token-reuse +
  Logout sequence on `confirmPasswordChange` (which calls `clearSession()` which internally
  calls `masterKeyVault.clear()` but emits no `SessionEvent`) means the bus is quiet on
  the confirm path — which is correct, since the navigation to Login is driven by the
  `PasswordChangeConfirmEvent.NavigateToLogin` channel event, not the session bus.

---

## Spec Compliance (UPG-001 AC Table)

| AC | Status | Evidence / Notes |
|---|---|---|
| UPG-001-001 | PASS | `PasswordKdfTest` determinism test; `derive()` in both actuals is pure |
| UPG-001-002 | PASS | `forWrappingKey()` XOR-flips byte[0]; `PasswordKdfTest` hamming-distance > 100 asserted |
| UPG-001-003 | PASS | `generateSalt()` test in PasswordKdfTest; uses `SecureRandom` / `randombytes_buf` |
| UPG-001-004 | PASS | `KdfParams.MEMORY_KB=65536`, `ITERATIONS=3`, `PARALLELISM=1`, `OUTPUT_BYTES=32`; enforced in `toKdfParams()` |
| UPG-001-005 | PASS | Wrap/unwrap round-trip + 60-byte layout enforced by `WrappedMasterKey(bytes)` init block; tamper-detection test passes |
| UPG-001-006 | PASS | Both actuals use `withContext(Dispatchers.Default)` inside `derive()` |
| UPG-001-007 | PASS | `RegisterRequestDto` contains `authKey`, `salt`, `kdfFunction`, `kdfMemoryKb`, `kdfIterations`, `kdfParallelism`, `wrappedMasterKey`; no `password` field |
| UPG-001-008 | PASS | `RegisterViewModel` routes to `RegisterEvent.NavigateToEmailVerify(email)` on `PendingVerification` |
| UPG-001-009 | PASS | Server returns `AUTH_INVALID_CREDENTIALS` for pending accounts; same typed error mapped uniformly |
| UPG-001-010 | PASS | `AuthDeepLinkRouter` with `replay=1`; `App.kt` collector navigates to `EmailVerifyRoute(token=link.token)` |
| UPG-001-011 | PASS | `EmailVerifyViewModel` sets `Stage.Error` on `VerificationTokenInvalid`; state exposes Resend button |
| UPG-001-012 | PASS | `resendVerification()` returns success regardless of server state; UI emits `ResendConfirmed` either way |
| UPG-001-013 | PASS | `isResending || isResendOnCooldown` guard in `EmailVerifyViewModel.resend()`; 30-second delay after success |
| UPG-001-014 | PASS | `AUTH_KDF_MISMATCH` maps to `AuthError.KdfMismatch` in `ApiErrorParser.toAuthDataError()` |
| UPG-001-015 | PASS | `AUTH_EMAIL_CONFLICT` → `AuthError.EmailConflict`; `RegisterViewModel` shows `error_email_already_registered` with login link |
| UPG-001-016 | PASS | `AuthRepositoryImpl.login()` calls `getAuthParams()` before `loginZk()` |
| UPG-001-017 | PASS | `LoginRequestDto` contains `email` and `authKey` only; no `password` field |
| UPG-001-018 | PASS | `unwrapMasterKey()` called with server-returned `wrappedMasterKey`; `masterKeyVault.set(masterKey)` follows on success |
| UPG-001-019 | PASS | `AuthError.InvalidCredentials` → `error_invalid_credentials`; same string for all three failure modes (LoginViewModel.handleLoginFailure) |
| UPG-001-020 | PASS | Login failure branches do NOT call `masterKeyVault.set()` or `sessionManager.setSession()`; vault and tokens remain empty |
| UPG-001-021 | PASS | `isLoading = true, showKdfProgressLabel = true` set before `authRepository.login()` call |
| UPG-001-022 | PASS | `InMemoryMasterKeyVault` holds `MasterKey` only in-memory; `MasterKeyStore` stores only the GCM-encrypted blob (60 bytes); raw master-key bytes never appear in DataStore / Keychain / files |
| UPG-001-023 | PASS | `SessionManagerImpl.clearSession()` calls `masterKeyVault.clear()`; logout path calls `masterKeyVault.clear()` before `clearSession()` |
| UPG-001-024 | PASS | `SessionManagerImpl.clearSession()` calls `masterKeyVault.clear()` |
| UPG-001-025 | PASS | `TokenInterceptor` on `TokenReuse` calls `masterKeyStore.clear()` then `sessionManager.clearSession()` (which clears vault) |
| UPG-001-026 | PASS | Same interceptor path for `InactivityExpired` |
| UPG-001-027 | SHOULD | `LoginViewModel.handleLoginSuccess()` checks `isBiometricAvailable() && !hasEnrolledKey()`; shows `showBiometricEnrolmentPrompt` |
| UPG-001-028 | PASS | `AndroidMasterKeyStore.enroll()` encrypts under biometric-gated Keystore key, writes GCM blob to file; iOS does `SecItemAdd` with `kSecAccessControlBiometryCurrentSet` |
| UPG-001-029 | SHOULD | `MainViewModel` routes `LoggedInLocked + hasBiometricEnrolment` → `BiometricUnlockRoute` |
| UPG-001-030 | PASS | `BiometricUnlockViewModel.unlock()` calls `masterKeyStore.unwrap()` then `masterKeyVault.set(masterKey)` |
| UPG-001-031 | PASS | `BiometricUnlockScreen` offers "Use password" button → `BiometricUnlockEvent.NavigateToLogin` → LoginRoute |
| UPG-001-032 | SHOULD | Declining enrolment in `LoginViewModel.OnDismissBiometricPrompt` emits `LoginSuccess` without enrolling |
| UPG-001-033 | PASS | Android: `android:allowBackup="false"` in manifest; iOS: `kSecAttrSynchronizable=false` + `kSecAttrAccessibleWhenUnlockedThisDeviceOnly` in `IosMasterKeyStore.enroll()` |
| UPG-001-034 | PASS | `isBiometricAvailable()` checked before showing prompt; `LoginViewModel` guards the enrolment branch |
| UPG-001-035 | SHOULD | Not visible in current Settings implementation; deferred to settings wave |
| UPG-001-036 | PASS | `changePassword()` requires `sessionManager.getAccessToken()` and explicitly attaches `Authorization: Bearer` header |
| UPG-001-037 | PASS | `PasswordChangeRequestDto` contains `oldAuthKey`, `newAuthKey`, `newSalt`, `newKdf*`, `newWrappedMasterKey`; no `password` field |
| UPG-001-038 | PASS | On `Result.Success`, `PasswordChangeViewModel` sets `stage = Stage.Pending` |
| UPG-001-039 | SHOULD | Server-side TTL + supersede behavior; client allows re-submission |
| UPG-001-040 | PASS | `AuthError.InvalidCredentials` on phase 1 → `currentPasswordError = error_current_password_incorrect` |
| UPG-001-041 | PASS | `confirmPasswordChange()` sends `{token}` only via `postEmptyAuth`; no Bearer header |
| UPG-001-042 | PASS | `confirmPasswordChange()` on success calls `masterKeyVault.clear()`, `masterKeyStore.clear()`, `sessionManager.clearSession()`; `PasswordChangeConfirmViewModel` emits `NavigateToLogin` |
| UPG-001-043 | PASS | `AuthError.InvalidPasswordChangeToken` → `Stage.InvalidToken` with "request new link" action |
| UPG-001-044 | PASS | `PasswordChangeConfirmViewModel.confirm()` checks `token?.takeIf { it.isNotBlank() }`; returns `Stage.InvalidToken` without an API call |
| UPG-001-045 | PASS | `!passwordsMatch` guard in `PasswordChangeViewModel.submit()` before network call |
| UPG-001-046 | PASS | `currentPassword.isBlank()` guard in `submit()`; `isFormValid` gate on CTA |
| UPG-001-047 | PASS | `AuthValidator.evaluatePasswordRules()` applied to `newPassword` in `PasswordChangeViewModel`; same 5 rules as register |
| UPG-001-048 | PASS | `AUTH_TOKEN_REUSE` mapped to `AuthError.TokenReuse`; interceptor branches to `SessionEvent.TokenReuse` |
| UPG-001-049 | PASS | `SessionEvent.TokenReuse` → `Res.string.error_auth_token_reuse` snackbar in `App.kt` |
| UPG-001-050 | PASS | Background refresh producing `AUTH_TOKEN_REUSE` follows the same interceptor path; no crash path visible |
| UPG-001-051 | PASS | `AUTH_KDF_MISMATCH` → `AuthError.KdfMismatch` in `ApiErrorParser.toAuthDataError()` |
| UPG-001-052 | PASS | `AUTH_INVALID_CREDENTIALS` → `AuthError.InvalidCredentials`; VM surfaces `error_invalid_credentials` |
| UPG-001-053 | PASS | `AUTH_VERIFICATION_TOKEN_INVALID` → `AuthError.VerificationTokenInvalid` |
| UPG-001-054 | PASS | `AUTH_TOKEN_EXPIRED` → `AuthError.TokenExpired`; interceptor emits `SessionEvent.TokenExpired` → `error_unauthorized` snackbar |
| UPG-001-055 | PASS | `AUTH_INACTIVITY_EXPIRED` → `AuthError.InactivityExpired`; interceptor emits `SessionEvent.InactivityExpired` → `error_auth_inactivity_expired` snackbar |
| UPG-001-056 | PASS | `AUTH_TOKEN_REUSE` → `AuthError.TokenReuse`; see UPG-001-048 |
| UPG-001-057 | PASS | `INVALID_PASSWORD_CHANGE_TOKEN` → `AuthError.InvalidPasswordChangeToken` |
| UPG-001-058 | PASS | `VALIDATION_ERROR` → `AuthError.ValidationError(fieldErrors=details.orEmpty(), message=message)` |
| UPG-001-059 | PASS | `safeAuthCall` / `safeAuthCallEmpty` only attempt `tryParseApiErrorDto()` for status in 400..499; 5xx maps directly via `toRemoteError()` |
| UPG-001-060 | PASS | Server-side behavior; client uses whatever salt the server returns |
| UPG-001-061 | PASS | `error_invalid_credentials` string resource shared across `InvalidCredentials`, `UNAUTHORIZED`, `NOT_FOUND` in `LoginViewModel.handleLoginFailure()` |
| UPG-001-062 | PASS | `resendVerification()` always calls `ResendConfirmed` event regardless of server response; same UI message shown |
| UPG-001-063 | PASS | `RATE_LIMITED` → `AuthError.RateLimited(retryAfterSeconds)` carrying `Retry-After` header value |
| UPG-001-064 | SHOULD | `AuthErrorToUiText` renders countdown when `retryAfterSeconds != null` |
| UPG-001-065 | PASS | Rate-limit message for confirm-change is generic (client doesn't know the email at this point) |
| UPG-001-066 | PASS | `auth/presentation/passwordreset/` directory does not exist on HEAD |
| UPG-001-067 | PASS | Same — ResetPassword* files absent |
| UPG-001-068 | PASS | `AuthNavGraph.kt` contains no `ForgotPasswordRoute` or `ResetPasswordRoute` composables |
| UPG-001-069 | PASS | `PasswordResetRequestDto.kt` and `PasswordResetConfirmRequest.kt` absent from `auth/data/dto/` |
| UPG-001-070 | PASS | `AuthRepository` interface has no `requestPasswordReset` or `confirmPasswordReset` method |

**Overall AC result: 67 PASS, 5 SHOULD (expected deferred), 0 FAIL on spec compliance
— except UPG-001-036/-037/-038 are effectively FAIL in practice due to CRIT-001
(`currentUserEmail()` always returns null).**

---

## Architecture Compliance

| Check | Result | Notes |
|---|---|---|
| Domain layer zero platform imports | PASS | `core/domain/crypto/*.kt` imports only `kotlinx.coroutines`; no Ktor / Room / Android / iOS |
| Data layer DTO boundary | PASS | Mappers exist at repository boundary; DTOs never escape `auth/data/` |
| Presentation depends on domain interfaces | PASS | All VMs depend on `AuthRepository`, `MasterKeyVault`, `MasterKeyStore` interfaces |
| No cross-feature imports outside core/ | PASS | No non-auth feature imports observed |
| DI wiring uses interfaces | PASS | `single<MasterKeyVault> { InMemoryMasterKeyVault() }`, `single<MasterKeyStore> { AndroidMasterKeyStore(...) }`, `single<AuthRepository> { AuthRepositoryImpl(...) }` |
| MVVM 5-file pattern | PASS | All 5 new screens have State, Action, Event, ViewModel, Screen |
| ViewModel uses `StateFlow<State>` | PASS | No LiveData or `mutableStateOf` in VMs |
| One-time events use `Channel` + `receiveAsFlow()` | PASS | All event channels follow pattern |
| Actions are sealed interface | PASS | All action types are sealed |
| Screen composable stateless | NEEDS VERIFY | Not read in full; screens receive state + dispatch actions; deferred to designer audit |
| `Result<D, E>` (project type, not kotlin.Result) | PASS | All return types use project `Result` |
| Network calls via `safeAuthCall` / `safeAuthCallEmpty` | PASS | All new auth API methods use these |
| Errors mapped to `DataError` sealed hierarchy | PASS | `AuthError` implements `DataError`; all typed codes present |
| No `runBlocking` in production code | PASS | Not observed |
| DispatcherProvider used (no hardcoded dispatchers in ViewModel layer) | PASS | VMs use `viewModelScope`; KDF actuals use `withContext(Dispatchers.Default)` (acceptable for crypto) |
| ViewModels do NOT import Route classes | PASS | No navigation imports in any ViewModel |
| Route extracted at composable layer | PASS | `backStackEntry.toRoute<>()` in `AuthNavGraph.kt`; primitives passed via `parametersOf` |
| No `savedStateHandle.get<String>()` fallbacks | PASS | Pattern not used; primitives passed via Koin |

---

## Security Review

| Check | Result | Notes |
|---|---|---|
| Master key never written to disk in plaintext | PASS | `MasterKeyVault` is in-memory only; `MasterKeyStore` stores AES-GCM encrypted blob |
| Argon2id params match canonical set | PASS | `kdfMemoryKb=65536`, `kdfIterations=3`, `kdfParallelism=1`, `outputBytes=32` |
| Domain separation between authKey + wrappingKey | PASS | `forWrappingKey()` XOR-flips salt byte[0]; cryptographically sound |
| Mutex-serialized 401 refresh | PASS | `refreshMutex.withLock { }` in `installTokenInterceptor`; Ktor internal lock handles concurrency |
| Keystore (Android) — `setUserAuthenticationRequired = true` | PASS | `createBiometricKey()` sets this; also `setUserAuthenticationParameters(0, AUTH_BIOMETRIC_STRONG)` on API 30+ |
| BIOMETRIC_STRONG only | PASS | `BIOMETRIC_STRONG` in both `isBiometricAvailable()` and `PromptInfo.Builder().setAllowedAuthenticators(BIOMETRIC_STRONG)` |
| StrongBox preferred | PASS | `setIsStrongBoxBacked(true)` attempted with silent fallback |
| Keychain (iOS) — `kSecAttrAccessibleWhenUnlockedThisDeviceOnly` | PASS | Set in `IosMasterKeyStore.enroll()` |
| Keychain (iOS) — `kSecAttrSynchronizable = false` | PASS | `kCFBooleanFalse` set explicitly |
| iOS biometric gate — `.biometryCurrentSet` | PASS | `kSecAccessControlBiometryCurrentSet` so enrolment changes invalidate the key |
| AES-256-GCM 60-byte format consistent across platforms | PASS | Both platforms produce `[12B IV][32B CT][16B tag]` = 60 bytes; layout constants shared via `WrappedMasterKey` companion |
| No credentials or secrets in source | PASS | No API keys, passwords, or secrets observed |
| Sensitive data not logged | PASS | `MasterKey.toString()` returns `"MasterKey(<redacted>)"`; no log calls with key material observed |
| CRIT-001 indirect security note | NOTE | `currentUserEmail()` returning null means `changePassword()` never reaches the network; this is a correctness bug, not a security regression |

---

## Commendations

- **Domain primitives design:** `MasterKey`, `WrappedMasterKey`, `KdfParams` are well-typed
  value objects with defensive copies, constant-time equality on `MasterKey`, and `toString()`
  redaction. This is the correct approach for sensitive material.

- **`PasswordKdf` platform actuals:** Both Android (BouncyCastle) and iOS (libsodium) actuals
  are thorough: intermediate sensitive buffers zeroed in `finally` blocks where possible,
  background dispatch enforced, `sodium_init()` return-code checked.

- **`InMemoryMasterKeyVault`:** The `StateFlow`-backed implementation exposes `isUnlocked` as
  a reactive observable, which enables the `MainViewModel` cold-start gate to compose
  reactively without polling. Clean design.

- **Test coverage:** The `TokenInterceptorTest` covering concurrent-401 coalescing (one
  refresh despite N waiters) and the new typed-event tests (`TokenReuse`, `InactivityExpired`,
  `TokenExpired`) are exactly the right tests for the highest-risk component. `PasswordKdfTest`
  covering determinism, domain separation, and GCM tamper detection is comprehensive.

- **Navigation architecture:** Route primitives passed via `parametersOf`, VMs constructed
  from primitives — no Route class imports in any ViewModel. Matches the ADR-003 pattern
  perfectly.

- **SessionEventBus + snackbar wiring:** `App.kt` correctly subscribes to the bus before any
  navigation happens (`LaunchedEffect(sessionEventBus)`) and renders the appropriate security
  vs. inactivity vs. generic messages. The `TokenReuse` path is distinct and tested.

---

## Recommended Verdict

**PASS WITH ISSUES** — Two critical issues must be fixed before merge:

1. **CRIT-001**: `currentUserEmail()` returning null silently breaks the password-change
   flow end-to-end. This must be implemented (email persistence in `SessionManager`) before
   UPG-001-036/-037/-038 can be considered passing.

2. **CRIT-002**: The "auth routes do not carry a Bearer header" test references deleted
   endpoints. Update the test to reflect the current endpoint set and add a test for the
   intentional explicit header on `/auth/password-change`.

Warnings WARN-001 through WARN-004 should be addressed in the same PR or as immediate
follow-ups. WARN-001 (MasterKeyStore not cleared in clearSession) is the most consequential
for future Wave 3 SSE work.
