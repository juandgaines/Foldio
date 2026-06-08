# Storage Lifecycle Architecture

**Status:** Living document. **Last verified:** 2026-06-08 (post Phase E / Gap E save-back promotion, `main` `0863848`).

Placement and backup rationale: [ADR-028](../decisions/028-storage-placement-and-backup-policy.md). Related: [ADR-013](../decisions/013-persistent-temp-cipher-store.md), [ADR-019](../decisions/019-downloads-custom-downloader-decrypt-on-access.md), [ADR-023](../decisions/023-per-version-dek-envelope-encryption.md), [ADR-025](../decisions/025-client-local-conflict-resolution.md), [ADR-026](../decisions/026-edit-envelope-cache-and-offline-edit.md).

> Code references (file:line) are **indicative pointers** captured at verification time and drift as code changes — trust the function/store names, re-grep for exact lines.

This doc explains where every byte Foldio writes to disk lives, why it lives there, who may delete it, and how bytes move between stores. It is the map; ADR-028 is the law (placement + backup rules).

## Store primer — what each store IS and who may delete it

Every store answers one question: **"why do these bytes exist on disk, and who is allowed to delete them?"** There are five named stores plus the DB. Three hold *ciphertext* (warm, persistent, upload-temp), one holds *plaintext* (the external-edit working copy — the only plaintext on disk), one (`decrypt_cache`) is a **vestigial R5.4 directory that nothing writes to**, and the DB holds the metadata that makes the ciphertext usable.

| Store | One-line intention | Holds |
|---|---|---|
| `cache/edit_envelope_cache/` (**"warm cache"**) | "The user *looked at* this file recently — keep a copy in case they look again, but nobody promised to keep it" | ciphertext of the version the server had when they looked |
| `files/download_cipher_cache/` (**"persistent cache" / "pin"**) | "The user *explicitly asked* to keep this file on the device (Available offline) — only the user may remove it" | ciphertext of the pinned version |
| `files/upload_temp_cipher/` | "The user *saved an edit* — these are the new bytes travelling TO the server; they must survive anything until the server confirms receipt, then they are *promoted into a cache* and the temp is wiped" | freshly-encrypted ciphertext of the NEW version |
| `no_backup/edit_temp/` | "An external editor needs to read/write this file RIGHT NOW — this is the decrypted working copy" | **plaintext** (the only plaintext on disk) |
| `cache/decrypt_cache/` | **vestigial** R5.4 directory (ADR-019); declared + cleared by `CacheManager` but **no writer** — decrypt-on-access streams plaintext to the renderer, never to disk | nothing (legacy) |
| `databases/foldio.db` | the metadata twin of every `.bin`: which version, which wrapped key (`wrappedDek`), what state. A `.bin` without its row is an orphan = garbage | rows |

### The user journey — when each store enters the picture

1. **You tap a file to view/edit it, and it's not on the device.** The app fetches it from the network *while you wait* (inline, not a Worker — `DocumentsProvider.openDocument` cannot return until bytes exist). The fetched ciphertext is decrypted for display, and a copy is dropped into the **warm cache** as a side effect. You never asked to keep this file → it goes to `cache/`, where the OS or our sweeper may delete it. Re-open tomorrow: warm-cache hit, no network. If evicted: one extra round-trip. *Warm = cheap convenience copy, zero promises.*

2. **You toggle "Available offline".** Now an explicit demand: "this file must work with no network, forever, until I say otherwise." Incompatible with `cache/` (OS could evict and break the promise), so the ciphertext lives in **`files/download_cipher_cache/`** — never OS-reclaimed, user-evict-only. If the warm cache already had the exact bytes, they are *promoted* (copied over, warm copy deleted — "pin elevation") instead of re-downloaded.

3. **You edit a file and hit save.** The editor wrote plaintext into **`no_backup/edit_temp/`** (external editors can't read our ciphertext). On save the app encrypts that plaintext into a **brand-new envelope with a brand-new per-version DEK** (ADR-023) and parks it in **`files/upload_temp_cipher/`** — outbound freight that must survive app kill, reboot, and offline windows until the upload Worker gets a server confirmation (so `files/`, never `cache/`). On `/uploads/complete` 200 the bytes are **promoted via save-back (Phase E, ADR-026)** into the persistent cache (if the file is pinned) or the warm cache (if not), keyed at the server's new `currentVersionId` and carrying the new `wrappedDek` — *then* the temp is wiped. This closes the single-device offline-edit-after-save window: the version you just saved is immediately cached. The temp only outlives the upload in two deliberate cases: network outage (retry needs the bytes) and version conflict (your "Keep Mine" choice needs them).

4. **The plaintext working copy** in `no_backup/edit_temp/` dies as soon as the upload Worker re-encrypts it (or on read-only close, or a 24h orphan sweep after a crash). It sits in `no_backup/` so no backup mechanism can ever ship plaintext off the device.

**Why the two-cache split matters (ADR-026):** "I looked at it once" and "I want it kept" are different user intents with different eviction owners — OS+sweeper vs user-only. Mixing them in one store forces either broken offline promises or unbounded disk growth. Dropbox/Drive/OneDrive-class clients all make this same split.

**Read path always asks in this order:** persistent (pin) → warm → network. Write-backs flow the other way only via the two promotions in the table below (pin elevation; Phase E save-back).

## Current-state tree (verified 2026-06-08 against HEAD)

```
/data/data/com.plcoding.foldio/                     (iOS equivalent in parens)
│
├── databases/
│   └── foldio.db  ◄──── Room v13, SQLCipher at rest. Migration chain in CoreModule.kt.
│                        Tables: downloads / edit_envelope_cache / pending_uploads / conflicts.
│                        Rows are the SYMMETRIC METADATA for the cipher files below — a .bin
│                        without its row is an orphan (EditEnvelopeSweeper reaps warm orphans;
│                        upload_temp orphans are NOT reaped today ← Gap C).
│                        wrappedDek lives in rows for BOTH caches (ADR-026 §3): the wrap itself
│                        + SQLCipher + app-private dir = three layers.
│
├── files/                                    ◄ persistent — survives OS pressure
│   │                                           (iOS: NSDocumentDirectory)
│   │
│   ├── download_cipher_cache/                ◄ "I want this file kept on device"
│   │   └── <fileId>_<versionId>.bin          (atomic write: .tmp sibling + rename)
│   │       ▲          ▲
│   │       │          └─── REFRESHED by:
│   │       │               • Phase I lazy refresh (Edit-open while online + server ahead →
│   │       │                 refreshDownload replaces V_pre.bin with V_new.bin). Idempotent.
│   │       │                 ⚠ Still the only proactive-ish refresh; no SSE/periodic worker
│   │       │                   exists (Phase J pending, issue #199) ← Gap A
│   │       │
│   │       └── WRITTEN by 3 paths:
│   │           (1) network fetch on Available-offline toggle (queueDownload) —
│   │               ⚠ INLINE viewModelScope coroutine, NOT a Worker; single non-resumable
│   │                 GET; dies with app kill (row stuck DOWNLOADING) ← Gap B
│   │           (2) PIN ELEVATION from warm cache ◄═══════════════════╗ COPY bytes here,
│   │               (elevateWarmToPersistent — same bytes, no re-fetch;║ THEN delete warm
│   │                wrappedDek + byteSize carry over from warm row)   ║ row + warm file
│   │           (3) ★ SAVE-BACK PROMOTION (Phase E, ADR-026) ◄════════╗║ (best-effort)
│   │               on /uploads/complete 200 for a PINNED file:       ║║
│   │               promoteTempToCache copies upload_temp bytes here  ║║
│   │               at the new currentVersionId with the V_new        ║║
│   │               wrappedDek, advancing the pin in place (reused     ║║
│   │               downloadId), then drops the superseded .bin       ║║
│   │                                                                  ║║
│   │       EVICTED by: USER ONLY (Offline Files UI → DownloadDao.delete).
│   │       Settings "Clear cache" does NOT touch this. OS does NOT reclaim filesDir.
│   │                                                                  ║║
│   └── upload_temp_cipher/                                           ║║
│       └── tmp-<fileId>.bin                                          ║║
│           ▲   (file:// handle persisted in                          ║║
│           │    pending_uploads.temporaryCipherFilePath)             ║║
│           │                                                         ║║
│           │   CONSTRUCTED FRESH by the upload pipeline               ║║
│           │   (internalUpload): read plaintext from edit_temp/ (or  ║║
│           │   picked source) → generate NEW per-version DEK +        ║║
│           │   wrappedDek (ADR-023) → AES-GCM encrypt per chunk       ║║
│           │   (fresh nonce each) → write here chunk-by-chunk →       ║║
│           │   POST /uploads/initiate → Worker PUTs chunks →          ║║
│           │   /uploads/complete 200.                                 ║║
│           │                                                         ║║
│           │   ★ ON /complete 200 (Phase E): promoteTempToCache       ║║
│           │     runs FIRST (NonCancellable, best-effort) — PINNED →══╝║
│           │     download_cipher_cache; UNPINNED →════════════════════╝
│           │     edit_envelope_cache (warm) — keyed at currentVersionId
│           │     with the V_new wrappedDek; THEN the temp is wiped +
│           │     pending_uploads row deleted. A failed promote degrades
│           │     to plain wipe (server has V_new) — never fails the upload.
│           │
│           │   SURVIVES (deliberate exceptions to "wipe after upload"):
│           │    • UploadError.Network → Worker RETRY, file survives the
│           │      offline window (fix-loop 1p)
│           │    • 409 VersionConflict / 404 → row flips to
│           │      status=AWAITING_CONFLICT_RESOLUTION, blob preserved for
│           │      Keep Mine / Save As New (ADR-025; PreservedTempDecryptor)
│           │
│           │   ⚠ NO orphan sweeper: a blob whose row vanished (half-failed
│           │     delete) or an expired AWAITING row (30d TTL KDoc'd but
│           │     unenforced) lives forever ← Gap C
│           │
│           └── (one-way in from edit_temp/ or picker; out to network;
│                then promoted to a cache + wiped)
│
├── cache/                                    ◄ re-derivable — OS-reclaimable
│   │                                           (iOS: NSCachesDirectory)
│   │
│   ├── edit_envelope_cache/                  ◄ "I just want to look once"
│   │   └── <fileId>_<versionId>.bin          (atomic .tmp + rename)
│   │       ▲
│   │       │   WRITTEN as a SIDE EFFECT of the network leg in
│   │       │   resolvePlaintext → writeWarmCache (applicationScope.io;
│   │       │   doesn't block the SAF open). ★ ALSO written by Phase E
│   │       │   save-back for an UNPINNED file on /complete 200.
│   │       │
│   │       │   Cache-hit precedence (ADR-026 §2):
│   │       │     1. persistent (downloads row + wrappedDek + bin → decrypt)
│   │       │     2. WARM (here; decrypt, touch lastAccessedAt async)
│   │       │     3. network → fetch envelope + wrappedDek via /download-url
│   │       │        → decrypt → write here as side effect
│   │       │   DecryptOutcome sealed branch: Success / Terminal(VAULT_LOCKED)
│   │       │   / FallThrough (MALFORMED → next leg).
│   │       │
│   │       └── DRAINED by:
│   │           (a) PIN ELEVATION (warm→persistent on Available-offline ON)
│   │           (b) SSE ITEM_VERSION_CREATED → EditEnvelopeAligner
│   │               .onItemVersionAdvanced drops OTHER versions' rows + bins
│   │           (c) SSE ITEM_DELETED → onItemDeleted drops ALL versions
│   │           (d) EditEnvelopeSweeper — 3 triggers (cold-start, 24h
│   │               Periodic, opportunistic post-write): bidirectional
│   │               orphans → TTL 15d → adaptive-budget LRU
│   │               min(1GB, max(200MB, largest×1.2)) with MIN_KEEP=12
│   │           (e) Settings → Clear cache
│   │           (f) OS reclaim under storage pressure
│   │
│   └── decrypt_cache/                        ◄ VESTIGIAL (ADR-019 R5.4): no writer — decrypt-
│       └── (empty)                              on-access streams plaintext to the renderer,
│                                                never to disk. Only declared + cleared/sized
│                                                by CacheManager (Settings → Clear cache).
│
└── no_backup/                                ◄ persistent + backup-excluded
    │                                           (Android noBackupFilesDir; external-edit
    │                                            flow is Android-only today — iOS parity #153)
    └── edit_temp/
        └── <sanitised-docId>                 (the ONLY plaintext on disk)
            ▲
            │   WRITTEN as the last step of decryptToTemp: resolve plaintext
            │   (persistent → warm → network) → write here (per-doc Mutex) →
            │   pin open-time versionId (write-once, fix-loop 1s) → hand a
            │   ParcelFileDescriptor to the external editor (SAF two-fd).
            │
            │   WIPED by:
            │     (a) ExternalEditUploadWorker finally-block after it
            │         re-encrypted the plaintext — EXCEPT UploadError.Network
            │         (shouldWipeTemp=false + retry, offline edit survives)
            │     (b) discard() on read-mode/error fd close (pin SURVIVES —
            │         fix-loop 1t)
            │     (c) captureNewVersion early-exit when item vanished
            │     (d) sweepOrphans() on app launch — 24h TTL for crashed sessions
            │
            └── noBackupFilesDir ensures even a misconfigured backup XML
                cannot exfiltrate plaintext.

BACKUP POSTURE (whole tree): Android allowBackup=false (AndroidManifest.xml:41) — nothing
above enters cloud backup or D2D transfer. iOS: NSURLIsExcludedFromBackupKey set explicitly
on foldio.db + passphrase file, download_cipher_cache, edit_envelope_cache, upload_temp_cipher.
masterKey: Keystore StrongBox/TEE (Android) / Keychain ThisDeviceOnly, non-synchronizable
(iOS) — device-bound, non-migratable → restored ciphertext would be undecryptable (ADR-028 §2).
```

**Drift summary (current → ideal):** save-back promotion (Gap E) is **CLOSED** as of Phase E. Remaining drift: refresh is lazy-only (**Gap A**), explicit download is inline/non-resumable (**Gap B**), upload_temp has no orphan sweeper (**Gap C**). Everything else is verified correct.

## Ideal-state tree (target after Gaps A–C; ★ = delta vs current)

Only the deltas are shown; everything unmarked is kept as-is. Gap E is omitted because it already shipped (it is part of the current-state tree above).

```
databases/foldio.db
  ★ Room v14 (13→14): downloads + partialPath TEXT (in-flight .part handle);
    ★ + refresh_budget(fileId PK, lastRefreshAt) for Phase J per-file rate-limit.

files/download_cipher_cache/
  <fileId>_<versionId>.bin
  ★ <fileId>_<versionId>.bin.part            ◄ resumable partial (iOS: backup-excluded
                                               at allocate, ADR-028 §2 rule 1)
  REFRESHED by THREE paths:
    • Phase I lazy on Edit-open (unchanged — correctness floor)
    • ★ Phase J periodic 12h: PinnedDownloadsRefreshWorker → FanoutFreshnessChecker
      (N parallel GET /files/{id} capped Semaphore(4); compare pinned versionId vs
      server currentVersionId — no new backend endpoint)
    • ★ Phase J SSE: SyncEventDispatcher ITEM_UPDATED → markStale(itemId) (no-op if
      not pinned). Stale → DownloadWorker(KEY_NEW_VERSION_ID) → refreshDownload.
      Gone (404) → row EVICTED_REMOTE → disappears from Offline Files.
      Budget: ≤1 refresh/file/5min + ≤500MB/day + battery/storage-not-low.
      MID-EDIT GUARD: skip if fileId ∈ pinnedVersionIds (never swap under an open editor).
  WRITTEN by:
    (1) ★ DownloadWorker (WorkManager / iOS BGProcessingTaskRequest): chunk-aligned
        Range resume → appendPartial → promotePartial (atomic .part→.bin). queueDownload
        keeps the pin-elevation shortcut inline, adds ★ DiskSpaceProbe precondition +
        ★ @Transaction queueIfAbsent (kills the double-tap two-rows race).
    (2) PIN ELEVATION (unchanged)
    (3) SAVE-BACK PROMOTION (Phase E — already current)

files/upload_temp_cipher/
  tmp-<fileId>.bin   (lifecycle unchanged incl. Phase E save-back + 1p/AWAITING survival)
  ★ NEW: UploadTempSweeper on cold-start (mirrors EditEnvelopeSweeper):
    (a) blob with no pending_uploads row + age > 1h → delete (orphan)
    (b) AWAITING_CONFLICT_RESOLUTION row past expiresAt (30d) → delete row + blob +
        matching conflicts row (enforces the KDoc'd TTL)
    requires TempCipherStore.listHandles() + both platform actuals  ← Gap C

cache/edit_envelope_cache/   (unchanged; ADR-028 §1 documents why it stays in cache/)
cache/decrypt_cache/         (unchanged — vestigial, ADR-019; no writer)
no_backup/edit_temp/         (unchanged)

★ BACKUP POSTURE additions (ADR-028): .part files get NSURLIsExcludedFromBackupKey on iOS;
  every future store must comply; dataExtractionRules precondition if allowBackup is ever
  re-enabled. Android stays blanket allowBackup=false.
```

## Promotion table

Read-backs always flow persistent → warm → network. Bytes flow *toward* persistence only via these promotions:

| Direction | Promoted? | Why |
|---|---|---|
| warm → `download_cipher_cache/` | **YES** | Pin elevation (ADR-026): same bytes copy-then-delete-warm on Available-offline ON, no re-fetch (`elevateWarmToPersistent`) |
| `upload_temp_cipher/` → `download_cipher_cache/` | **YES (Phase E)** | Save-back on `/complete` 200 for a pinned file — the temp blob *is* V_new's exact envelope under V_new's DEK, keyed at the server `currentVersionId`, advancing the pin in place |
| `upload_temp_cipher/` → `edit_envelope_cache/` (warm) | **YES (Phase E)** | Save-back on `/complete` 200 for an unpinned file — best-effort warm copy so an immediate offline-edit finds the just-saved version |
| warm → `upload_temp_cipher/` | NO | Cryptographically distinct: warm holds V_pre's envelope under V_pre's DEK; an upload needs V_new under a freshly generated DEK (ADR-023). (This is the "literal promotion is impossible" case — distinct from the save-back rows above, which move V_new's *own* bytes at V_new's *own* versionId.) |
| `download_cipher_cache/` → `upload_temp_cipher/` | NO | Same reason — old version's envelope vs new version's envelope |
| ★ `.part` → `download_cipher_cache/` | **YES (Gap B, future)** | `promotePartial` atomic rename on transfer completion |

**The crypto nuance that reconciles the two halves of this table:** the *cache coordinate* `<fileId>_<versionId>.bin` is cryptographically inert — `unwrapDek` uses `EMPTY_AAD` and per-chunk open authenticates *position only* (`chunkAadPosition`), so neither `fileId` nor `versionId` enters any AEAD computation. Decrypt reads `wrappedDek` from the Room row by `(fileId, versionId)`. Therefore moving V_new's *own* bytes into a cache at V_new's *own* versionId+wrappedDek (save-back) is sound, while reusing V_pre's bytes *as* V_new (warm→upload) is impossible — different DEK, different ciphertext.

## Open gaps (tracked)

| Gap | What | Status |
|---|---|---|
| **E** | Save-back promotion (upload_temp → cache on `/complete`) | ✅ **CLOSED** (Phase E, `main` `0863848`) |
| **C** | `upload_temp_cipher` orphan sweep (cold-start `UploadTempSweeper` + 30d AWAITING TTL) | open — next code phase |
| **B** | Worker-based resumable explicit download (`.part` + Range resume + DiskSpaceProbe + queueIfAbsent race fix; Room 13→14) | open |
| **A** | Phase J pinned-file refresh (periodic 12h + SSE-driven), converges on Gap B's DownloadWorker | open ([#199](https://github.com/PL-Coding-GmbH/Foldio/issues/199)) |

Build order for the remaining gaps: **C → B (+ disk/race hardening) → A** (A rides on B's `DownloadWorker`). Each ships as its own PR through the improvement pipeline; B and A touch crypto/download/Worker/on-disk state → strict-scope device-test gate before merge.
