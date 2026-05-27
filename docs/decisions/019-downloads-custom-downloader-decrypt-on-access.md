# ADR-019: Downloads — custom downloader, ciphertext-at-rest, decrypt-on-access (R5.4)

**Status:** Accepted (4-feature program; Phase 0.0)
**Date:** 2026-05-27
**Related:** [ADR-011](./011-worker-accessible-master-key.md) (Worker key), [ADR-013](./013-persistent-temp-cipher-store.md) (temp cipher store), [ADR-018](./018-unified-transfers-surface.md) (unified transfers), [ADR-020](./020-external-edit-saf-documents-provider.md) (external-edit consumes the same decrypt path); spec `003-upload-download`, `008-offline-access`, `015-security`

## Context
Files are stored as **per-chunk AES-256-GCM ciphertext** sealed directly under the 32-byte master key; the nonce = `HKDF(masterKey, fileId‖versionId‖chunkIndex)` and the AAD binds the same coords (`ChunkCipher.kt`). `GET /files/{id}/download` returns a **15-minute presigned URL** to that ciphertext. Spec 015 requires **"all locally cached files encrypted at rest."** There is currently **no decrypt path** (`ChunkCipher.open()` exists but is unused — the R5.4 gap), and no download feature.

We evaluated using the OS download facilities (Android `DownloadManager`, iOS background `URLSession`).

## Decision
**Build a custom downloader; do NOT use the OS download manager.** Rationale (each is disqualifying):
- It runs out-of-process and **cannot access the master key** (Keystore/Keychain-gated; ADR-011).
- It **cannot decrypt** the per-chunk ciphertext or post-process bytes.
- Android `DownloadManager` **cannot write to app-private storage** and would expose plaintext in shared storage — violating spec 015.

The downloader:
1. **Fetches ciphertext** via the presigned URL (Ktor), handling 15-min expiry by re-requesting a fresh URL.
2. **Stores ciphertext at rest** under `filesDir` / `NSDocumentDirectory` (mirroring `TempCipherStore`; never `cacheDir`/`NSTemporaryDirectory`, which the OS can reclaim). The cache *is* the encrypted bytes — satisfying "encrypted at rest" with no separate re-encryption.
3. **Decrypts on-access** via a shared `FileDecryptor` (the R5.4 foundation): when the user opens/previews an offline file, read the cached ciphertext chunks, reconstruct nonce/AAD locally, `ChunkCipher.open()` → plaintext to the renderer only. Plaintext is never persisted as plaintext and never logged.
4. **v1 is foreground** (download while the app is open). Background download scheduling (Worker/BGTask using `WorkerMasterKeyProvider`) is deferred (replan: out for v1).

`DownloadRepository` (commonMain): `queueDownload` / `pauseDownload` / `cancelDownload` / `evictDownload` / `observeDownloads()`. State persisted in a Room **v5→v6** `downloads` table (mirrors `PendingUploadEntity`). Progress projects into the Sync feed (ADR-018).

## Consequences
- **`FileDecryptor` is a shared foundation (Phase 0b)** consumed by Downloads AND External-Edit (ADR-020) and future Preview (spec 004) — built once, not duplicated.
- Resume across the 15-min URL window needs re-signing (`GET /files/{id}/download` again); ciphertext is deterministic per `(fileId,versionId,chunkIndex)` so re-fetched bytes match.
- Background scheduling, concurrent-download caps, and proxy-FD streaming are future work.
- Offline files remain readable with no network (spec 008): the ciphertext + the in-memory master key are all that's needed.
