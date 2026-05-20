# Feature: R5.2b — MasterKey Worker-accessible slot
## Primary Spec: docs/decisions/011-worker-accessible-master-key.md
## Related Specs: docs/spec-sections/015-security-spec.md, plan section R5.2b in .claude/plans/continue-with-the-r5-2-cheerful-horizon.md

---

## Acceptance Criteria

### 1. MasterKeyStore Interface

- [ ] [AC-R5-2b-001] [FUNCTIONAL] `MasterKeyStore` interface (`composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/domain/crypto/MasterKeyStore.kt`) declares `suspend fun enrollWorkerKey(masterKey: MasterKey)` as a new method after the existing `clear()` declaration — verify by reading the file.
- [ ] [AC-R5-2b-002] [FUNCTIONAL] `MasterKeyStore` interface declares `suspend fun unwrapWorkerKey(): MasterKey?` — the return type is nullable; a missing or absent slot returns `null`, not an exception.
- [ ] [AC-R5-2b-003] [FUNCTIONAL] `MasterKeyStore` interface declares `suspend fun clearWorkerKey()` — removes the slot; safe to call when no slot exists (idempotent, no exception thrown).
- [ ] [AC-R5-2b-004] [ARCH] All three new methods are `suspend` — they may not be plain functions. Verify no blocking I/O or Keystore call occurs outside a suspend context in the implementations.
- [ ] [AC-R5-2b-005] [FUNCTIONAL] `unwrapWorkerKey()` returns `null` (not throws) when no blob or alias is present on Android; returns `null` (not throws) when no Keychain item is present on iOS. A test for each platform confirms the null-on-miss contract.
- [ ] [AC-R5-2b-006] [ARCH] The three new methods do NOT replace or alter the existing `enroll` / `unwrap` / `clear` methods. The interface remains backward-compatible. Existing call sites of `enroll`, `unwrap`, `clear` are unchanged by this PR.
- [ ] [AC-R5-2b-007] [FUNCTIONAL] `FakeMasterKeyStore` (or equivalent test double in `composeApp/src/commonTest/`) implements the three new methods. Verify `TestFakes.kt` or the nearest fake is updated so existing test suites compile without error.

---

### 2. Android Actual

- [ ] [AC-R5-2b-008] [FUNCTIONAL] `AndroidMasterKeyStore` (`composeApp/src/androidMain/kotlin/com/plcoding/foldio/core/domain/crypto/MasterKeyStore.android.kt`) adds a Keystore alias `foldio_worker_master_key` distinct from the existing BIOMETRIC alias `foldio_master_key_biometric` and DEVICE_CREDENTIAL alias `foldio_master_key_device`. Verify the constant in the companion object.
- [ ] [AC-R5-2b-009] [SECURITY] The Worker Keystore key is generated with `setUserAuthenticationRequired(false)` — it must never have `setUserAuthenticationRequired(true)`. Verify in `createKey`-equivalent logic for the worker alias.
- [ ] [AC-R5-2b-010] [FUNCTIONAL] `enrollWorkerKey` stores the sealed blob at `context.filesDir/worker_master_key.bin` (or the equivalent `blobFilenameFor`-style constant). Verify the filename constant is distinct from existing blob files (`foldio_master_key_biometric.blob`, `foldio_master_key_device.blob`).
- [ ] [AC-R5-2b-011] [SECURITY] The Worker blob format matches the existing 12B IV ‖ ciphertext ‖ 16B GCM tag layout used by the BIOMETRIC and DEVICE_CREDENTIAL blobs. No new serialization format is introduced.
- [ ] [AC-R5-2b-012] [SECURITY] `android:allowBackup="false"` is already set in `androidApp/src/main/AndroidManifest.xml` — this PR must NOT change it to `true`. Verify the manifest is unmodified or that any edits leave `allowBackup="false"` in place.
- [ ] [AC-R5-2b-013] [FUNCTIONAL] `clearWorkerKey()` on Android deletes both the Keystore alias `foldio_worker_master_key` (via `KeyStore.deleteEntry`) AND the blob file `worker_master_key.bin`. Both deletions run even if one fails (same `runCatching` pattern as `clearInternal`).
- [ ] [AC-R5-2b-014] [FUNCTIONAL] Android instrumented test `WorkerMasterKeySlotInstrumentedTest.enroll_then_cold_read_returns_same_key`: calls `enrollWorkerKey(masterKey)`, recreates the `AndroidMasterKeyStore` (simulating process restart), calls `unwrapWorkerKey()`, asserts `masterKey.contentEquals(result)`.
- [ ] [AC-R5-2b-015] [FUNCTIONAL] Android instrumented test `WorkerMasterKeySlotInstrumentedTest.clearWorkerKey_then_unwrap_returns_null`: calls `enrollWorkerKey`, then `clearWorkerKey()`, then `unwrapWorkerKey()`, asserts `null` synchronously — no exception, no stale data.
- [ ] [AC-R5-2b-016] [FUNCTIONAL] StrongBox preference is extended to the Worker alias using the same `runCatching { builder.setIsStrongBoxBacked(true) }` fallback pattern already used for the existing aliases.

---

### 3. iOS Actual

- [ ] [AC-R5-2b-017] [FUNCTIONAL] `IosMasterKeyStore` (`composeApp/src/iosMain/kotlin/com/plcoding/foldio/core/domain/crypto/MasterKeyStore.ios.kt`) stores the Worker Keychain item with `kSecAttrService = "com.plcoding.foldio"` (matching the existing `KEYCHAIN_SERVICE` constant) and a distinct `kSecAttrAccount` — for example `"worker.masterKey"` — different from the existing accounts `"session.masterKey"` and `"session.masterKey.device"`.
- [ ] [AC-R5-2b-018] [SECURITY] The Worker Keychain item uses `kSecAttrAccessible = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly` — NOT `kSecAttrAccessibleWhenUnlockedThisDeviceOnly` (which is used by the existing slots). This is the critical distinction that allows `BGTaskScheduler` invocations to read the item while the screen is locked after first unlock. Verify the attribute value in the `enrollWorkerKey` implementation.
- [ ] [AC-R5-2b-019] [SECURITY] The Worker Keychain item has `kSecAttrSynchronizable = kCFBooleanFalse`. The item must not leave the device via iCloud Keychain. Verify the query dictionary in `enrollWorkerKey`.
- [ ] [AC-R5-2b-020] [FUNCTIONAL] `enrollWorkerKey` on iOS calls `SecItemAdd` with the Worker account and attributes. If an item already exists (e.g. re-enrolment after a login), the implementation deletes the stale item first (or uses `SecItemUpdate`) to avoid `errSecDuplicateItem`.
- [ ] [AC-R5-2b-021] [FUNCTIONAL] `unwrapWorkerKey()` on iOS calls `SecItemCopyMatching` without an `LAContext` authentication requirement (no `kSecAttrAccessControl` entry, no biometric gate). The call returns the raw bytes or `null` on `errSecItemNotFound`. Any other `OSStatus` is logged (via `FoldioLogger`) and `null` is returned — no exception propagation to caller.
- [ ] [AC-R5-2b-022] [FUNCTIONAL] `clearWorkerKey()` on iOS calls `SecItemDelete` for the Worker account. If the item does not exist (`errSecItemNotFound`), the call returns silently. Any other failure is logged but does not throw.
- [ ] [AC-R5-2b-023] [FUNCTIONAL] Manual verification: after login on a real device or simulator, a Keychain Inspector (e.g. Xcode Devices or third-party tool) confirms an item exists for service `com.plcoding.foldio`, account `worker.masterKey` (or the chosen account constant), with `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`.
- [ ] [AC-R5-2b-024] [FUNCTIONAL] Manual verification: lock the device, relaunch via background task simulator, confirm `unwrapWorkerKey()` returns non-null bytes (the `AfterFirstUnlock` gate is satisfied by the single device unlock after boot).

---

### 4. Login + Biometric Unlock Wiring

- [ ] [AC-R5-2b-025] [FUNCTIONAL] `AuthRepositoryImpl.login()` (`composeApp/src/commonMain/kotlin/com/plcoding/foldio/auth/data/AuthRepositoryImpl.kt`, around line 181) calls `masterKeyStore.enrollWorkerKey(masterKey)` AFTER the existing `masterKeyStore.enroll(masterKey, EnrolmentKind.DEVICE_CREDENTIAL)` call. The call occurs before `sessionManager.setSession()` to maintain the invariant that the worker slot is populated before `isLoggedIn` flips to `true`.
- [ ] [AC-R5-2b-026] [FUNCTIONAL] The `enrollWorkerKey` call in `login()` is wrapped in a non-fatal `try/catch` identical to the guard around the existing `enroll(masterKey, DEVICE_CREDENTIAL)` — failure logs but does not fail the login flow. Verify the catch block re-throws `CancellationException` and swallows all other exceptions.
- [ ] [AC-R5-2b-027] [FUNCTIONAL] `BiometricUnlockViewModel.unlockWithBiometric()` (`composeApp/src/commonMain/kotlin/com/plcoding/foldio/auth/presentation/biometric/BiometricUnlockViewModel.kt`, around line 133) calls `masterKeyStore.enrollWorkerKey(masterKey)` after `masterKeyStore.unwrap()` succeeds and before `masterKeyVault.set(masterKey)` — or immediately after `masterKeyVault.set`, but within the same `try` block before the `Unlocked` event is emitted. This re-populates the slot after a cold start under BIOMETRIC enrolment.
- [ ] [AC-R5-2b-028] [FUNCTIONAL] `BiometricUnlockViewModel.unlockWithBiometric()`: if `enrollWorkerKey` throws (non-CancellationException), the unlock still completes — the vault is populated and `BiometricUnlockEvent.Unlocked` is emitted. Worker key slot failure is non-fatal at this point. The exception is logged, not surfaced as a UI error.
- [ ] [AC-R5-2b-029] [FUNCTIONAL] The `MainViewModel` cold-start DEVICE_CREDENTIAL path (`composeApp/src/commonMain/kotlin/com/plcoding/foldio/MainViewModel.kt`, around line 165, where `masterKeyStore.unwrap()` is called silently) also calls `masterKeyStore.enrollWorkerKey(masterKey)` after a successful silent unwrap, so the Worker slot is refreshed on every silent cold-start resume. Verify this call site is included.
- [ ] [AC-R5-2b-030] [FUNCTIONAL] Unit test: `LoginViewModel` or `AuthRepositoryImpl` test verifies that a successful login results in a non-null `WorkerMasterKeyProvider.unwrapWorkerKey()` return value (using a `FakeMasterKeyStore` that records `enrollWorkerKey` invocations).

---

### 5. Logout / Clear Lifecycle

- [ ] [AC-R5-2b-031] [SECURITY] Every call site that calls `masterKeyStore.clear()` on logout also calls `masterKeyStore.clearWorkerKey()` in the same synchronous scope, with `clearWorkerKey()` called BEFORE or ATOMICALLY WITH `clear()`. Per ADR-011 §Consequences: "Logout MUST clear the slot synchronously … a real security leak otherwise." Verified call sites include at minimum: `AuthRepositoryImpl.logout()` and `AuthRepositoryImpl.confirmPasswordChange()`.
- [ ] [AC-R5-2b-032] [SECURITY] `TokenInterceptor` — when it calls `masterKeyStore.clear()` on `AUTH_TOKEN_REUSE` — also calls `masterKeyStore.clearWorkerKey()`. Verify `composeApp/src/commonMain/kotlin/com/plcoding/foldio/auth/data/token/TokenInterceptor.kt`.
- [ ] [AC-R5-2b-033] [LIFECYCLE] `SessionManagerImpl.clearSession()` (`composeApp/src/commonMain/kotlin/com/plcoding/foldio/auth/data/SessionManagerImpl.kt`, line 90) currently clears only `masterKeyVault`. It must NOT call `clearWorkerKey()` directly (that dependency remains at call sites per the existing comment at line 99-103). This PR does not change `SessionManagerImpl` — verify the file is unchanged or that any edit does not introduce a new `MasterKeyStore` parameter.
- [ ] [AC-R5-2b-034] [LIFECYCLE] Android instrumented test `LogoutClearsBothSlotsTest`: sign in → assert `masterKeyStore.enrolledKind() != null` AND `masterKeyStore.unwrapWorkerKey() != null` → call `AuthRepository.logout()` → assert `masterKeyStore.enrolledKind() == null` AND `masterKeyStore.unwrapWorkerKey() == null` synchronously (no delay between clear and assertion).
- [ ] [AC-R5-2b-035] [LIFECYCLE] Manual Android verification: login → `adb exec-out run-as com.plcoding.foldio ls files/` shows `worker_master_key.bin` → sign out → same command shows the file absent. No stale blob after logout.
- [ ] [AC-R5-2b-036] [LIFECYCLE] Manual iOS verification: login → Keychain Inspector confirms Worker item present → sign out → item is absent.

---

### 6. WorkerMasterKeyProvider

- [ ] [AC-R5-2b-037] [ARCH] `WorkerMasterKeyProvider` is created as a new file at `composeApp/src/commonMain/kotlin/com/plcoding/foldio/upload/data/WorkerMasterKeyProvider.kt`. It is a class (not an object or top-level function) so it can be injected via Koin.
- [ ] [AC-R5-2b-038] [ARCH] `WorkerMasterKeyProvider` wraps `MasterKeyStore.unwrapWorkerKey()` and exposes a single `suspend fun unwrapWorkerKey(): MasterKey?` method. It has NO dependency on `MasterKeyVault`. Verify the constructor receives only `MasterKeyStore` (and optionally `DispatcherProvider`).
- [ ] [AC-R5-2b-039] [ARCH] `WorkerMasterKeyProvider` is bound in `composeApp/src/commonMain/kotlin/com/plcoding/foldio/upload/di/UploadModule.kt` as a `single { WorkerMasterKeyProvider(get()) }` binding. Verify the binding exists in the Koin module.
- [ ] [AC-R5-2b-040] [ARCH] No other file in the `upload/` package imports `MasterKeyVault` — the vault is a foreground concern and must not appear in upload data/domain. Grep `upload/` for `MasterKeyVault` — result must be empty.
- [ ] [AC-R5-2b-041] [ARCH] `WorkerMasterKeyProvider` is annotated with `// [FUTURE-PHASE] consumed by R5.2c UploadWorker` (or equivalent KDoc stub note per `feedback_prod_stub_kdoc_convention`) since no consumer exists in this PR. The binding in the DI module is still registered — it is not deferred.
- [ ] [AC-R5-2b-042] [FUNCTIONAL] Unit test: `WorkerMasterKeyProvider` delegates `unwrapWorkerKey()` to `MasterKeyStore.unwrapWorkerKey()` and returns the same value — including `null` on miss. Test uses a `FakeMasterKeyStore`.

---

### 7. Security

- [ ] [AC-R5-2b-043] [SECURITY] No plaintext master key bytes are written to disk outside the Keystore-wrapped blob (Android) or Keychain-sealed item (iOS). In particular: no `SharedPreferences`, no Room column, no file outside `context.filesDir` (Android), no NSUserDefaults, no `NSFileManager` path outside the Keychain (iOS) contains the key bytes. Grep the changed files for any `.putString`, `.edit()`, `SharedPreferences`, `NSUserDefaults`, or `NSFileManager.writeToFile` that takes a variable named `masterKey` or `keyBytes`.
- [ ] [AC-R5-2b-044] [SECURITY] Log statements in Android and iOS implementations do NOT contain key bytes. The existing log call in `IosMasterKeyStore.enroll()` at line 186 logs only the `OSStatus` and `kind` — verify the new `enrollWorkerKey` log lines follow the same pattern. Grep the changed files for any `FoldioLogger` / `logger.error` / `logger.debug` call whose argument interpolates a variable of type `MasterKey`, `ByteArray`, or `keyBytes`.
- [ ] [AC-R5-2b-045] [SECURITY] The Worker Keystore key (Android) is AES-256-GCM — `KEY_SIZE_BITS = 256`, `BLOCK_MODE_GCM`, `ENCRYPTION_PADDING_NONE`. Verify these constants apply to the worker alias key generation (same `createKey` helper or equivalent).
- [ ] [AC-R5-2b-046] [SECURITY] Spec 015 §15.3 "Backup exclusion": the Worker blob on Android is covered by the existing `android:allowBackup="false"` and lives in `context.filesDir` (not external storage). No additional manifest change is required — verify `androidApp/src/main/AndroidManifest.xml` is unchanged by this PR or that it still carries `allowBackup="false"`.
- [ ] [AC-R5-2b-047] [SECURITY] Password-change re-wrap path: when `AuthRepositoryImpl.confirmPasswordChange()` succeeds, the Worker key slot must be refreshed with the new master key (or cleared and re-enrolled). The plan prescribes this path is handled as part of the existing `masterKeyStore.clear()` + re-enrol flow — verify the call sequence clears the Worker slot and that the post-change `enroll(masterKey, DEVICE_CREDENTIAL)` is followed by `enrollWorkerKey(masterKey)`.

---

### 8. Build & Static Checks

- [ ] [AC-R5-2b-048] [ARCH] `./gradlew :composeApp:assembleDebug` exits with code 0 after this PR's changes are applied.
- [ ] [AC-R5-2b-049] [ARCH] `./gradlew :composeApp:allTests` exits with code 0, including the new `WorkerMasterKeyProvider` unit tests and any updated `FakeMasterKeyStore` usages.
- [ ] [AC-R5-2b-050] [ARCH] `./gradlew :composeApp:lint` exits with code 0. No new lint warnings introduced.
- [ ] [AC-R5-2b-051] [ARCH] `./gradlew :androidApp:connectedDebugAndroidTest` exits with code 0, covering the instrumented Worker slot tests (`WorkerMasterKeySlotInstrumentedTest`, `LogoutClearsBothSlotsTest`).

---

### 9. Out of Scope (R5.2b)

> Items below are intentionally deferred to R5.2c or later. The acceptance-verifier must mark these [OUT-OF-SCOPE] and must not FAIL this PR for their absence.

- [ ] [AC-R5-2b-OS-001] [OUT-OF-SCOPE] `UploadWorker` (Android `CoroutineWorker`) — not present in this PR. Worker scheduling and the actual background upload execution are R5.2c deliverables.
- [ ] [AC-R5-2b-OS-002] [OUT-OF-SCOPE] `BackgroundUploadScheduler` expect/actual — R5.2c. This PR adds the key slot only; nothing enqueues WorkManager or BGTaskScheduler tasks.
- [ ] [AC-R5-2b-OS-003] [OUT-OF-SCOPE] BGTaskScheduler registration in `iosApp/iosApp/iOSApp.swift` — R5.2c.
- [ ] [AC-R5-2b-OS-004] [OUT-OF-SCOPE] `UploadRepository.resumeUpload(uploadId, masterKey)` extraction — R5.2c. The existing `upload()` entry point is unchanged by this PR.
- [ ] [AC-R5-2b-OS-005] [OUT-OF-SCOPE] KEK change / password-rotation full re-wrap — W5'/W6. The R5.2b obligation is only to clear + re-enrol the Worker slot on a successful `confirmPasswordChange` (AC-R5-2b-047), not to implement a full KEK-rotation ceremony.
- [ ] [AC-R5-2b-OS-006] [OUT-OF-SCOPE] Migration for existing logged-in users whose Worker slot is empty on first R5.2b install. No persistent end-users in production; slot will be populated on next foreground unlock. No migration code required.
- [ ] [AC-R5-2b-OS-007] [OUT-OF-SCOPE] `FileBrowserViewModel` WorkManager progress observation — R5.2c. The R5.2a snackbar flow is the in-progress UI path and remains unchanged.

---

## Summary

| Category | Count |
|---|---|
| [FUNCTIONAL] | 23 |
| [ARCH] | 12 |
| [SECURITY] | 7 |
| [LIFECYCLE] | 4 |
| [OUT-OF-SCOPE] | 7 |
| **Total** | **53** |

### Key files the verifier must inspect

| File | What to check |
|---|---|
| `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/domain/crypto/MasterKeyStore.kt` | Three new suspend methods declared (AC-001 – 007) |
| `composeApp/src/androidMain/kotlin/com/plcoding/foldio/core/domain/crypto/MasterKeyStore.android.kt` | `foldio_worker_master_key` alias, `setUserAuthenticationRequired(false)`, `worker_master_key.bin` blob (AC-008 – 016) |
| `composeApp/src/iosMain/kotlin/com/plcoding/foldio/core/domain/crypto/MasterKeyStore.ios.kt` | `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`, `kSecAttrSynchronizable=false`, Worker account key (AC-017 – 024) |
| `composeApp/src/commonMain/kotlin/com/plcoding/foldio/auth/data/AuthRepositoryImpl.kt` | `enrollWorkerKey` after `enroll(...DEVICE_CREDENTIAL)` in login (AC-025, 026) |
| `composeApp/src/commonMain/kotlin/com/plcoding/foldio/auth/presentation/biometric/BiometricUnlockViewModel.kt` | `enrollWorkerKey` after successful `unwrap()` (AC-027, 028) |
| `composeApp/src/commonMain/kotlin/com/plcoding/foldio/MainViewModel.kt` | `enrollWorkerKey` after silent cold-start DEVICE_CREDENTIAL unwrap (AC-029) |
| `composeApp/src/commonMain/kotlin/com/plcoding/foldio/auth/data/token/TokenInterceptor.kt` | `clearWorkerKey()` alongside `clear()` on token reuse (AC-032) |
| `composeApp/src/commonMain/kotlin/com/plcoding/foldio/upload/data/WorkerMasterKeyProvider.kt` | New file; delegates to `MasterKeyStore.unwrapWorkerKey()` (AC-037 – 042) |
| `composeApp/src/commonMain/kotlin/com/plcoding/foldio/upload/di/UploadModule.kt` | `single { WorkerMasterKeyProvider(get()) }` binding (AC-039) |
| `androidApp/src/main/AndroidManifest.xml` | `allowBackup="false"` unchanged (AC-012, 046) |
