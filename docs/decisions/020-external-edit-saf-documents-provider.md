# ADR-020: External-Edit — SAF DocumentsProvider; edit captured on CLOSE as a new version

**Status:** Accepted (4-feature program; Phase 0.0)
**Date:** 2026-05-27
**Related:** [ADR-019](./019-downloads-custom-downloader-decrypt-on-access.md) (shared `FileDecryptor`; download-gating), [ADR-011](./011-worker-accessible-master-key.md) (key access), [ADR-013](./013-persistent-temp-cipher-store.md) (app-private cipher store); spec `005-file-versioning`, `007-conflict-resolution`, `015-security`

## Context
The app has no built-in editor. Users must edit vault files with whatever third-party Android app handles the type, and every edit must return as a **new encrypted version**. The existing SAF **client** role (ingestion: user picks a file → stored as the first version, `FilePicker.android.kt`) is a one-time snapshot and **stays unchanged**. Editing is the opposite, **provider** role (data out → back in) over the same vault.

The user settled the crypto model: **use the current implementation** — content sealed AES-256-GCM directly under the master key with `versionId` in the nonce derivation (`ChunkCipher.kt`). Versions are already cryptographically independent because `versionId` salts every nonce. **Per-file/per-version DEK envelope is explicitly NOT v1** (future hardening). A new version is minted by the existing upload pipeline: `UploadRepository.upload(modifiedBytes, baseVersionId = currentVersionId)` → `/uploads/initiate` OCC → server `ContentVersion` (409 on conflict, spec 007).

## Decision
Implement an Android **`DocumentsProvider`** (androidMain), registered in the manifest with `android:permission="android.permission.MANAGE_DOCUMENTS"` + a `DOCUMENTS_PROVIDER` intent-filter so **only the system binds**; the system mediates scoped, temporary URI grants to editors.

- **Metadata only on query.** The provider exposes vault entries as documents (name, mime, size, `FLAG_SUPPORTS_WRITE`). Plaintext size comes from `ItemEntity` — **no decryption during metadata queries.**
- **Entry point = "Edit" in the file actions bottom sheet** (`FileBrowserScreen.kt`), app-initiated (file id known), not the system picker. **Download-gating:** if the file is offline-available (ADR-019 cache) → edit directly; else `queueDownload` first (progress shows in the Sync feed, ADR-018), then edit on completion.
- **Edit round-trip:** app fires `ACTION_EDIT` with a single temp R/W grant keyed by the stable document id → editor opens via the content resolver → `openDocument` decrypts the cached ciphertext to an **app-private no-backup temp** via the shared `FileDecryptor` (ADR-019) and returns a file handle + close-listener.
- **Version is created on CLOSE, not save.** When the editor closes the handle, the listener reads the modified temp plaintext, encrypts it as the **next version of the same entry** via `upload(baseVersionId = currentVersionId)`, calls `notifyChange`, then **securely wipes the temp and revokes the grant.**

## Invariants / security
- Decryption targets **app-private storage only** (internal/no-backup) — never shared/external.
- Exactly one editor per decrypted file via a single temporary grant, revoked on completion.
- All crypto off the main thread. Plaintext window minimised (wipe immediately after sealing; flash erasure is best-effort, so short lifetime is the real protection). **Plaintext never in logs.**
- **Per-document lock** serialises concurrent edits. **Read-only** opens produce no version. **Close-with-error** produces no version. **Orphaned temps** (editor crash / never-close) are swept on next launch (directory sweep + TTL).
- Accepted limitation: while the editor holds the file, plaintext exists in the app cache and the editor's process — the OS provides no cryptographic control once handed off.

## Consequences
- **Common code:** reuse the existing entry/version model (`ItemEntity` + server `ContentVersion` + `currentVersionId`), `ChunkCipher`, and the upload pipeline. **No new DEK storage** (settled model).
- **Android-only.** iOS (File Provider extension) + desktop (temp file + default-app launch + filesystem watcher) are separate future implementations, not shared logic.
- **Future hardening:** a proxy file descriptor serving reads/writes on demand (decrypt/re-encrypt in memory, no full plaintext on disk) — requires a chunked seekable layout. Per-version DEKs would make per-version revocation/sharing feasible. Both tracked, out of v1.
