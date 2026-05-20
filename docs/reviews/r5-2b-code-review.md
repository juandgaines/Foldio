# Code Review: R5.2b — MasterKey Worker-accessible slot

**Branch:** `feature/r5-2b-worker-key-slot`  
**Commits:** `c0324cb`..`1de3b15` (5 commits)  
**Reviewer:** code-reviewer agent  
**Date:** 2026-05-20

---

## Summary

**APPROVE WITH FINDINGS.** The core ADR-011 design is sound — both platform actuals set the correct accessibility class for the Worker slot, all 5 mandated `clearWorkerKey()` pairing sites in `AuthRepositoryImpl`, `TokenRefresher`, and `MainViewModel` are present and correct. One security issue requires a fix before merge: `BiometricUnlockViewModel.OnSignInDifferentAccountClick` calls `masterKeyStore.clear()` but omits `clearWorkerKey()`, leaving the Worker slot populated when a user switches accounts. One non-security correctness issue in the same file (`enrollWorkerKey` is non-fatal everywhere except `unlockWithBiometric`) is a should-fix. Everything else in the PR is clean.

---

## Required fixes

### RF-001 — `BiometricUnlockViewModel.OnSignInDifferentAccountClick` omits `clearWorkerKey()` [Security]

**File:** `composeApp/src/commonMain/kotlin/com/plcoding/foldio/auth/presentation/biometric/BiometricUnlockViewModel.kt:68-77`

**Problem:** The "Sign in to a different account" handler clears the foreground vault and the foreground Keystore/Keychain enrolment slot via `masterKeyStore.clear()`, then calls `sessionManager.clearSession()` — but it does NOT call `masterKeyStore.clearWorkerKey()`. The Worker slot (`foldio_worker_master_key` alias / `worker.masterKey` Keychain item) survives the account switch.

ADR-011 §Consequences states: "Logout MUST clear the slot synchronously. Failure to clear is a real security leak." Account switching is semantically equivalent to logout — the current user's session is being abandoned. Leaving the Worker slot populated means that a background upload scheduled under the prior session can still decrypt content after the user has signed in as a different account.

**Fix:** Add `runCatching { masterKeyStore.clearWorkerKey() }` immediately after `runCatching { masterKeyStore.clear() }`:

```kotlin
BiometricUnlockAction.OnSignInDifferentAccountClick -> {
    viewModelScope.launch {
        masterKeyVault.clear()
        runCatching { masterKeyStore.clear() }
        runCatching { masterKeyStore.clearWorkerKey() }  // ADD THIS
        runCatching { sessionManager.clearSession() }
        eventChannel.send(BiometricUnlockEvent.NavigateToLogin)
    }
}
```

**Test fix required:** The `OnSignInDifferentAccountClick clears local state and emits NavigateToLogin` test in `BiometricUnlockViewModelTest.kt:196-218` must add `assertEquals(1, store.clearWorkerKeyCallCount)` to pin the new invariant. The `FakeMasterKeyStore` already tracks `clearWorkerKeyCallCount`, so the assertion is a one-liner.

---

### RF-002 — `enrollWorkerKey` is non-fatal everywhere except `unlockWithBiometric()` [Correctness]

**File:** `composeApp/src/commonMain/kotlin/com/plcoding/foldio/auth/presentation/biometric/BiometricUnlockViewModel.kt:132-157`

**Problem:** In `unlockWithBiometric()`, `masterKeyStore.enrollWorkerKey(masterKey)` is called on line 138 inside the same `try` block that wraps `masterKeyStore.unwrap()`. If `enrollWorkerKey` throws a non-`CancellationException` (e.g., a hardware error writing the Keystore alias), the `catch (_: Throwable)` at line 150 fires and sets the stage to `Cancelled` with an error banner — even though `unwrap()` succeeded and `masterKeyVault.set(masterKey)` already ran on line 134. The user's session is fully unlocked in memory, but the UI reports a failure and stays on the lock screen.

This is inconsistent with the treatment in `AuthRepositoryImpl.login()` (lines 190-194) and `MainViewModel.resolveEnrolmentAndAutoUnwrap()` (lines 179-185), where `enrollWorkerKey` failures are explicitly non-fatal: "worst case is the next Worker run discovers an absent slot and defers until foreground re-enrols."

**Fix:** Wrap `enrollWorkerKey` in its own non-fatal try/catch inside `unlockWithBiometric()`:

```kotlin
try {
    val masterKey = masterKeyStore.unwrap()
    masterKeyVault.set(masterKey)
    // Non-fatal: if the Worker slot write fails, the biometric unlock still
    // succeeded. The next cold-start will refresh the slot. ADR-011 §Lifecycle.
    try {
        masterKeyStore.enrollWorkerKey(masterKey)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) { /* non-fatal — Worker slot refresh deferred */ }
    _state.update { it.copy(stage = BiometricUnlockState.Stage.Unlocked) }
    eventChannel.send(BiometricUnlockEvent.Unlocked)
} catch (cancellation: CancellationException) {
    throw cancellation
} catch (_: BiometricUnwrapException) { ... }
  catch (_: Throwable) { ... }
```

**Note:** The existing test `OnUseBiometricClick calls masterKeyStore unwrap and populates vault` (line 115) does not exercise the `enrollWorkerKey`-throws path. A companion test asserting that a `enrollWorkerKey` failure does NOT flip the stage to `Cancelled` (i.e., the unlock still succeeds) should be added.

---

## Suggested follow-ups (can defer to R5.2c or later)

### SU-001 — `logout clears local session even when api fails` test missing `clearWorkerKey` assertion

**File:** `composeApp/src/commonTest/kotlin/com/plcoding/foldio/auth/data/AuthRepositoryImplTest.kt:316-335`

The production code in `AuthRepositoryImpl.logout()` correctly calls `masterKeyStore.clearWorkerKey()` even when the server call fails. The `logout clears local session even when api fails` test (line 316) asserts `vault.clearCallCount` but does not assert `store.clearWorkerKeyCallCount`. This is a coverage gap — a future refactor that accidentally removes the `clearWorkerKey()` call from the API-failure branch would go undetected.

Add `assertEquals(1, store.clearWorkerKeyCallCount)` to that test. Non-blocking because the production code is already correct.

### SU-002 — `UploadModule.kt` uses manual `single { }` for `WorkerMasterKeyProvider` instead of `singleOf`

**File:** `composeApp/src/commonMain/kotlin/com/plcoding/foldio/upload/di/UploadModule.kt:49`

`single { WorkerMasterKeyProvider(get()) }` works, but the project DI convention (per `kmp-di-module` skill) is `singleOf(::WorkerMasterKeyProvider)`. Since `WorkerMasterKeyProvider` has a single constructor parameter that resolves from the Koin graph without a qualifier, `singleOf` is the canonical form. Consider updating in R5.2c when the file is already being touched for the `UploadWorker` binding.

---

## Verified contracts

### Gate 1 — `clearWorkerKey()` called on all required clear paths

| Call site | File | Lines | Status |
|---|---|---|---|
| `AuthRepositoryImpl.logout()` | `AuthRepositoryImpl.kt` | 376-379 | PASS — `clearWorkerKey()` called immediately after `masterKeyStore.clear()`, before `sessionManager.clearSession()`. |
| `AuthRepositoryImpl.confirmPasswordChange()` | `AuthRepositoryImpl.kt` | 352-356 | PASS — `clearWorkerKey()` called after `masterKeyStore.clear()`. |
| `TokenRefresher` — missing-refresh-token branch | `TokenRefresher.kt` | 98-105 | PASS — `clearWorkerKey()` follows `masterKeyStore.clear()` on lines 99-103. |
| `TokenRefresher` — typed-error branch | `TokenRefresher.kt` | 123-141 | PASS — `clearWorkerKey()` follows `masterKeyStore.clear()` on lines 136-140. |
| `MainViewModel` — defensive clear, logged-out-but-enrolled path | `MainViewModel.kt` | 155-167 | PASS — `clearWorkerKey()` present in the `!isLoggedIn` guard block (lines 162-166). |
| `MainViewModel` — defensive clear, unwrap-failed path | `MainViewModel.kt` | 197-204 | PASS — `clearWorkerKey()` present in the blob-corruption catch block. |
| `BiometricUnlockViewModel.OnSignInDifferentAccountClick` | `BiometricUnlockViewModel.kt` | 68-77 | **FAIL** — `clearWorkerKey()` is absent. See RF-001. |

### Gate 2 — iOS accessibility class for Worker slot

**File:** `composeApp/src/iosMain/kotlin/com/plcoding/foldio/core/domain/crypto/MasterKeyStore.ios.kt`

- Import verified: `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly` is imported at line 51.
- `SecItemAdd` query for the Worker slot (lines 317-321) sets `kSecAttrAccessible` to `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`, not `kSecAttrAccessibleWhenUnlockedThisDeviceOnly`.
- The foreground slots (BIOMETRIC, DEVICE_CREDENTIAL) correctly use `kSecAttrAccessibleWhenUnlockedThisDeviceOnly` (lines 186-189 for DEVICE_CREDENTIAL; BIOMETRIC uses `SecAccessControlCreateWithFlags` with `kSecAttrAccessibleWhenUnlockedThisDeviceOnly` as the protection class — line 156).
- `kSecAttrSynchronizable = kCFBooleanFalse` is set on the Worker item (line 322).

**PASS.**

### Gate 3 — Android Keystore Worker alias has `setUserAuthenticationRequired(false)`

**File:** `composeApp/src/androidMain/kotlin/com/plcoding/foldio/core/domain/crypto/MasterKeyStore.android.kt`

`createWorkerKey()` (lines 216-247): `setUserAuthenticationRequired(false)` is set on line 229 (comment at line 225-228 explains the intent). The BIOMETRIC alias uses `setUserAuthenticationRequired(true)` (line 290). The DEVICE_CREDENTIAL alias uses `setUserAuthenticationRequired(false)` (line 302). Worker alias constant `WORKER_ALIAS = "foldio_worker_master_key"` confirmed at line 408.

**PASS.**

### Gate 4 — No plaintext `masterKey.bytes` written to disk outside AES-GCM wrap (Android) / Keychain (iOS)

- **Android `enrollWorkerKey`:** `masterKey.copyBytes()` is stored in `keyBytes`, passed into `cipher.doFinal(keyBytes)`, and `keyBytes.fill(0)` executes in the `finally` block (lines 158-165). Only `blob = cipher.iv + ctAndTag` (ciphertext) reaches `workerBlobFile().writeBytes(blob)`. No plaintext bytes hit disk.
- **iOS `enrollWorkerKey`:** `masterKey.copyBytes()` is held in `keyBytes`, pinned to `NSData.dataWithBytes(...)`, and `keyBytes.fill(0)` in the outer `finally` block (lines 338-340). Only the NSData reference (pinned from the same bytes) goes into `kSecValueData` for the Keychain add. Keychain stores the bytes as an encrypted item under the Secure Enclave-backed protection class.

**PASS.**

### Gate 5 — No logging of key material

Searched all files modified in this PR for `Log.`, `NSLog`, `logger.*masterKey.bytes`, `logger.*workerKey`, `logger.*enrollWorkerKey`. No matches found.

The iOS logger calls at lines 325-329 (`MasterKeyStore.ios.kt:enrollWorkerKey`) and line 325 log only the `OSStatus` integer code on failure — no key bytes.

**PASS.**

### Gate 6 — Architecture compliance

- `MasterKeyStore` interface and new methods live in `core/domain/crypto/` — no platform imports. **PASS.**
- `WorkerMasterKeyProvider` in `upload/data/` depends only on `core/domain/crypto/MasterKeyStore` — no data layer leaks to domain. **PASS.**
- `UploadModule.kt` binds `WorkerMasterKeyProvider` as `single { WorkerMasterKeyProvider(get()) }` — no interface needed since it has no polymorphic consumers yet. The module does not leak DTOs upward. **PASS.**
- `BiometricUnlockViewModel` change is a single `masterKeyStore.enrollWorkerKey(masterKey)` call inside the existing `unlockWithBiometric()` handler — no new state fields, no new event variants, no new Action cases added. **PASS** (RF-002 is about the error isolation, not scope creep).
- `expect`/`actual` placement: `MasterKeyStore` is an `interface` in `commonMain`; platform actuals (`AndroidMasterKeyStore`, `IosMasterKeyStore`) are `class` declarations in `androidMain` / `iosMain` respectively. Both actuals implement all three new methods. **PASS.**

### Gate 7 — WorkerMasterKeyProvider stub discipline

**File:** `composeApp/src/commonMain/kotlin/com/plcoding/foldio/upload/data/WorkerMasterKeyProvider.kt:7`

First line of the class-level KDoc: `[FUTURE-PHASE] STUB — not for end-user use.` Matches the `feedback_prod_stub_kdoc_convention` requirement exactly.

The inline comment in `UploadModule.kt:47-48` also cross-references the stub status:
```kotlin
// [FUTURE-PHASE] STUB — bound for R5.2c UploadWorker consumption. See
// [WorkerMasterKeyProvider] KDoc and ADR-011.
```

**PASS.**

---

## Checklist results

| Check | Result |
|---|---|
| Domain layer has no platform imports | PASS |
| Data layer DTOs do not leak to domain | PASS |
| Presentation depends on domain interfaces | PASS |
| No cross-feature imports outside `core/` | PASS |
| DI wiring uses correct patterns | PASS (SU-002 is a style note) |
| `clearWorkerKey()` present on all ADR-011 clear paths | **FAIL — RF-001 (BiometricUnlockViewModel account-switch path)** |
| iOS accessibility class is `AfterFirstUnlock` for Worker slot | PASS |
| Android `setUserAuthenticationRequired(false)` for Worker alias | PASS |
| No plaintext key bytes on disk | PASS |
| No logging of sensitive key material | PASS |
| `WorkerMasterKeyProvider` stub KDoc correct | PASS |
| `BiometricUnlockViewModel` change is a single call, no new state/event plumbing | PASS |
| `enrollWorkerKey` failure isolation consistent with rest of codebase | **FAIL — RF-002 (non-fatal pattern missing in unlockWithBiometric)** |

---

## Re-review (post-fix)

**Commits verified:** `ddae221 chore(crypto): R5.2b code-review nits` (SU-001 + SU-002) and `f26147d fix(auth): R5.2b code-review followups` (RF-001 + RF-002).

All findings read from current HEAD — no prior-report quotes reused.

---

### RF-001 — `BiometricUnlockViewModel.OnSignInDifferentAccountClick` omits `clearWorkerKey()`

**PASS.**

`BiometricUnlockViewModel.kt:75-78` — `runCatching { masterKeyStore.clearWorkerKey() }` is present immediately after `runCatching { masterKeyStore.clear() }`, with an inline ADR-011 comment explaining the invariant.

Test assertion confirmed at `BiometricUnlockViewModelTest.kt:245`:
```
// R5.2b RF-001: account switch is logout — Worker slot wiped alongside.
assertEquals(1, store.clearWorkerKeyCallCount)
```
The assertion is inside the `OnSignInDifferentAccountClick clears local state and emits NavigateToLogin` test (lines 224-249). **PASS.**

---

### RF-002 — `enrollWorkerKey` non-fatal isolation in `unlockWithBiometric()`

**PASS.**

`BiometricUnlockViewModel.kt:161-173` — `enrollWorkerKey` is now in its own separate try/catch block, entirely outside the `unwrap()` try block that ends at line 159. Structure confirmed:

1. Outer try/catch (lines 137-159): handles `unwrap()` + `masterKeyVault.set()`. A throw here returns early via `return@launch`. The vault is only populated on success.
2. Separate inner try/catch (lines 167-173): handles `enrollWorkerKey(masterKey)` only. `CancellationException` is re-thrown explicitly (line 169-170); all other `Throwable` is intentionally swallowed (line 171-172). A hardware failure here does NOT reach the outer catch and does NOT set stage to `Cancelled`.
3. `_state.update { Unlocked }` and `eventChannel.send(Unlocked)` at lines 175-176 execute unconditionally after the inner try/catch — they are not reachable if `unwrap()` failed (early return), but they ARE reachable even if `enrollWorkerKey` threw.

New test `enrollWorkerKey hardware failure does not fail the foreground unlock` confirmed at `BiometricUnlockViewModelTest.kt:141-163`. The `EnrollWorkerKeyThrowingStore` (lines 289-302) throws `IllegalStateException` from `enrollWorkerKey`. The test asserts:
- `vault.get() == key` — vault populated
- `stage == Unlocked`
- `errorBanner == null`
- `emitted.any { it is BiometricUnlockEvent.Unlocked }` — event emitted

**PASS.**

---

### SU-001 — `logout clears local session even when api fails` missing `clearWorkerKeyCallCount` assertion

**PASS.**

`AuthRepositoryImplTest.kt:339`:
```kotlin
assertEquals(1, store.clearWorkerKeyCallCount)
```
Confirmed present inside the `logout clears local session even when api fails` test (lines 316-340), with an inline comment explaining the ADR-011 rationale. **PASS.**

---

### SU-002 — `UploadModule.kt` uses `single { }` instead of `singleOf`

**PASS.**

`UploadModule.kt:49`: `singleOf(::WorkerMasterKeyProvider)` — canonical form confirmed. The surrounding stub comment at lines 47-48 is also preserved. **PASS.**

---

### Original gates re-confirmed (no regression)

| Gate | Status |
|---|---|
| `clearWorkerKey()` — `AuthRepositoryImpl.logout()` | PASS (unchanged) |
| `clearWorkerKey()` — `AuthRepositoryImpl.confirmPasswordChange()` | PASS (unchanged) |
| `clearWorkerKey()` — `TokenRefresher` missing-refresh-token branch | PASS (unchanged) |
| `clearWorkerKey()` — `TokenRefresher` typed-error branch | PASS (unchanged) |
| `clearWorkerKey()` — `MainViewModel` logged-out-but-enrolled path | PASS (unchanged) |
| `clearWorkerKey()` — `MainViewModel` unwrap-failed path | PASS (unchanged) |
| `clearWorkerKey()` — `BiometricUnlockViewModel.OnSignInDifferentAccountClick` | **PASS (fixed in f26147d)** |
| iOS `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly` for Worker slot | PASS (unchanged) |
| Android `setUserAuthenticationRequired(false)` for Worker alias | PASS (unchanged) |
| No plaintext key bytes on disk | PASS (unchanged) |
| No logging of sensitive key material | PASS (unchanged) |
| Stub KDoc on `WorkerMasterKeyProvider` | PASS (unchanged) |
| Architecture compliance — no layer violations | PASS (unchanged) |

---

## Overall verdict

**APPROVE.**

All 2 required fixes (RF-001, RF-002) and both suggested follow-ups (SU-001, SU-002) are resolved correctly on current HEAD. No regressions in the 7 original gates. The branch is ready to merge.
