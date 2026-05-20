---
name: r5-2b-acceptance-verification
description: Acceptance results for R5.2b MasterKey Worker-accessible slot; verdict, key findings, and open follow-ups
metadata:
  type: project
---

R5.2b — MasterKey Worker-accessible slot — PASS-WITH-NOTES at HEAD f26147d (2026-05-20).

**Verdict:** 43 PASS, 3 FAIL (non-blocking), 7 SKIP (out-of-scope).

**Why:** All 7 SECURITY and 4 LIFECYCLE criteria PASS. The 3 FAILs are solely the androidInstrumentedTest sourceSet not being wired in `composeApp/build.gradle.kts` — tests exist but cannot be discovered by Gradle until R5.2c infra. Explicitly deferred per team-lead direction in `MasterKeyStoreWorkerSlotInstrumentedTest.kt:1-5`.

**Key findings on current HEAD:**
- All five `clearWorkerKey()` call sites verified: `AuthRepositoryImpl.logout()`, `AuthRepositoryImpl.confirmPasswordChange()`, `TokenRefresher` (both failure branches), `MainViewModel` (both defensive-clear paths), `BiometricUnlockViewModel.OnSignInDifferentAccountClick` (RF-001 fix).
- RF-002 fix verified: `enrollWorkerKey` in `BiometricUnlockViewModel.unlockWithBiometric()` is in a separate inner try/catch at lines 167-173, isolated from the outer unwrap try/catch ending at line 159.
- iOS `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly` confirmed at `MasterKeyStore.ios.kt:320`.
- Android `setUserAuthenticationRequired(false)` for Worker alias confirmed at `MasterKeyStore.android.kt:228`.
- `WorkerMasterKeyProvider` KDoc stub correct; `singleOf(::WorkerMasterKeyProvider)` at `UploadModule.kt:49`.

**DEV-R5-2b-001:** `clearWorkerKey()` ordered AFTER `clear()` at all call sites — not BEFORE as AC-031 specifies. Security intact (no suspension point between them). Cosmetic deviation; no action required.

**How to apply:** R5.2c must wire the androidInstrumentedTest source set and rename the instrumented test class/method to match AC spec names before running connectedDebugAndroidTest. Report at `docs/acceptance/r5-2b-acceptance-report.md`.
