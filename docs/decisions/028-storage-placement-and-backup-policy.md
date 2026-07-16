# ADR-028: Storage placement & backup-exclusion policy

**Status:** Accepted.
**Date:** 2026-06-08.
**Specs:** 008 (Offline Access), 015 (Security), 016 (Data Durability).
**Related:** [ADR-013](./013-persistent-temp-cipher-store.md) (persistent temp store for Workers), [ADR-019](./019-downloads-custom-downloader-decrypt-on-access.md) (downloads + decrypt-on-access), [ADR-023](./023-per-version-dek-envelope-encryption.md) (per-version DEK), [ADR-025](./025-client-local-conflict-resolution.md) (don't wipe on recoverable conflict), [ADR-026](./026-edit-envelope-cache-and-offline-edit.md) (two-cache architecture + save-back promotion). Companion architecture doc: [`docs/architecture/storage-lifecycle.md`](../architecture/storage-lifecycle.md).

> ADR number note: the storage-placement ADR was reserved as "027" in the storage-lifecycle master plan, but 027 was taken by the slice-first pipeline. This ADR is **028**.

## Context

Foldio writes several kinds of bytes to disk: outbound upload ciphertext, downloaded ("pinned") ciphertext, warm look-once ciphertext, the single decrypted working copy for external editors, an ADR-019 decrypt scratch cache, and the SQLCipher database. Each lives in a deliberately chosen directory (`files/` vs `cache/` vs `no_backup/` vs `databases/`) and each is deliberately excluded from system backup.

Until now those decisions were **implicit** — scattered across KDocs, fragments of ADR-013/019/026, one Android manifest attribute, and ~5 iOS `NSURLIsExcludedFromBackupKey` call sites. A new on-disk store could be added in the wrong directory (silently breaking offline durability or leaking plaintext into a backup) with nothing to catch it. This ADR makes the placement and backup rules **explicit and binding**.

The mechanics of each store's lifecycle (read precedence, promotions, sweepers, the annotated trees) live in the companion architecture doc; this ADR records only the two policies: **where bytes go** and **why nothing is backed up**.

## Decision

### §1 — Placement decision matrix

Every on-disk store is placed by answering: *can the OS be allowed to delete these bytes, and may they ever reach a backup transport?*

| Store | Location (Android / iOS) | Why this directory, not the alternative |
|---|---|---|
| `upload_temp_cipher/` | `files/` / `NSDocumentDirectory` | Outbound upload ciphertext must survive app kill, reboot, and offline windows until the server confirms receipt — an OS-reclaimable `cache/` could delete an in-flight upload mid-retry, making Worker resume impossible and losing the user's edit. Lifecycle is **app-owned**: written by the upload pipeline, and on `/uploads/complete` 200 the bytes are **promoted into the right cache (ADR-026 save-back) and then the temp is deleted** — never left to the OS. (ADR-013; "persistent temp store for Workers" rule.) |
| `download_cipher_cache/` | `files/` / `NSDocumentDirectory` | "Available offline" is a user contract. OS reclaim under storage pressure would silently break the offline promise (cross-cutting Offline requirement). Eviction must be **user-initiated only**. |
| `edit_envelope_cache/` (warm) | `cache/` / `NSCachesDirectory` | Deliberately discardable: auto-populated look-once bytes, fully re-derivable from the network (loss cost = one network round-trip). Putting it in `files/` would force the app to own quota management for data the OS already knows how to reclaim. This is *why the warm side is allowed to be discarded* — sweeper + OS as cooperating evictors. |
| `edit_temp/` (plaintext) | `no_backup/` (`noBackupFilesDir`) / iOS equivalent | The decrypted working copy for external editors. Must survive process death (the upload Worker reads it post-kill) → not `cache/`. Must **never** reach a backup transport (it is plaintext) → not plain `files/`. `noBackupFilesDir` is the only directory satisfying both. The **only** place plaintext touches disk in Foldio. |
| ~~`decrypt_cache/`~~ | — | **Removed.** Declared + cleared/sized by `CacheManager` but never had a writer on any released build — decrypt-on-access streams plaintext to the renderer, never to disk (ADR-019: "plaintext is never persisted as plaintext"). It therefore never existed on a device and its "legacy bytes" rationale was vacuous, while its KDoc actively mis-described Foldio as keeping a plaintext cache. If decrypt-to-disk ever lands it must declare a store here and wire `CacheManager` + `DeviceStorageProvider` together. |
| `foldio.db` | `databases/` | Standard Room location; SQLCipher-encrypted at rest. |

**Binding rule:** a new store holding ciphertext or plaintext that must survive process death goes in `files/` (or `no_backup/` if plaintext); a store that is cheaply re-derivable goes in `cache/`. Whichever directory, §2 applies.

### §2 — Backup-exclusion policy

**Rule: every store holding ciphertext or plaintext is excluded from system backup and device-to-device transfer by default.**

Rationale — *restored ciphertext is undecryptable, so backing it up is worse than useless:*

- The masterKey is **hardware-bound and non-migratable**: Android Keystore (StrongBox-preferred / TEE-fallback, non-exportable by construction); iOS Keychain `kSecAttrAccessible…ThisDeviceOnly` + `kSecAttrSynchronizable = false` (never enters iCloud Keychain).
- Therefore ciphertext restored onto a *new* device cannot be decrypted — backing it up wastes the user's backup quota and produces a false "files restored" state that decrypts to nothing, potentially masking the real recovery path.
- The correct device-migration path is **re-login → re-download from the server** (the server is the source of truth; the Data Durability spec guarantees version history is never auto-deleted).
- Defense-in-depth bonus: nothing of ours — ciphertext, the SQLCipher DB, or plaintext temp — ever transits Google/Apple backup infrastructure.

**Current implementation (verified, already compliant):**

- **Android:** `android:allowBackup="false"` (`androidApp/src/main/AndroidManifest.xml:41`) — a blanket opt-out covering both cloud backup and device-to-device transfer on API 31+ (no `dataExtractionRules` file is present, so the attribute governs both).
- **iOS:** explicit `NSURLIsExcludedFromBackupKey` on the DB + passphrase file, the download cache, the warm cache, and the upload temp store (the five `NSURL…` call sites in the `*.ios.kt` stores).

### Consequences

1. **Any new on-disk store MUST set `NSURLIsExcludedFromBackupKey` on iOS at allocate time** (Android is covered by the blanket manifest attribute). E.g. W5b's resumable `.part` partial-download files must comply when they land.
2. **If `allowBackup` is ever re-enabled on Android** (e.g. to back up Settings preferences), a `dataExtractionRules` file MUST first exclude `files/download_cipher_cache`, `files/upload_temp_cipher`, `cache/`, `no_backup/`, and `databases/`. Until then the blanket `false` stands.
3. **Account-level data the user expects to survive migration** (settings, the pin list) is server-side or re-derivable — nothing local needs backup. Auto re-download of previously pinned files on a new device is a possible future server-driven enhancement, not a backup-driven one.
4. These rules are **invariants for reviewers**: a PR adding an on-disk store that lands outside the §1 matrix, or that skips the §2 exclusion, should be blocked.

## Alternatives considered

- **Leave placement/backup implicit (status quo).** Rejected — the decisions are correct but undiscoverable; a future store could regress offline durability or leak plaintext into a backup with nothing to catch it.
- **Back up ciphertext for "faster" device migration.** Rejected — the masterKey is non-migratable, so restored ciphertext is undecryptable; this wastes quota and fakes a restore. Re-login + re-download is the only sound path.
- **One unified on-disk store with runtime flags for durability/backup.** Rejected — the directory *is* the contract the OS enforces (`cache/` reclaimable, `no_backup/` excluded); encoding it in directory choice is simpler and harder to get wrong than per-file flags.
