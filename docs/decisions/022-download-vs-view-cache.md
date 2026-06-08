# ADR-022: `DownloadCacheStore` vs `ViewCacheStore` — two-store model with auto-migration

**Status:** Proposed (Phase 6c device triage, issue #10).
**Date:** 2026-05-28.
**Related:** [ADR-019](./019-downloads-custom-downloader-decrypt-on-access.md) (custom downloader + ciphertext-at-rest + decrypt-on-access), [ADR-020](./020-external-edit-saf-documents-provider.md) (External-Edit via SAF + version-on-CLOSE), [ADR-021](./021-client-owned-file-and-version-ids.md) (client-owned `fileId` + `versionId`); GitHub issues #147 (D2 implementation), #150 (D5 rename/delete cache alignment — direct dependency); spec `008-offline-access`, `007-conflict-resolution`, `006-multi-device-sync` (`FULL_SYNC_REQUIRED` reference recovery).

## Context

After ADR-019 the app ships a single persistent `DownloadCacheStore` keyed by `(fileId, versionId)` for offline files. ADR-020's External-Edit and the related Open-with/View paths reuse the same store — so a read-only view of a non-Downloaded file currently leaves a persistent ciphertext sitting around indefinitely, and there is no way to distinguish "the user pinned this for offline" from "the user just looked at it once." The user's device-test feedback (issue #10) explicitly asked for the distinction:

> There should be a distinction between download and the options edit and view. Download we should be able to see the offlines, while edit and view should be cached and perhaps cleaned when no need it any longer.

The Phase 6c sweep also implicitly assumed Edit/View were short-lived but the cache contract doesn't enforce it. And we don't yet handle the case where Edit produces a new version of a Downloaded file — the user's "Available offline" status should follow the file, not freeze on the version they downloaded.

The user's clarifying question — "what should be the correct practice if I can at some point edit files from the downloads?" — is the crux. The answer below ("auto-migrate Downloads on version advance") is what makes Edit-from-offline feel correct and what cleanly decouples the two cache lifecycles.

## Decision

Two stores with **disjoint lifecycles** plus an **auto-migration** of Downloads when a new version is produced.

### 1. `DownloadCacheStore` (persistent)

- **User intent:** "I want this file offline forever."
- **Location:** `filesDir` on Android / `NSDocumentDirectory` on iOS. Survives app/process death and OS storage pressure (jetsam).
- **Eviction:** explicit only (user removes via Offline Files row) **or** automatic on `ITEM_DELETED` via SSE / batch-delete completion.
- **Key semantics:** keyed by `fileId` semantically. The row tracks the *current* `versionId`; the on-disk file is named `(fileId, versionId)` but the row replaces the version pointer as new versions arrive (see §3 auto-migration).

### 2. `ViewCacheStore` (transient, NEW)

- **User intent:** "I just want to look at this once."
- **Location:** `cacheDir` on Android / `NSCachesDirectory` on iOS. OS-evictable acceptable here (unlike Downloads which must survive jetsam).
- **Eviction:** TTL (24h default) + on-app-background (best-effort) + on item-delete.
- **Key:** `(fileId, versionId)`.

### 3. Auto-migration on new version (the bit that makes "Edit from offline" feel right)

When `UploadRepository.upload(existingFileId = X)` completes successfully — i.e. an Edit save-back or any in-app new version on a Downloaded file — the downloads pipeline:

1. Detects the new `currentVersionId` for `fileId X`.
2. Triggers `DownloadRepository.queueDownload(X, V_new)` (background, same constraints honour Wi-Fi-only — see issue #145).
3. On `COMPLETED`, **atomically swaps**: the `downloadDao` row's `currentVersionId` becomes `V_new`, and the `V_old` ciphertext file is deleted.
4. The same trigger fires on **SSE-driven `ITEM_VERSION_CREATED`** so "another device uploaded a new version of a file I have offline" is handled identically.

This means **Downloads track the live version, not a snapshot.** The user's mental model — "I made this available offline" — survives every edit, by their device or any other device.

### 4. Read path

For Edit, View, and Share decrypt:

1. Probe `DownloadCacheStore` first (cache hit ⇒ no network).
2. Fall back to `ViewCacheStore`.
3. Fall back to network (presigned-URL fetch via `FileContentResolver.loadPlaintext`).
4. On a network fetch, write the envelope to **`ViewCacheStore`** (NOT `DownloadCacheStore` — pinning for offline is a separate explicit action; reads don't accidentally pin).

## Invariants / security

- A `(fileId, versionId)` pair **never lives in both stores at once.** `Download` outranks `View`; `queueDownload` on a `fileId` evicts any matching `View` entries first.
- **Eviction order is bytes-then-row** for crash safety: wipe the ciphertext file, then delete the Room row. The row is the source of truth for "should this file exist on disk?"; an orphan file is harmless and gets swept on launch.
- `ViewCacheStore` writes are best-effort. A write failure is logged but doesn't fail the read (the bytes were already returned in memory).
- Both stores honour CLAUDE.md "encrypted at rest" — the bytes are AES-GCM ciphertext envelopes, never plaintext. The encryption model is unchanged from ADR-019/020/021: master-key-direct with `versionId`-salted nonces (no per-version DEK envelope — explicitly future-hardening).

## Reference recovery across metadata invalidation (`FULL_SYNC_REQUIRED`)

When the SSE cursor falls out of the server's 5-minute retention window the client receives `FULL_SYNC_REQUIRED` (`docs/backend-api/05-sse-events.md`) and re-fetches the item tree from `GET /files` — a **wipe-and-repopulate of the metadata (items) table.** The downloaded ciphertext blobs must survive this and stay re-findable. The model:

- **The blob reference is never stored in the synced metadata.** `DownloadCacheStore` / `ViewCacheStore` are **separate durable stores**, keyed by `(fileId, versionId)`, with lifecycles disjoint from the items table (per the Decision above). A full metadata re-sync rebuilds the *tree*, not the *bytes*.
- **`FULL_SYNC_REQUIRED` MUST NOT delete from the cache stores.** The re-sync transaction that clears/repopulates items is scoped to the items table only. `downloads` / `view_cache` rows are explicitly **outside that delete scope.** This is the single most important invariant here — if the download flags lived *in* the item row, a re-sync would orphan every offline blob.
- **Recovery = re-join on the stable key.** After re-populating items from `GET /files`, each refreshed record carries the server's current `versionId`. Look the blob up in the cache store by `(fileId, versionId)`:
  - match ⇒ cached blob is current, reuse, no re-download;
  - `versionId` advanced ⇒ the cached blob is now a *stale version* (bytes retained per Data Durability; auto-migration §3 re-pulls `V_new`).
- **Store a relative handle, never an absolute path.** Rows persist the `(fileId, versionId)` key + a cache-root-relative segment; the absolute path is reconstructed at access time from the live `filesDir` / `NSDocumentDirectory` root. The absolute base is **not durable** — it shifts across reinstall, backup/restore, and OS data-dir migration.
- **Deterministic path as fallback.** The on-disk name is derived from the key (`(fileId, versionId)`), so even a lost cache row can be re-indexed by probing the expected location — the filesystem is the ground truth, the Room row is a fast index over it (same belt-and-suspenders as `DiskLruCache`'s journal + deterministic filenames).
- **Reconcile on launch.** Left-join cache store → items: row-without-file = evicted (drop the row's claim, keep the durability record); file-without-row = re-index via the deterministic path. Mirrors the existing orphan-sweep noted under Invariants.

**Industry validation (research 2026-06-03).** This is the recognised standard, and the stronger of the two production variants. Google's app-storage guidance: persist a logical key + relative path and resolve the root at runtime — storing the raw absolute path is the documented anti-pattern. OSS sync clients (Nextcloud `FileDataStorageManager`, ownCloud `OCFileEntity`) keep `storage_path` + `etag` in one row and survive refresh by *never clearing `storage_path`* (careful column-hygiene); our separate-store design achieves the same guarantee **structurally** rather than by discipline — the right call given our re-sync is a wipe-and-repopulate. `versionId` as the staleness join key is exactly how those clients (`etag`) and Dropbox (`rev`) detect "is my cached copy still valid." Disk-cache libraries (OkHttp `Cache`, Coil, Glide, `DiskLruCache`) all reconstruct `root + transform(key)` at runtime rather than storing per-entry absolute paths, confirming the deterministic-reconstruction fallback.

**Pitfalls to enforce in code:**
1. Keep `downloads` / `view_cache` out of the `FULL_SYNC_REQUIRED` delete transaction (orphan-on-resync is the #1 trap).
2. PK on `(fileId, versionId)`, not `versionId`/etag alone — so version history coexists and a re-download never collides with a still-referenced blob.
3. Pin the key→filename derivation forever; changing the recipe orphans every blob (version the scheme if it must change).
4. Atomic publish (write `.tmp` → fsync → rename) so a kill mid-write never leaves a torn blob the row claims is present.
5. Name/locate by the plaintext `(fileId, versionId)` key, never by hashing ciphertext — the AES-GCM envelope's per-coord nonce makes ciphertext non-deterministic.

## Consequences

- **New `ViewCacheStore`** — commonMain interface + Android/iOS impls + Koin bindings + a TTL sweep on launch like `EditTempSweeper`.
- **`FileCacheRouter`** thin wrapper that probes Downloads → View → network in order. Edit, View, and Share all route through it. Replaces the direct `downloadCacheStore.read(...)` call in `ExternalEditCoordinator.resolvePlaintext`.
- **`DownloadCacheStore` KDoc + tests** tightened around the "track the live version" semantic.
- **Auto-migration trigger:** the downloads pipeline gains a small reactive collector on `UploadTerminalEvent.Completed` + SSE `ITEM_VERSION_CREATED`. If the `fileId` is in `downloads`, fire `queueDownload(fileId, newVersionId)`. Idempotent (the row already advances; collisions are absorbed).
- **Share action** decrypts to a `ViewCacheStore` envelope, then exposes a single one-shot read-only content URI via `FoldioDocumentsProvider` (read grant only, no `FLAG_GRANT_WRITE_URI_PERMISSION`). Wiped on close-listener. No persistent plaintext leak.
- **"Open with…" → "View"** label rename in `FileContextMenu`. The action semantics don't change (read-only by design); only the label is corrected.
- **D5 (#150) is a hard dependency.** Without rename/delete alignment on `downloads`, the auto-migration story would leave stale rows around. D5 must land first, or at minimum in the same release.

## Out of scope (this ADR)

- Per-version DEK envelope (existing future-hardening; ADR-020).
- Proxy file descriptor streaming (decrypt/encrypt on demand without a plaintext temp; ADR-020).
- iOS / desktop external-edit (separate implementations; ADR-020).
- Auto-migration for the View cache (Views are intentionally one-shot — no migration semantics needed).

## Migration

Pre-ADR-022 cached envelopes in `DownloadCacheStore` that correspond to non-Downloaded reads (Edit/View on a file the user didn't pin) are **left in place** — they'll evict normally on user action or on the SSE delete path. No active migration; new behaviour applies to new operations.
