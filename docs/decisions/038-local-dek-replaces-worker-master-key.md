# ADR-038 — Background work holds a per-file `localDek`, never the master key

**Status:** Accepted
**Date:** 2026-12-07
**Specs:** 003 (Upload & Download), 008 (Offline Access), 014 (Reliability), 015 (Security)
**Supersedes:** [ADR-011](011-worker-accessible-master-key.md) (Worker-accessible master key)
**Amends:** [ADR-023](023-per-version-dek-envelope-encryption.md) (adds the device-local DEK envelope), [ADR-026](026-edit-envelope-cache-and-offline-edit.md) §6 (save-back key source)
**Plan:** [docs/superpowers/plans/2026-12-07-local-dek-replaces-worker-master-key.md](../superpowers/plans/2026-12-07-local-dek-replaces-worker-master-key.md)

## Context

ADR-011 gave background Workers the **whole account master key** through a silent slot (no user auth). It was refilled on every login and unlock, and, after Issue 3, on every cold start through a second silent copy, the DEVICE_CREDENTIAL blob:

| Slot | Android | iOS |
|---|---|---|
| DEVICE_CREDENTIAL | `foldio_master_key_device` Keystore key + `foldio_master_key_device.blob` | **Raw** master key in the Keychain (`WhenUnlockedThisDeviceOnly`, no access control) |
| Worker | `foldio_worker_master_key` Keystore key + `worker_master_key.bin` | **Raw** master key in the Keychain, `worker.masterKey` (`AfterFirstUnlockThisDeviceOnly`) |

Since Issue 3, the DEVICE_CREDENTIAL blob unlocks nothing (cold start always routes to the unlock screen). Its only remaining job is the silent unwrap in `MainViewModel.resolveEnrolment()` that refills the worker slot.

An audit of what the background actually does with the master key:

| Background consumer | Uses the master key for |
|---|---|
| `UploadWorker`, `IosUploadEngine.finalize` → `streamResume` | **Nothing.** The parameter is `@Suppress("UNUSED_PARAMETER")`; chunks were encrypted before the Worker was enqueued. |
| `ExternalEditUploadWorker` → `uploadExternalEdit` | `generateDek()` + `wrapDek()`, i.e. one new DEK |
| `DownloadExportWorker` (Android), `IosExportEngine.decryptAndFinish` (iOS) | `unwrapDek(wrappedDek)`, i.e. one existing DEK |

Every real use needs **one file's DEK**. Yet anything able to run code as the app on an unlocked device could silently obtain the key to the **entire account**.

## Decision

### 1. The master key is never persisted silently

The master key lives in the RAM vault while the session is unlocked. The only persisted copy is the **opt-in biometric blob** (user-auth on every use). The DEVICE_CREDENTIAL blob and the worker slot are deleted on both platforms, including a one-shot purge of the legacy items. On iOS the purge also runs after a reinstall, because the Keychain survives uninstall.

### 2. Two envelopes per DEK, with different jobs

| | `wrappedDek` (ADR-023, unchanged) | `localDek` (new) |
|---|---|---|
| Sealed under | Master key (AES-256-GCM) | One device sealing key (below) |
| Who can open it | The user, on **any** device, once unlocked | **This** device, with no user present |
| Purpose | Reading the file: open, preview, edit, offline, new device, server-side restore and copy | Letting a background job encrypt or decrypt **one** file |
| Stored | Server version row plus local rows | The job's own row or WorkData |
| Lifetime | As long as the version exists | Deleted when the job ends (an Android export's copy stays in WorkManager input data until WorkManager prunes the finished work); every one is invalidated on logout |

`localDek` is opaque to common code: its size differs per platform.

### 3. One device sealing key for all files

There's no Keystore or Keychain entry per file. A single key seals every `localDek`.

| | Android | iOS |
|---|---|---|
| Key | AES-256-GCM Keystore key `foldio_local_dek_key`; no user auth; StrongBox preferred, TEE fallback | **Secure Enclave P-256** key (`kSecAttrTokenIDSecureEnclave`, `AfterFirstUnlockThisDeviceOnly`, `.privateKeyUsage`); ECIES `eciesEncryptionCofactorVariableIVX963SHA256AESGCM` |
| Without secure hardware | Software Keystore (transparent) | Software P-256 key in the Keychain with the same attributes (simulator) |
| Property | Key material never leaves the TEE/StrongBox | Private key never leaves the Secure Enclave |

No user auth is required: Workers run with nobody present. Background work remains blocked before the first unlock after a reboot (Android direct-boot; iOS `AfterFirstUnlock`).

### 4. Who needs which key

| Flow | App part (foreground, unlocked) | Background part |
|---|---|---|
| Login / unlock | Password → `wrappingKey` → master key, or biometric blob → master key | — |
| Upload | Master key wraps a fresh DEK into `wrappedDek`; the app encrypts the chunks; it enqueues | `UploadWorker` sends ciphertext + `wrappedDek`. **No key.** |
| Download (offline) | — | Stores ciphertext + `wrappedDek` as-is. **No key.** |
| Open / preview | Master key → `wrappedDek` → DEK → stream plaintext (decrypted on demand, preferably never to disk) | — |
| Export to Downloads | Master key → `wrappedDek` → DEK → seal into `localDek` → enqueue | Worker: `localDek` → DEK → decrypt → write |
| External-edit save-back | At edit open: fresh DEK → `wrappedDek` + `localDek`, persisted per document | Worker: `localDek` → DEK → encrypt → upload with `wrappedDek` |

Background code paths always use `localDek` and never consult the vault, so the same path runs whether or not the session is unlocked. If `localDek` cannot be opened (key cleared by logout, or a Keystore failure), the job fails cleanly: an export shows a failure, and an edit keeps its temp file so it's re-served on the next open, which replaces a dead key, and the upload is picked up at the queued Worker's next attempt (the ADR-026 invariant). A `localDek` that fails to open once is not deleted, since the failure may be transient.

## Alternatives considered

- **Keep ADR-011 (master key in a silent slot).** Rejected: the blast radius is the whole account for a need that is always one file.
- **Import the master key into the Keystore as a non-exportable key** (wrap and unwrap DEKs in hardware). It's strong on Android, but the iOS Secure Enclave cannot hold symmetric AES keys, which breaks the parity principle. It also still gives the background silent access to every DEK.
- **No background crypto at all** (everything waits for the user to unlock). Rejected: export and save-back must survive process death (CLAUDE.md §Reliability).
- **One Keystore entry per DEK.** It gives no security gain over one sealing key, and it means key-store churn and slow StrongBox operations per file.

## Consequences

- **Worst case on a compromised device:** the DEKs of jobs in flight at that moment, never the master key.
- **Behaviour change:** on upgrade, exports or save-backs already queued under ADR-011 have no `localDek`. Exports fail once (re-tap works); edits are re-served from their kept temp file on the next open, which prepares a key, and are picked up at the queued Worker's next attempt.
- **Disabling biometric unlock** no longer re-enrols a silent copy; the next cold start uses password unlock.
- **External-edit save-back with a missing or unopenable key** keeps the temp and returns `Result.retry()`, not failure: a finished work would let the next open overwrite the edit and the sweeper reap it. A document that is never reopened retries with WorkManager backoff until logout cancels it.
- **Android export of a file not cached locally** now fails right away while offline instead of queueing, because the foreground must resolve `wrappedDek` first. Cached files still export offline.
- **Cold start with no session** also clears a leftover biometric blob and the local DEK sealing key, because the iOS Keychain survives uninstall.
- **Password unlock** no longer replaces an existing BIOMETRIC enrolment.
- **Every logout, including server-side session revocation, invalidates every `localDek`.** User logout runs it after the cleanup participants; forced logouts (failed token refresh, SSE `SESSION_REVOKED`, terminal SSE 401/403) share `ForcedSessionTeardown`. Each step is guarded, so a failing one can't skip localDek invalidation or keep the session alive.
- **ADR-023's per-version DEK is relaxed to per edit session** on save-back edge paths: a `Transient` retry after the server accepted initiate, or a failed key discard, uploads a second version under the same DEK. Confidentiality holds (random 96-bit nonces), but the chunk AAD carries no `versionId`, so a malicious server could splice chunks between two such versions with the same `chunkCount`. Accepted: it needs a hostile server and only affects the user's own consecutive edits of one document.
- **Foreground upload resume** no longer requires an unlocked vault: resume only sends existing ciphertext.
- **Test gap:** the Android `androidDeviceTest` source set has pre-existing compile errors (not caused by this branch), so the Worker instrumented tests were updated but not run.
- **Room 18 → 19:** `export_jobs.localDek` and a new `external_edit_keys` table.
- `UploadRepository.resumeUpload` loses its unused `masterKey` parameter. `WorkerMasterKeyProvider` is deleted.

## Phase 2 (separate plan)

Upload encryption still runs in the app before the Worker is enqueued, so a 1 GB file encrypts while the app process is alive. Phase 2 moves the encryption pass into `UploadWorker` with this same model:
- The app part creates the DEK, `wrappedDek` and `localDek`, plus a `sourceUri` with a persistable grant.
- The Worker encrypts with an `encryptedUpTo` checkpoint and resumes after process death.

Open points for phase 2:
- Photo Picker URIs can't be made persistable, so the user re-picks if the app is killed before encryption finishes.
- `ciphertextSha256` is required at `/uploads/initiate`, which forces encrypt-then-upload unless the API changes.
- The iOS `BGContinuedProcessingTask` time budget for large files.
