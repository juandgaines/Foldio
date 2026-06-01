# 15. Security

## 15.1 Overview

**Problem statement**
Foldio stores personal and potentially sensitive files. A lost device, a backup restore to an untrusted machine, or a compromised backend must not expose readable file content. Security is designed in — encryption at rest on the device, secure token storage, and backend credential isolation are non-negotiable.

**Goals**
- Backend credentials never reach the client
- Session tokens stored securely — short-lived in memory, long-lived encrypted on disk
- All locally cached files encrypted at rest
- Sensitive metadata fields encrypted in local storage
- Encrypted files excluded from automatic device backups

**Out of scope**
- End-to-end encryption (the server can read file content in v1)
- Hardware security module integration beyond the platform's standard Keystore

---

## 15.2 Behavioral Requirements

> **Why this matters:** A lost or stolen device is a realistic scenario. If locally cached files can be read by anyone who finds the phone, the app has failed its most basic security responsibility. The same applies to a backup restored onto an untrusted device.

- Backend credentials — API keys, service tokens, and infrastructure secrets — must never be transmitted to or stored on the client app
- The app must maintain authenticated sessions that do not require the user to re-enter credentials on every action
- All locally cached files must be protected against unauthorized access if the device is accessed by someone other than the owner
- Sensitive metadata — such as file names and folder names — must be protected in local storage; non-sensitive identifiers and timestamps need not be
- Session credentials must be stored according to their sensitivity — credentials that grant long-term access require stronger storage protection than those that expire quickly
- Locally stored app data must not be exposed through the device's automatic cloud backup mechanisms

---

## 15.3 Acceptance Checklist

**Credential isolation**
- [ ] Inspecting any outgoing API request from the client shows only the user's session token — no API keys, service tokens, or infrastructure secrets are present

**Session token handling**
- [ ] When the access token expires, the client refreshes it transparently — the action completes normally and the user is not shown a login screen
- [ ] When the refresh token expires, the user is taken to the login screen and must re-authenticate

**Encryption at rest**
- [ ] Inspecting a cached file directly on the device file system shows only unreadable encrypted bytes — not the original file content
- [ ] Inspecting the local database file directly shows that file names and folder names are not stored as readable plain text

**Backup exclusion**
- [ ] Restoring a device from an automatic cloud backup does not include any locally stored Foldio files or database contents

**Decryption failure**
- [ ] When the platform secure storage is unavailable for a cached file, a clear error is shown and the option to re-download is offered
- [ ] No corrupt or garbled content is displayed when decryption fails

---

## 15.4 Implementation Notes — Per-version DEK envelope (2026-06-01)

Per ADR-023 "Per-version DEK envelope encryption":

- **Envelope identity is carried by a per-version `wrappedDek`**, not by per-chunk AAD binding. Each file version has its own random 32-byte Data Encryption Key (DEK), generated client-side at upload time, wrapped under the user's masterKey (which is the Key Encryption Key, "KEK"), and persisted on the version row as a base64 string. The masterKey itself **never encrypts chunks directly** — it only wraps DEKs.
- **The per-chunk AAD authenticates chunk position only** — `chunkIndex`, `chunkCount`, `isLastChunk`. `fileId` and `versionId` are deliberately absent from the per-chunk AAD.
- **Server-side ciphertext copy IS permitted under zero-knowledge** and is the primary mechanism behind restore (`POST /content-items/{id}/versions/{vId}/restore`) and cross-file copy (`POST /files/{sourceFileId}/copy`). The server byte-copies the source version's encrypted chunks + `wrappedDek` onto the new row; the client side does **no** re-encryption, and the new row decrypts cleanly because the wrap is AAD-free (so unwrap doesn't depend on a row id the server controls).
- **The wrap is AAD-free** — `wrappedDek = base64( AES-256-GCM(plaintext = dek, key = masterKey, iv = random12, aad = <empty>) )`. The 60-byte raw envelope is `nonce(12) ‖ ciphertext(32) ‖ tag(16)`.
- **Per-chunk nonces are random** (CSPRNG per chunk), read from the wire — no longer HKDF-derived from `(masterKey, fileId, versionId, chunkIndex)`.
- **Threat-model coverage**: a server that swaps a `wrappedDek` either fails the unwrap tag (different KEK = cross-user) or unwraps cleanly but fails the per-chunk AEAD tag because the wrong DEK is used (within-user). No partial plaintext is ever returned.

See `docs/decisions/023-per-version-dek-envelope-encryption.md` for the full rationale, and `docs/zero-knowledge-auth-guide-v5.md` §14 for the field-level reference card.

---
