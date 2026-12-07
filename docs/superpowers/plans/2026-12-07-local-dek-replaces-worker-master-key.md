# ADR-038 — Replace the Worker master-key slot with per-file `localDek` (Implementation Plan)

**ADR:** [docs/decisions/038-local-dek-replaces-worker-master-key.md](../../decisions/038-local-dek-replaces-worker-master-key.md)

## Context

Today the master key is persisted silently in two device slots that need no user auth:
- **DEVICE_CREDENTIAL blob** (`foldio_master_key_device` + `.blob`). Since Issue 3 it no longer unlocks anything. Its only job is the silent unwrap in `MainViewModel.resolveEnrolment()` that refills the worker slot.
- **Worker slot**: Android `foldio_worker_master_key` + `worker_master_key.bin`; iOS Keychain `WORKER_ACCOUNT`, which holds the raw master key. ADR-011 introduced it.

Audit of the master key's consumers:

| Consumer | Uses the master key? |
|---|---|
| `UploadWorker`, `IosUploadEngine.finalize` → `streamResume` | **No**: `@Suppress("UNUSED_PARAMETER")`; the chunks were encrypted before the Worker ran |
| `ExternalEditUploadWorker` → `uploadExternalEdit` | Yes, only to `generateDek()` + `wrapDek()` |
| `DownloadExportWorker` (Android), `IosExportEngine.decryptAndFinish` (iOS) | Yes, only to `unwrapDek(wrappedDek)` |

Every real use needs **one file's DEK**, not the account key. A compromised device can currently silently unwrap the whole account key.

**Outcome:**
- The master key lives only in the RAM vault, plus the opt-in biometric blob.
- Background Workers get a per-file `localDek`: the DEK sealed by a single device key (Android Keystore / iOS Keychain), deleted when the job ends.
- `wrappedDek` (DEK under the master key) stays the permanent, portable per-version key.

**Scope (user decision):** cleanup only. Moving upload encryption into `UploadWorker` (the 1 GB case) is recorded in the ADR as phase 2 with its own plan.

## Step 0: Branch

Keep the unpushed HKDF branch untouched:
```bash
git stash push -m "hkdf-wip AuthScreenshots" androidApp/src/screenshotTest/kotlin/com/plcoding/foldio/screenshots/AuthScreenshots.kt
git fetch origin && git switch -c refactor/local-dek-replaces-worker-master-key origin/main
```
Done 2026-12-07: branched from `origin/main` @ `9c57f954`, which already contains the HKDF work (#42). The HKDF branch's uncommitted `AuthScreenshots.kt` change is in `git stash` ("hkdf-wip AuthScreenshots").

## Design

**Key model after the change:**

| Key | Where | User auth | Lifetime |
|---|---|---|---|
| `masterKey` | `MasterKeyVault` (RAM) | — | Unlocked session |
| Biometric blob (`foldio_master_key_biometric`) | Keystore / Keychain | Biometric per use | While opted in |
| `wrappedDek` | Server + local rows | — | Forever (per version) |
| **Device DEK-sealing key** `foldio_local_dek_key` | Android Keystore (AES-256-GCM, no user auth, StrongBox preferred) / iOS Secure Enclave P-256 (`AfterFirstUnlockThisDeviceOnly`; software Keychain key on the simulator) | None (Workers) | While logged in; **one key for all files** |
| **`localDek`** (base64, opaque; ~60 B Android, ~113 B iOS) | Room row / WorkData of the job | — | Deleted when the job ends |

**New common API** (`commonMain/.../core/domain/crypto/`):
```kotlin
interface LocalDekSealer {
    suspend fun seal(dek: ByteArray): String          // localDek, base64, opaque (size is platform-specific)
    suspend fun open(localDek: String): ByteArray?     // null = key gone / tag failure
    suspend fun clear()                                // delete device key → every localDek dead
}
data class PreparedDek(val wrappedDek: String, val localDek: String)
class BackgroundDekPreparer(vault: MasterKeyVault, sealer: LocalDekSealer, chunkCipher: ChunkCipher) {
    suspend fun prepareNew(): PreparedDek?                       // fresh DEK (edit save-back); null if locked
    suspend fun prepareExisting(wrappedDek: String): PreparedDek? // existing DEK (export); null if locked
}
```
- Reuse `generateDek` / `wrapDek` / `unwrapDek` (`DekEnvelope.kt`) and zero every DEK copy in `finally`.
- `localDek` is an **opaque** string to common code. The size differs per platform, so nothing may assume 60 B.
- Constructor args are interfaces, no lambdas (project rule).

### Platform strategy (same model, both platforms)

| | Android | iOS |
|---|---|---|
| Today's silent master-key copies | Keystore-wrapped `foldio_master_key_device.blob` + `worker_master_key.bin` | **Raw** master key in the Keychain: DEVICE_CREDENTIAL item (`WhenUnlockedThisDeviceOnly`) + `worker.masterKey` (`AfterFirstUnlockThisDeviceOnly`), service `com.plcoding.foldio` |
| Sealer | `AndroidLocalDekSealer`: AES-256-GCM Keystore key `foldio_local_dek_key`, no user auth, StrongBox→TEE fallback (pattern: `createWorkerKey()` in `MasterKeyStore.android.kt`). Output `iv‖ct‖tag`. | `IosLocalDekSealer`: **Secure Enclave P-256** private key (`kSecAttrTokenIDSecureEnclave`, `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`, access control `.privateKeyUsage` only, so it works in BG tasks while the device is locked). `seal` = `SecKeyCreateEncryptedData(pub, eciesEncryptionCofactorVariableIVX963SHA256AESGCM, dek)` (≈113 B); `open` = `SecKeyCreateDecryptedData(priv, …)`. Hardware-bound like the Android Keystore: the private key never leaves the SE. |
| No secure hardware (emulator / simulator) | TEE/software Keystore (transparent) | Fall back to a software P-256 key stored in the Keychain with the same attributes (simulator has no SE), chosen at key-creation time and logged |
| Background context that opens `localDek` | `ExternalEditUploadWorker`, `DownloadExportWorker` | `IosExportEngine.decryptAndFinish` (URLSession delegate / `BGContinuedProcessingTask`) |
| External-edit save-back | Yes (Task 5) | **None today** (ADR-020: Android-only). The ADR states that iOS save-back must use the same `ExternalEditKeyEntity` + `localDek` flow when it's added. |
| Reinstall | App data wiped → keys and blobs gone | **The Keychain survives uninstall**, so the legacy items and an old sealer key persist and must be purged at first launch (Task 7) |

## Tasks (each ends green on both platforms + a commit)

1. **ADR-038** `docs/decisions/038-local-dek-replaces-worker-master-key.md`
   - Supersedes ADR-011; amends ADR-023 (adds `localDek`) and ADR-026 §6.
   - Content: the context table above, the key model, the "who needs which key" matrix (upload send = none, download = none, open = master key in the foreground, edit save-back and export = `localDek`), the threat model (worst case = the DEKs of in-flight jobs), and phase 2 (Worker-side upload encryption: `sourceUri` + `localDek` + `encryptedUpTo` checkpoint; Photo Picker re-pick; iOS `BGContinuedProcessingTask` budget).
   - Update `docs/decisions/README.md` and mark ADR-011 superseded.

2. **`LocalDekSealer` + `BackgroundDekPreparer`**: common interface; `AndroidLocalDekSealer` (`androidMain/.../core/domain/crypto/LocalDekSealer.android.kt`) and `IosLocalDekSealer` (`iosMain/.../core/domain/crypto/LocalDekSealer.ios.kt`, SE + simulator fallback, Keychain queries via the existing `KeychainAccess` seam / `CFBridgingRetain` pattern from `MasterKeyStore.ios.kt`). Koin binds in `PlatformModule.android.kt` / `PlatformModule.ios.kt` (replacing the worker-slot wiring at `PlatformModule.ios.kt` ~:79/:451) and the core module.
   - Tests (commonTest, iOS sim):
     - seal→open round trip
     - open after `clear()` → null
     - tampered byte → null
     - `prepareNew` with a locked vault → null
     - `prepareExisting(wrappedDek)` → `unwrapDek` equals `open(localDek)`
   - Android `androidDeviceTest` instrumented sealer test, mirroring `MasterKeyStoreWorkerSlotInstrumentedTest`.

3. **`FileDecryptor` DEK overload**: add `decryptStream(fileId, versionId, dek: ByteArray, cipherSize, readFully, write)` to `FileDecryptor` / `DefaultFileDecryptor`. The master-key overload unwraps, then delegates. Test: both overloads give identical plaintext.

4. **Export uses `localDek`**:
   - **Android:**
     - `AndroidBackgroundExportScheduler.enqueueExport` (foreground; called from `AndroidExternalEditor.download`) resolves `wrappedDek` from the `DownloadDao` COMPLETED row, otherwise `DownloadApiService.getDownloadUrl`, the same lookup `IosExportEngine.cacheHit` / `enqueueExport` use.
     - Then it calls `prepareExisting` and passes `localDek` in WorkData (`KEY_LOCAL_DEK`).
     - `DownloadExportWorker` opens `localDek` → DEK overload; it ignores the fetched `wrappedDek`.
     - Missing or unopenable `localDek` → `postTerminalFailure()`.
   - **iOS:**
     - Add `ExportJobEntity.localDek: String` (Room **18→19** migration `Migration_18_19`, registered in `CoreModule.addMigrations`; test modelled on `MigrationSeventeenToEighteenTest`).
     - `IosExportEngine.enqueueExport` seals at both insert points.
     - `decryptAndFinish` uses `sealer.open(row.localDek)`; on null → `markFailed("LOCAL_DEK_UNAVAILABLE")`.
   - Locked vault at enqueue → `DownloadLaunchResult.FAILED` (unreachable in normal use; the user is in the foreground).
   - Update the KDocs that cite ADR-011.

5. **External-edit save-back uses `localDek`**:
   - New Room entity `ExternalEditKeyEntity(docId PK, wrappedDek, localDek, createdAt)` + DAO, in the same 18→19 migration.
   - `ExternalEditCoordinator.decryptToTemp` (foreground, vault already required) upserts it via `prepareNew()` when absent, so open→close survives process death.
   - `enqueueExternalEditUpload` signature unchanged (keyed by `docId`).
   - `ExternalEditUploadWorker` reads the row, `sealer.open` → `uploadRepository.uploadExternalEdit(source, parentId, baseVersionId, existingFileId, dek, wrappedDek)`.
     - Delete the row wherever the Worker wipes the temp.
     - Missing row or null open → **keep the temp**, `Result.failure()`. `tryServeUnsyncedOfflineEdit` serves it on the next open, and the next close re-enqueues with a fresh key, so no edit is lost (ADR-026 invariant).
   - `UploadRepositoryImpl.internalUpload` takes `sealed interface UploadDek { Fresh(masterKey); Prepared(dek, wrappedDek) }`.
     - `upload()` passes `Fresh`; `uploadExternalEdit` passes `Prepared`.
     - It still `dek.fill(0)` after the encrypt pass, so the Worker passes a fresh `open()` copy each save.
     - Multiple saves in one session reuse one DEK and wrappedDek (each = a new version; random GCM nonces keep this safe).

6. **Drop the unused key from upload resume**:
   - `UploadRepository.resumeUpload(uploadId)` (no `masterKey`); `streamResume` loses the param.
   - Update `UploadWorker`, `IosUploadEngine.finalize`, and the comments in `SyncViewModel` / `FileBrowserViewModel`.
   - Delete `WorkerMasterKeyProvider` + `WorkerMasterKeyProviderTest` and the binding in `UploadModule`; update the test fakes (`UploadWorkerTestFakes`, `IosUploadTestFakes`).

7. **Delete the silent master-key slots**:
   - `MasterKeyStore`:
     - remove `enrollWorkerKey` / `unwrapWorkerKey` / `clearWorkerKey` and `EnrolmentKind.DEVICE_CREDENTIAL`;
     - add `suspend fun purgeLegacySlots()` (idempotent):
       - Android: delete the `foldio_master_key_device` + `foldio_worker_master_key` aliases and their `.blob`/`.bin` files.
       - iOS: delete the DEVICE_CREDENTIAL Keychain item + `worker.masterKey`.
       - It runs every launch until a `legacySlotsPurged` flag is set. Because the iOS Keychain survives uninstall, it also runs on the first launch after a reinstall. On iOS, with no session present, it also calls `localDekSealer.clear()` so a previous install's sealer key doesn't linger.
     - update the interface KDoc (interface docs are a required edit site).
   - Call sites:
     - `AuthRepositoryImpl` login + password unlock: drop both enrols.
     - Logout paths (~:345/:371) and `TokenRefresher` (~:115/:156): `clearWorkerKey()` → `localDekSealer.clear()`, plus an `ExternalEditKeyDao.clearAll()` `SessionCleanupParticipant`.
     - `BiometricUnlockViewModel` (~:164): drop `enrollWorkerKey`.
     - `HomeNavGraph` biometric-disable (~:861): `masterKeyStore.clear()` instead of re-enrolling DEVICE_CREDENTIAL.
     - `MainViewModel.resolveEnrolment`: remove the silent unwrap + worker refresh; call `purgeLegacySlots()` once; gate logic unchanged (it already uses `isLoggedIn` + `vault.isUnlocked`; `enrolledKind` only drives the biometric CTA).
   - Tests:
     - update `MainViewModelTest`, `AuthRepositoryImplTest`, `BiometricUnlockViewModelTest`, `SettingsViewModelTest`, `TestFakes`;
     - replace `MasterKeyStoreWorkerSlot*Test` with purge tests (legacy alias + blob present → gone after purge; no-op when absent).

8. **Docs + memory**: `docs/deviations/` only if a spec AC cited the worker slot (grep `ADR-011` in `docs/spec-sections`). PR body includes a Manual Verification section (`kmp-pr-manual-test-protocol`; strict-scope crypto/Worker).

## Review focus (edge cases to test)

- Upgrade with an **in-flight external-edit save-back** (no key row) → temp kept, re-served on the next open, never wiped.
- Upgrade with a **queued export** (no `localDek`) → clean terminal failure + notification; re-tap works.
- **Logout mid-export / mid-save-back** → `sealer.clear()` makes the Worker's open return null → terminal, no crash, no plaintext left (export abandons the MediaStore pending entry).
- **Biometric disable** while unlocked → no DEVICE_CREDENTIAL re-enrol; the next cold start goes to password unlock.
- **StrongBox absent** → TEE fallback works (Android instrumented test on an emulator).
- **iOS: device locked after first unlock** while an export finishes in the background → the SE key (`AfterFirstUnlockThisDeviceOnly`) still decrypts; before first unlock after a reboot → `open` returns null → the row stays AWAITING_DECRYPT and retries on the next foreground (today's `unwrapWorkerKey() == null` behaviour).
- **iOS: reinstall with stale Keychain items** → after first launch no `worker.masterKey` / DEVICE_CREDENTIAL item remains (iOS test via the `KeychainAccess` fake + manual check on a device).

## Verification

- Build: `./gradlew :composeApp:compileAndroidMain :composeApp:compileTestKotlinIosSimulatorArm64`
- Tests: `./gradlew :composeApp:iosSimulatorArm64Test`. Android instrumented: `./gradlew :composeApp:connectedAndroidDeviceTest`. Expect only main's 8 known pre-existing failures.
- Grep gates: no `WorkerMasterKeyProvider|enrollWorkerKey|unwrapWorkerKey|clearWorkerKey|DEVICE_CREDENTIAL` in `src/*Main`.
- iOS-specific: commonTest on the simulator covers the software-fallback sealer. The **Secure Enclave path is only exercised on a physical iPhone**: lock the screen during an export (ADR-035 method) and confirm it completes. Reinstall and confirm via a debug Keychain dump that the legacy items are gone.
- Device test (Android + iOS):
  1. upgrade over the current build → `run-as … ls files/` shows no `worker_master_key.bin` / `foldio_master_key_device.blob`;
  2. upload 50 MB, background, kill the app → completes;
  3. export to Downloads, kill the app mid-way → completes, and the file opens;
  4. external edit → save → kill → new version appears;
  5. logout during an export → it fails cleanly;
  6. biometric on/off + cold start unlock.
