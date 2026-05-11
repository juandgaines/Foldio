# External review intake — auth-zk stack (Phase 6c)

**Source:** GitHub PR review comments on PRs #36–#45 of the auth-zk retrofit.
**Track:** Upgrade (kmp-improvement-pipeline).
**Bucketed for:** fix-loop-1b (Phase 6d, Pattern C).
**Generated:** 2026-05-08.

This file replaces hand-eyeballed review-comment lists with a structured 4-bucket classification per Pattern C in `kmp-improvement-pipeline/examples/fix-loops.md`. The team lead has read every comment and approved the fix plan below.

## Summary

| Bucket | Count |
|---|---|
| `actionable-critical` | 5 |
| `actionable-minor` | 7 |
| `ambiguous` (escalated to user) | 2 |
| `dismiss-with-rationale` | 4 |
| **Total** | **18** |

## Actionable-critical findings

These block the next merge and are fixed in this fix-loop.

### EXT-004 — Argon2id KDF params persistence + master-key isolation

- **PR #38:** AuthRepositoryImpl.kt:128
- **Comment:** *"An in-memory separated container for master key shouldn't be the first option. Session manager in the other hand can receive this and split them in sensitive data to be stored in either KeyStore or Keychain and non-sensitive public data in argon2id in plain data storage."*
- **Source set:** commonMain (interface) + androidMain + iosMain (impls)
- **Bucket:** security + architecture
- **User-flagged priority:** **YES** — explicitly called out in the user's "address the suggestions about the argon parameters persistence" message.
- **Fix:**
  1. New commonMain interface `KdfParamsCache` (read/write/clear). Persists per-email `kdfFunction`, `kdfMemoryKb`, `kdfIterations`, `kdfParallelism`, `salt` — non-sensitive public data, plain on-device storage.
  2. Android actual: `DataStore<Preferences>`-backed.
  3. iOS actual: `NSUserDefaults` (suite-scoped, non-syncable).
  4. `AuthRepositoryImpl.login()` reads cache first; only hits `/auth/params` on cache miss or version mismatch.
  5. `AuthRepositoryImpl.register()` writes the fresh params to the cache on 202.
  6. `AuthRepositoryImpl.confirmPasswordChange()` invalidates the cache (salt rotates).
  7. `SessionManagerImpl.clearSession()` purges the cache for the current email so logout fully cleans up.
- **Owner:** shared-dev (commonMain + interface), android-dev (DataStore actual), ios-dev (NSUserDefaults actual).

### EXT-001 — Android `MasterKeyStore` uses raw `Dispatchers.Default`

- **PR #36:** MasterKeyStore.android.kt:49
- **Comment:** *"Instead of using Dispatchers.Default directly, we should use DispatcherProvider.default that already exists in the code injected in the constructor of MasterKeyStore."*
- **Source set:** androidMain
- **Bucket:** architecture (testability)
- **Fix:** inject `DispatcherProvider` into the Android `MasterKeyStore` constructor; replace every `Dispatchers.Default` / `Dispatchers.IO` site with the injected provider.
- **Owner:** android-dev.

### EXT-007 — iOS `MasterKeyStore` uses raw `Dispatchers.Default`

- **PR #38:** MasterKeyStore.ios.kt:78
- **Comment:** *"Insert also Dispatchers provider to avoid using Dispatcher.Default or Dispatchers.IO directly."*
- **Source set:** iosMain
- **Bucket:** architecture (testability)
- **Fix:** same shape as EXT-001 but for the iOS actual.
- **Owner:** ios-dev.

### EXT-009 — iOS `PasswordKdf` uses raw `Dispatchers.Default`

- **PR #38:** PasswordKdf.ios.kt:40
- **Comment:** *"same concept inject DispatcherProvider."*
- **Source set:** iosMain
- **Bucket:** architecture (testability)
- **Fix:** same shape as EXT-001/EXT-007.
- **Owner:** ios-dev.

### EXT-013 — Hardcoded UI placeholders bypass localisation

- **PR #40:** PasswordChangeScreen.kt:164 (and the pattern recurs in LoginScreen, RegisterScreen)
- **Comment:** *"String resources."*
- **Source set:** commonMain (presentation)
- **Bucket:** bugs (i18n / localisation)
- **Fix:** lift `placeholder = "••••••••"` and `placeholder = "your@email.com"` literals into Compose Resources string entries; reuse across the 3 affected screens.
- **Owner:** presentation-dev.

## Actionable-minor findings

Fixed alongside the criticals (low cost, high signal).

### EXT-005 — `AuthRepositoryImpl` should chain via `Result.map` / `Result.onSuccess`

- **PR #38:** AuthRepositoryImpl.kt:104, 145, 176, 203
- **Comment:** *"use the map function on the Result class."*
- **Source set:** commonMain
- **Bucket:** code-quality
- **Fix:** replace the 4 `when (result) { is Result.Success -> ... ; is Result.Failure -> ... }` ladders with `result.map { ... }` chains. Behavioural no-op.
- **Owner:** shared-dev.

### EXT-008 — iOS `MasterKeyStore` Logger should use the project abstraction

- **PR #38:** MasterKeyStore.ios.kt:78
- **Comment:** *"Logger should use the abstraction from previous prs."*
- **Source set:** iosMain
- **Bucket:** code-quality
- **Fix:** route `co.touchlab.kermit.Logger.withTag` calls through whatever core logger wrapper the rest of the codebase uses. Verify against existing platform code first.
- **Owner:** ios-dev.

### EXT-010 — `EmailVerifyScreen` `LaunchedEffect(Unit) { viewModel.onStart() }` should go through `viewModel::onAction`

- **PR #40:** EmailVerifyScreen.kt:80
- **Comment:** *"This action should be sent via viewModel::onAction."*
- **Source set:** commonMain (presentation)
- **Bucket:** code-quality (consistency with the rest of the action-routing model)
- **Fix:** add `EmailVerifyAction.OnStart`; route the `LaunchedEffect` through `onAction(OnStart)` instead of calling `viewModel.onStart()` directly. Aligns with the action-only-input rule on every other VM.
- **Owner:** presentation-dev.

### EXT-012 — `EmailVerifyViewModel.onStart()` should be `_state.onStart {}` + WhileSubscribed

- **PR #40:** EmailVerifyViewModel.kt:54, PasswordChangeViewModel.kt:60, PasswordChangeConfirmViewModel.kt:47
- **Comment:** *"Should this be better as an onStart in a flow when subscribed from the view with a mutableStateFlow?"*
- **Source set:** commonMain (presentation)
- **Bucket:** code-quality (idiomatic state initialisation)
- **Fix:** convert the imperative `onStart()` + `hasStarted` flag to `_state.onStart { initialiseLazily() }.stateIn(viewModelScope, WhileSubscribed(5_000), initialState)`. The `hasStarted` Boolean disappears.
- **Owner:** presentation-dev.

### EXT-015 — `BiometricUnlockViewModelTest` dispatcher setup should be a JUnit Rule

- **PR #41:** BiometricUnlockViewModelTest.kt:54
- **Comment:** *"We can make this a rule to reuse in other tests."*
- **Source set:** commonTest
- **Bucket:** code-quality (test infrastructure)
- **Fix:** lift the `Dispatchers.setMain(...)` / `resetMain()` boilerplate into a reusable `MainDispatcherRule` in `commonTest/.../testsupport/`. Apply to the 3 ViewModel tests that already declare it inline.
- **Owner:** presentation-dev.

## Ambiguous (escalated to user — fix-loop will continue with current default)

### EXT-002 — `AuthApiService` → `AuthService` interface + `KtorAuthApiService` impl

- **PR #38:** AuthApiService.kt:49 + 163
- **Comment:** *"We should use an abstraction with the services like AuthService and the implementation something like KtorAuthService"* + *"Same as other comments in latest prs we should use this with the normal httpClientExt classes and map according to the needs or responses of the endpoint itself."*
- **Status:** ESCALATED. Substantial rename + extract-interface + tear-up of every call site. The reviewer is correct stylistically (it matches the rest of the codebase's API service pattern) but it's not a security or correctness issue. Defer to a follow-up `feature/auth-api-service-rename` PR. Documented as DEV-008-PROPOSED in the fix-loop commit.

### EXT-016 — Migrate `BiometricUnlockViewModelTest` assertions to AssertK

- **PR #41:** BiometricUnlockViewModelTest.kt:69
- **Comment:** *"probably use assertK for more readable testing."*
- **Status:** ESCALATED. Adds a new test dependency and would touch every existing `kotlin.test.assertEquals` / `assertTrue` site if applied consistently. The reviewer's word "probably" is itself a hedge. Defer; the team lead can pick this up as a separate test-infra PR after the auth stack lands.

## Dismiss-with-rationale

### EXT-003 — `AuthRepositoryImpl(applicationScope)` should not have a default

- **PR #38:** AuthRepositoryImpl.kt:66
- **Comment:** *"No default, this should be injected."*
- **Status:** **ALREADY RESOLVED** in commit `c3c3734` (PR #42 fix-loop-1, addressing WARN-002 from the internal code-reviewer). The current `applicationScope: CoroutineScope` parameter has no default. The reviewer was looking at a stale view of the diff.

### EXT-006 — "What happened here? Why this is pending?"

- **PR #38:** AuthRepositoryImpl.kt:293
- **Status:** False positive. Line 293 is the doc comment above `currentUserEmail()` — there is no pending TODO, just a normal kdoc that explains the function. The reviewer likely confused a docstring with a TODO marker.

### EXT-011 — "Should biometric use the same mechanism like the session manager? or it has its own persistence?"

- **PR #40:** BiometricUnlockViewModel.kt:28
- **Status:** Question, not a finding. Answer: biometric is its own persistence mechanism (`MasterKeyStore.EnrolmentKind.BIOMETRIC`). After EXT-004 lands, the answer is: SessionManager persists tokens; `MasterKeyStore` persists the master key (under one of two enrolment kinds); `KdfParamsCache` persists Argon2id params. Three orthogonal stores, three different protection classes. Documented inline once EXT-004 ships.

### EXT-014 — `MasterKeyVault` should be backed by Android Keystore / iOS Keychain

- **PR #40:** MasterKeyVault.kt:23
- **Status:** **ALREADY RESOLVED** in fix-loop-2 (PR #44, commit `4f1c1db`). The master key now persists under `MasterKeyStore` (Keystore on Android, Keychain on iOS) with two enrolment kinds (DEVICE_CREDENTIAL silent + BIOMETRIC gated). `MasterKeyVault` remains the in-memory cache by intentional design — the on-disk authoritative copy is `MasterKeyStore`. The reviewer's point is valid against the original PR #36 design but is already implemented in the stack head.

## Hard rule reminders for the fix agents

Every fix-loop-1b dispatch enforces these (per `kmp-improvement-pipeline` rule 9 + Pattern C deny-list):

1. Never modify `**/test/**`, `.github/**`, `CLAUDE.md`, `docs/decisions/**`, `docs/deviations/**`, `.claude/**`, or security-sensitive files. If a finding asks you to, STOP and escalate — it's a classifier leak.
2. Never weaken or delete assertions in existing tests.
3. Never introduce new DEV-NNN entries without explicit user approval (rule 9).
4. Never skip git hooks (no `--no-verify`).

## Verification protocol after fix-loop-1b

1. `./gradlew :androidApp:assembleDebug :composeApp:compileTestKotlinIosSimulatorArm64 :androidApp:testDebugUnitTest`
2. `./gradlew :androidApp:validateDebugScreenshotTest`
3. Re-dispatch `code-reviewer` solo, scoped to the diff (one retry max if NEW issues surface — Pattern C cap).
4. Phase 7 (acceptance-verifier) re-runs against current HEAD.

## Approval

Team-lead approved fix plan: ✅ proceed with EXT-001, EXT-004, EXT-005, EXT-007, EXT-008, EXT-009, EXT-010, EXT-012, EXT-013, EXT-015. EXT-002 and EXT-016 escalated to follow-up tickets. EXT-003, EXT-006, EXT-011, EXT-014 dismissed.
