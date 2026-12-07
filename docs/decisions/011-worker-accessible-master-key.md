# ADR-011: Worker-accessible master key for background uploads

**Status:** Superseded by [ADR-038](038-local-dek-replaces-worker-master-key.md) (2026-12-07)
**Date:** 2026-05-19
**Context PR:** #99 (R5.1)

## Context

R5.1 ships the encrypted upload pipeline. The pipeline reads the master key from `MasterKeyVault` (in-memory only) — populated by the foreground biometric / password unlock at login. When `MasterKeyVault.get()` returns null, the pipeline fails fast with `UploadError.VaultLocked` (AC-R5-1-037).

R5.2 will wire `UploadWorker` (Android WorkManager) and `BGTaskScheduler` (iOS) to make uploads survive process death and reboot per CLAUDE.md §Reliability ("Uploads survive app kill and device restart"). But Workers run in the app process AFTER process death — when the in-memory vault is empty. Two paths:

- **(a)** The Worker posts a notification deep-linking into the foreground app for biometric unlock, then resumes upload after the user authenticates.
- **(b)** The Worker reads the master key from a secure-storage slot that survives process death without user interaction. Foreground biometric unlock populates the slot; background work consumes it silently.

## Decision

**Take path (b).** Foreground biometric unlock writes the unwrapped master key to a Worker-accessible secure-storage slot. Background Workers read the slot directly and never re-prompt biometric mid-upload.

**Android implementation (R5.2):**
- Keystore-backed AES key with `setUserAuthenticationRequired(false)`.
- The unwrapped master key is sealed under this Keystore key and persisted to disk (e.g., `EncryptedFile` under app-private storage or a SharedPreferences entry).
- Any in-process consumer (foreground UI, WorkManager Worker) can decrypt the on-disk blob — the device-lock screen still gates whether the Worker runs at all (`WorkManager` does not schedule when the device is in direct-boot mode before user-unlock).

**iOS implementation (R5.2):**
- Keychain item with `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`.
- Same property: the first device unlock after boot is the gate. `BGTaskScheduler` invocations after that point can read the item without user interaction.
- `kSecAttrSynchronizable = false` (item does not leave the device — iCloud Keychain sync is opt-out for ZK content).

**Lifecycle:**
- Foreground login → biometric unlock derives KEK → unwraps master key → `MasterKeyVault.set(masterKey)` AND writes the unwrapped key into the Worker-accessible slot.
- Foreground logout → clears both the vault AND the Worker-accessible slot. Next launch requires biometric again.
- Password change → re-wraps the master key with the new KEK and updates the Worker-accessible slot.

## Why not (a) re-prompt biometric in background

Re-asking the user mid-upload is the wrong UX:

- A typical upload runs over Wi-Fi while the device is in the user's pocket or on a charger. The user is not looking at the screen. Posting a "biometric required" notification interrupts an operation they thought was already complete.
- iOS does not allow apps to invoke biometric UI from a background task at all (`LAContext` requires a foreground UIApplication state). The Worker would have to either fail or send a notification and wait for foreground entry — the same UX disaster.
- WorkManager already retries with exponential backoff. Compounding that with biometric re-prompt creates unpredictable upload completion windows.

## Why this is still safe

- The master key on disk is sealed under platform-secure hardware (Android Keystore TEE; iOS Secure Enclave-backed Keychain). An attacker without device-level access cannot extract it.
- The Worker runs in the same process as the foreground app — same process boundary, same attack surface as if the user were looking at the screen.
- The device-lock screen is the user-facing gate: when the device is locked (direct-boot mode), neither WorkManager nor `BGTaskScheduler` runs, so the slot is inaccessible.
- The slot is per-device (no Keychain sync). Stolen-device threat is unchanged from the current architecture.

## Alternatives considered

| Option | Why rejected |
|---|---|
| (a) Notification + foreground biometric prompt | Wrong UX (see above); iOS can't do it at all from background. |
| Persistent master key in shared storage with no Keystore wrap | Violates §015 Security spec — at-rest content must be encrypted under platform-secure storage. |
| Decrypt at upload time using the wrapped key + cached KEK | Requires caching the KEK somewhere; ends up isomorphic to caching the master key directly. Adds complexity without security improvement. |
| Per-Worker biometric unlock with `BiometricPrompt.PromptInfo.setDeviceCredentialAllowed(true)` and fallback to PIN | Still requires foreground UI; doesn't solve the background-only case. |

## Consequences

- **Pro:** Background uploads are silent, complete reliably, match user mental model ("I started this upload; it should finish").
- **Pro:** Survives process death + device restart per the reliability spec.
- **Con:** The master key is on disk (sealed) for the lifetime of the login session. If the platform-secure storage is compromised (e.g., a Keystore extraction attack on an old Android version), the key is exposed. Mitigation: minimum API level 29 (Android 10) where Keystore hardware-backed signing is widely available; biometric-bound keys still possible for highest-security UX flavors.
- **Con:** Logout MUST clear the slot synchronously. Failure to clear is a real security leak. Implementation must include a logout integration test.

## References

- `UploadError.VaultLocked` KDoc in `composeApp/src/commonMain/kotlin/com/plcoding/foldio/upload/domain/UploadError.kt`
- `docs/spec-sections/015-security-spec.md`
- `docs/zero-knowledge-auth-guide-v5.md` §10/§11 (master key lifecycle)
- ADR-005 (MasterKey not data class), ADR-006 (MasterKeyVault vs MasterKeyStore), ADR-007 (session storage encryption asymmetry)
