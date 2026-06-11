# ADR-026: Two-cache architecture + offline-edit conflict semantics

- **Status:** Accepted
- **Date:** 2026-06-04
- **Supersedes:** —
- **Related:** [ADR-013](013-persistent-temp-cipher-store.md) (persistent temp store policy), [ADR-019](019-decrypt-on-access.md) (download decrypt-on-access), [ADR-020](020-external-edit-saf.md) (External Edit + SAF DocumentsProvider), [ADR-023](023-per-version-dek-envelope.md) (per-version DEK envelope), [ADR-025](025-conflict-resolution-client-local.md) (client-local conflict resolution + ciphertext durability)

## Context

PR #198 fix-loops 1k–1n shipped conflict resolution; device-test then
surfaced that **offline-edit-of-pinned-file is the natural conflict
trigger** but couldn't be reproduced because the only local cache was the
persistent download cache (the user-explicit pin). A regular tap-Edit
didn't prime any cache, so airplane-mode + edit aborted with
`UnknownHostException` on `GET /versions/{id}/download-url`.

The user's mental model — confirmed in the design discussion that produced
this ADR — is the industry-standard pattern from Dropbox / Google Drive /
OneDrive:

> If I tap **Download**, the file is in persistent storage indefinitely.
> If I just tap **Edit**, the encrypted bytes should land in a temporary
> cache the OS can reclaim — but I should still be able to re-open the
> same version offline until then.

Pre-this-ADR, both intents routed through a single `DownloadCacheStore`
under `filesDir`. That's wrong for the Edit path: it's neither evictable
nor user-managed, and it requires an explicit Download tap to prime —
which the user shouldn't have to do just to enable offline edit.

This ADR introduces a second, deliberately transient cache to fill the
gap, codifies the cache-hit precedence, and defines the eviction policy +
backup posture for both.

## Decisions

### 1. Two parallel caches, by intent

The system maintains two caches with **intent-driven** semantics
(not implementation-driven):

| Cache | Storage | Populated by | Eviction |
|---|---|---|---|
| **Persistent** ([`DownloadCacheStore`](../../composeApp/src/commonMain/kotlin/com/plcoding/foldio/downloads/domain/DownloadCacheStore.kt)) | `filesDir/download_cipher_cache/` (Android), `NSDocumentDirectory/download_cipher_cache/` (iOS) | Explicit Download action by user | User-only via Offline Files screen + pin elevation from warm |
| **Warm** ([`EditEnvelopeCacheStore`](../../composeApp/src/commonMain/kotlin/com/plcoding/foldio/externaledit/domain/EditEnvelopeCacheStore.kt)) | `cacheDir/edit_envelope_cache/` (Android), `NSCachesDirectory/edit_envelope_cache/` (iOS) | Side-effect of `ExternalEditCoordinator.resolvePlaintext` network leg | OS auto-reclaim + sweeper (TTL + adaptive LRU + min-keep) + Settings "Clear cache" |

Persistent stays put until the user explicitly evicts (or uninstalls).
Warm is re-derivable — if it disappears, the next Edit-open falls through
to the network leg and re-populates. The user is never asked to manage
warm-cache entries individually; they see only the bulk "Clear cache"
knob in Settings.

### 2. Cache-hit precedence at decrypt time: persistent → warm → network

[`ExternalEditCoordinator.resolvePlaintext`](../../composeApp/src/androidMain/kotlin/com/plcoding/foldio/externaledit/data/ExternalEditCoordinator.kt)
checks the caches in this order:

1. **Persistent** — authoritative because the row signals "user wants
   this kept". Decrypt offline with the row's `wrappedDek`.
2. **Warm** — authoritative for recently-Edit'd files. Touch
   `lastAccessedAt` on hit; decrypt offline with the row's `wrappedDek`.
3. **Network** — `loadEnvelopeAndPlaintext` returns the ciphertext +
   wrappedDek + plaintext together; on success, **write the envelope to
   the warm cache as a side-effect** before returning. The side-effect
   write runs on `applicationScope`, not the SAF binder thread, so a
   binder cancellation doesn't abort the populate.

A `VAULT_LOCKED` decrypt failure on any cache leg is **terminal** — the
next leg would hit the same locked vault, so we don't fall through.
`MALFORMED_ENVELOPE` / `INTEGRITY` failures DO fall through, since a
re-fetched envelope may be intact (and the per-chunk AEAD on the network
leg will surface a server-side attack).

### 3. `wrappedDek` is persisted in plaintext-in-DB (SQLCipher-encrypted at rest) for BOTH caches

The same wrap-by-masterKey design from [ADR-023](023-per-version-dek-envelope.md)
applies. `wrappedDek` is useless without the device-bound masterKey held in
Android Keystore (hardware-backed where available) / iOS Keychain
(`kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`), and the masterKey
never leaves the device.

Three layers of protection:

| Layer | Protection |
|---|---|
| `wrappedDek` itself | AES-GCM seal of the per-version DEK under the device's masterKey. Useless without masterKey. |
| Room DB file | SQLCipher at-rest encryption ([ADR-004](004-sqlcipher-at-rest.md)). DB passphrase unwrapped from Keystore/Keychain at app start. |
| Storage location | App-private `filesDir` / `NSDocumentDirectory`. Other apps cannot read without root/jailbreak. |
| masterKey | Hardware-backed Keystore / Keychain. Never on disk in plaintext. |
| Backup channel | Excluded (see §8). |

This is industry-standard for zero-knowledge clients (Tresorit, Sync.com,
Cryptomator, Boxcryptor, Dropbox Vault all persist wrapped keys locally
for offline use).

### 4. OCC pin = open-time `currentVersionId`, never re-read at save

`pinnedVersionIds[docId]` is set at `decryptToTemp` time and used at
`captureNewVersion` time as the upload's `baseVersionId`. Process-wide
`ConcurrentHashMap` keyed by docId.

SSE updates mid-edit do NOT mutate the pin. This is the
**conflict-correctness invariant**: an upload's `baseVersionId` is the
version the user's edit was derived from, not whatever happens to be
current at upload time. Re-reading `currentVersionId` at save time would
silently mask a multi-device conflict — the server's OCC check
(`baseVersionId == file.currentVersionId`) would pass on a stale base,
overwriting the other device's version.

Phase G ([`ExternalEditCoordinator.captureNewVersion`](../../composeApp/src/androidMain/kotlin/com/plcoding/foldio/externaledit/data/ExternalEditCoordinator.kt))
logs both the pinned versionId AND the close-time `currentVersionId` so a
future stale-base mismatch is debuggable from logcat in seconds.

### 5. Lazy auto-refresh of pinned downloads on Edit-open (Phase I)

When the user taps Edit on a pinned file AND we're online AND the
server's `currentVersionId` is newer than the persistent-cache pin →
refresh the persistent cache to the latest BEFORE decrypting.

Matches industry "Available offline" UX (Dropbox / Drive / OneDrive):
pinned files always track the server's current version when online.
Stale-on-pin then only happens during offline windows — which is the
natural conflict-trigger entry point.

`DownloadRepository.refreshDownload(fileId, newVersionId)` is the new
repo method that powers this. Idempotent: a refresh request matching
the existing pinned versionId is a no-op success.

Phase J (proactive SSE-driven background refresh of pinned files) is the
long-term answer; lazy refresh covers the common case for this PR.

### 6. Conflict-trigger paths

| Path | When it fires |
|---|---|
| Offline edit of pinned file → reconnect → 409 | User edits a downloaded file while offline; server advanced; reconnect-save hits the OCC check |
| Two devices editing simultaneously online | Both opens land before either upload completes; second upload races into 409 |
| Online edit of pinned file with no concurrent editing | **Never** — Phase I auto-refreshes the pin before edit-open, so the upload's baseVersionId always matches server's current |

Conflicts are EXPECTED to be rare. The architecture deliberately routes
common cases (sync'd devices, single-user-multi-device) through the
no-conflict happy path; only genuine race / stale-base scenarios hit 409.

### 7a. Item-lifecycle alignment (fix-loop 1q)

The warm cache MUST follow the same SSE-driven item-lifecycle contract
as the persistent cache:

| Event | Warm cache action |
|---|---|
| `ITEM_DELETED` | `EditEnvelopeAligner.onItemDeleted(itemId)` — drops every warm-cache entry (file + Room row) for the fileId across all versions. Sibling to `DownloadsAligner.onItemDeleted` which already drops the persistent cache. |
| `ITEM_VERSION_CREATED` (a new version landed) | `EditEnvelopeAligner.onItemVersionAdvanced(fileId, currentVersionId)` — drops warm-cache entries whose `versionId != currentVersionId` for the same fileId. The current version's entry (if any) survives so the next Edit-open can short-circuit to the cache hit. |

Both methods are idempotent best-effort. On half-failure the sweeper's
orphan pass cleans up.

Without this alignment the warm cache would only clean up via the
internal sweeper (which cross-checks file ↔ Room row WITHIN the warm
cache layer, not against the items table), TTL (15 days), or
adaptive-budget LRU. Stale entries would eat into the 200 MB budget and
violate the defense-in-depth posture from §8 (drop bytes you don't need
anymore).

### 7b. Warm cache eviction policy

[`EditEnvelopeSweeper`](../../composeApp/src/commonMain/kotlin/com/plcoding/foldio/externaledit/data/EditEnvelopeSweeper.kt)
runs on **three triggers**:

| Trigger | When | Mechanism |
|---|---|---|
| Cold-start | App boot | `createdAtStart` Koin single (mirrors `EditTempSweeper`); fires on `applicationScope.io`. |
| Daily background | Every ~24 h | Android `PeriodicWorkRequest` (KEEP policy) + iOS `BGAppRefreshTaskRequest`. Both delegate to the shared sweep. |
| Opportunistic post-write | Every warm-cache write | `maybeSweepIfOverBudget()` — cheap `SUM(byteSize)` check; full sweep only if over budget. |

The sweep algorithm:

1. **Bidirectional orphan cleanup** — Room rows whose file is gone (OS
   reclaimed under storage pressure, crash mid-write) and files whose
   Room row is gone.
2. **TTL eviction** — drop entries idle for more than `TTL_DAYS`, but
   never below `MIN_KEEP_ENTRIES`.
3. **Adaptive-budget LRU eviction** — after TTL, if `totalSize >
   effectiveBudget`, drop oldest-by-`lastAccessedAt` until under budget
   OR until we hit MIN_KEEP.

Per-row eviction runs in `NonCancellable` so a racing cancellation can't
leave the cache in a half-evicted state. On half-failure the next
orphan pass cleans up.

Policy constants:

| Knob | Value | Rationale |
|---|---|---|
| `DEFAULT_MAX_BYTES` | 200 MB | Lower bound — covers ~50 typical text/PDF/image files |
| `HARD_MAX_BYTES` | 1 GB | Hard ceiling — even a single huge file can't blow it out |
| `MIN_KEEP_ENTRIES` | 12 | Floor — recently-used files survive even if all are old |
| `TTL_DAYS` | 15 | Idle entries expire; min-keep prevents starving |
| Adaptive budget formula | `min(HARD, max(DEFAULT, largest × 1.2))` | A large file pushes the budget upward so it doesn't get re-evicted next sweep; 1.2× leaves ~20% headroom for at least one other small file alongside the dominant one |

Numbers are starting points. If real-world telemetry indicates different
values, revise this ADR (don't silently change the constants).

### 8. Backup posture

The Room DB holding `wrappedDek` entries is excluded from cloud-mediated
backup channels — defense-in-depth even though `wrappedDek` is itself
useless without the device-bound masterKey:

- **Android:** `android:allowBackup="false"` in `AndroidManifest.xml`
  (already set pre-this-ADR; verified in Phase K). Strongest posture —
  no backup at all, no need for explicit `<exclude>` rules.
- **iOS:** `NSURLIsExcludedFromBackupKey = true` set on the SQLCipher DB
  file in [`DatabaseFactory.ios.kt`](../../composeApp/src/iosMain/kotlin/com/plcoding/foldio/core/database/DatabaseFactory.ios.kt)
  (Phase K addition; the passphrase ciphertext file was already excluded
  by [`DatabasePassphraseProvider.ios.kt`](../../composeApp/src/iosMain/kotlin/com/plcoding/foldio/core/database/DatabasePassphraseProvider.ios.kt)).

The warm cache itself doesn't need backup exclusion because it lives
under `cacheDir` / `NSCachesDirectory`, which are excluded by OS default.

## Consequences

### Positive

- **Offline-edit of pre-downloaded files becomes possible** without
  re-priming. The natural conflict trigger works end-to-end.
- **Offline-edit of recently-Edit'd files becomes possible** — warm
  cache primed on first online open.
- **Conflict-trigger semantics match user intuition + industry standard**
  ("offline edit = where conflicts naturally happen").
- **`wrappedDek` persistence is auditable** via the security analysis
  in §3 + ADR-023 cross-reference.
- **Settings "Clear cache" works without nuking offline pins** —
  persistent downloads stay until explicitly evicted from Offline Files;
  warm cache is one of the three triggers reaping it.

### Negative

- **Disk usage grows by the warm cache.** Bounded by adaptive budget +
  TTL + sweeper triggers. Acceptable.
- **Room schema bump v12 → v13** (`edit_envelope_cache` table). One-shot
  migration cost; CREATE TABLE only, no data motion.
- **Phase I adds a network round-trip per Edit-open on pinned files when
  server is ahead.** Worth it for UX consistency; SSE proactive sync
  (Phase J) eliminates this in the follow-up.
- **Pin elevation race** (Phase E). User taps Download while the warm
  cache row is being evicted by the LRU. Resolved by writing persistent
  first; warm cleanup is best-effort and orphan-tolerant.
- **iOS `NSCachesDirectory` may be wiped between app launches** on
  memory-constrained devices. Acceptable — the sweeper drops orphan
  Room rows on next boot, and the user just falls through to network
  the next time.

## Open follow-ups

Tracked in `docs/pending/offline-pinned-files-auto-sync.md` +
[#199](https://github.com/PL-Coding-GmbH/Foldio/issues/199):

- **Phase J — Proactive SSE-driven background refresh of pinned files**
  using a `RefreshDownloadWorker`. Subscribe to `SyncRepository`
  `ITEM_UPDATED` events filtered to pinned fileIds; rate-limit per file
  + per-day bandwidth cap; surface in Sync feed as a new row kind.
  Estimated ~250 LOC.
- **Warm cache budget tuning telemetry** — instrument cache size on
  every write + eviction counts; dial constants from real usage.
- **Cross-device priming** — SSE `ITEM_UPDATED` for warm-cached files
  could pre-fetch the new version so the next Edit is offline-capable.
  Defer; needs usage signal to avoid bandwidth waste.

## Files

**Created (commonMain):**

- `externaledit/domain/EditEnvelopeCacheStore.kt`
- `externaledit/domain/EnvelopeKey` (data class, same file)
- `externaledit/data/database/EditEnvelopeEntity.kt`
- `externaledit/data/database/EditEnvelopeDao.kt`
- `externaledit/data/EditEnvelopeSweeper.kt`
- `core/database/migrations/Migration_12_13.kt`
- `composeApp/schemas/.../13.json` (auto-generated)
- `downloads/domain/EnvelopeAndPlaintext` (data class in `FileContentResolver.kt`)

**Created (platform actuals):**

- `androidMain/.../AndroidEditEnvelopeCacheStore.kt` (uses `context.cacheDir`)
- `androidMain/.../EditEnvelopeSweeperWorker.kt` (CoroutineWorker + scheduler)
- `iosMain/.../IosEditEnvelopeCacheStore.kt` (uses `NSCachesDirectory`)
- `iosMain/.../IosEditEnvelopeBGTask.kt` (`BGAppRefreshTask` handler +
  `IosEditEnvelopeBGTaskScheduler`)

**Modified:**

- `externaledit/data/ExternalEditCoordinator.kt` — warm-cache leg in
  `resolvePlaintext`, side-effect write on network leg, lazy refresh of
  pinned files on Edit-open (Phase I), Phase G diagnostic log
- `downloads/data/FileContentResolver.kt` + `domain/FileContentResolver.kt`
  — new `loadEnvelopeAndPlaintext` returning `EnvelopeAndPlaintext`
- `downloads/data/DownloadRepositoryImpl.kt` — Phase E pin elevation +
  Phase I `refreshDownload` impl
- `core/database/FoldioDatabase.kt` — v12 → v13 + new DAO
- `settings/data/AndroidCacheManager.kt` + `IosCacheManager.kt` — Clear
  cache now drops the warm cache too
- `core/database/DatabaseFactory.ios.kt` — Phase K
  `NSURLIsExcludedFromBackupKey` on SQLCipher DB
- `core/di/PlatformModule.android.kt` / `.ios.kt` — wire new deps
- `iosApp/iosApp/iOSApp.swift` — register `BGAppRefreshTask` handler
- `iosApp/iosApp/Info.plist` — add `editEnvelopeSweep` to
  `BGTaskSchedulerPermittedIdentifiers`

## Addendum (2026-06-10) — Phase J+ periodic refresh catch-up (#199, PR #223)

**Decision:** add a recurring **15-minute** background worker (Android
`PeriodicWorkRequest`, iOS `BGProcessingTask` with `earliestBeginDate` floor)
that re-checks **every** pinned file against the server's current version, on
top of Phase J's SSE-live trigger + cold-start reconcile.

**Why we did this.** Phase J shipped two refresh triggers: the live SSE
`ITEM_UPDATED` path, and a **cold-start** `DownloadRefreshReconciler` that runs
`DownloadsAligner.reconcileAll()` once per process launch. Device testing
exposed a gap that neither closes: when a pinned file's server version advances
while the app is **backgrounded past the 5-minute SSE replay window** on a
process that is **never killed**, the reconnect yields `FULL_SYNC_REQUIRED`,
whose handler (`SyncEventDispatcher.handleFullSync`) re-syncs item *metadata*
(`invalidateAll()` + `GET /sync/status`) but **does not** call `reconcileAll()`
— so the pinned *bytes* stay stale until the next cold start. The SSE-foreground
gate (PR #223) makes this worse: it now proactively drops the socket on every
background, so the >5-min `FULL_SYNC_REQUIRED` path is hit far more often. A
periodic worker **bounds worst-case staleness to the interval** regardless of
foreground/background/kill state — matching Drive/Dropbox "available offline"
behaviour and, critically, **shrinking the OCC conflict window**: a fresher local
baseline means fewer save-time `baseVersionId` conflicts.

**Cadence = 15 min** (WorkManager's floor), chosen over 6 h / 24 h specifically
to react ASAP and minimise the conflict window — the explicit priority.

**Reuse, not new machinery.** The periodic worker is a pure *trigger*: its
`doWork()` just calls the existing `reconcileAll()`, which funnels stale pins
through the **same** rate-limit (5 min/file) + daily-bandwidth-cap (500 MB) +
mid-edit gate to the existing one-shot `DownloadRefreshWorker`. No new download
or crypto code; the no-break-offline invariant (§5: `refreshDownload` swaps the
`downloads` `(versionId, wrappedDek, localCiphertextPath)` triple atomically) is
untouched. Server `currentVersionId` is the authoritative change token — no SHA
comparison is needed.

**Platform asymmetry (documented, not a bug).** Android honours ~15 min
best-effort (Doze/standby may defer). iOS `BGProcessingTaskRequest.earliestBeginDate`
is a *floor*, not a schedule — iOS runs background tasks opportunistically (often
hours apart), so the BGTask self-reschedules from its completion handler to
sustain the cadence (mirrors `IosEditEnvelopeBGTask`), and on iOS the
**cold-start reconcile + live SSE remain the primary freshness mechanisms** with
the periodic task as best-effort gravy.

**Files (Phase J+):** `BackgroundRefreshScheduler.schedulePeriodic()` (+ NoOp);
`DownloadRefreshReconciler` calls it every cold start; new Android
`DownloadRefreshReconcileWorker` + `AndroidBackgroundRefreshScheduler.schedulePeriodic()`;
iOS `IosBackgroundRefreshScheduler.schedulePeriodic()` + `IosDownloadRefreshBGTaskHandler`
always re-arms the cadence on completion. No new iOS BGTask identifier (reuses
`com.plcoding.foldio.downloadRefresh`).

**Still open:** hooking `reconcileAll()` directly into `handleFullSync()` would
close the >5-min foreground gap *immediately* (vs. waiting for the next periodic
fire). Deferred — the periodic worker already bounds the staleness.

## Addendum (2026-06-10b) — drop the refresh rate-limit window; cancel-in-flight + restart per event

**Decision:** remove the **5-minute per-file rate limit** from the refresh gate
(`DownloadsAligner.maybeEnqueueRefresh`) and switch the Android scheduler from
`ExistingWorkPolicy.KEEP` to **`ExistingWorkPolicy.REPLACE`**. Every `ITEM_UPDATED`
for a pinned file now reacts immediately: cancel any in-flight refresh Worker for
that file and start a new one at the **latest** version ("latest wins").

**Why.** The 5-min window (`now - lastRefreshAt < RATE_LIMIT_MS → return`, stamped by
the Worker's `markDone`) silently dropped a second update arriving within 5 min of a
successful refresh — so rapid re-edits on another device left the pin stale until the
window elapsed, and the 15-min periodic worker (same gate) skipped too inside the
window. It was also the silent skip that made the Worker look like it "didn't trigger"
during device testing. The window added no real protection that the design doesn't
already provide: `REPLACE` cancels the superseded Worker (so its `markDone` never runs
— no version clobber) and inherently coalesces a burst to a single completing
download, and the **500 MB/day bandwidth cap stays** as the one backstop against a
runaway re-download loop (a *data budget*, not a time *window*).

**Mechanics.** `refresh_budget.lastRefreshAt` is now informational only (no longer
gates). Android: `enqueueUniqueWork(refresh-$fileId, REPLACE, …)`; `schedulePeriodic`
keeps `ExistingPeriodicWorkPolicy.KEEP`. iOS has no per-file Worker (one shared
`downloadRefresh` BGProcessingTask drains the budget queue), so it inherits the
gate removal and stays latest-wins via the budget-row upsert — no scheduler change.

**Trade-off (accepted):** under a continuous edit storm Android repeatedly
cancels+restarts the non-resumable refresh, so a very large file could keep
restarting; bounded by edit cadence, one-in-flight-per-file, and the daily cap.
