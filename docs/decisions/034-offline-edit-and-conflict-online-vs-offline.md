# ADR-034: Offline vs online edit save-back & conflict-resolution logic

**Status:** Accepted.
**Date:** 2026-06-21.
**Specs:** 005 (Versioning), 006 (Multi-Device Sync), 007 (Conflict Resolution), 008 (Offline Access), 016 (Data Durability).
**Related:** [ADR-025](./025-client-local-conflict-resolution.md) (OCC edit-edit conflict, `keepMine`/`saveAsNew`/`discardLocal`), [ADR-026](./026-two-cache-decrypt-on-access.md) (two-cache decrypt-on-access — persistent vs warm), [ADR-011](./011-worker-accessible-master-key.md) (Worker-accessible master key so background save-back runs after process death), [ADR-013](./013-persistent-temp-cipher-store.md) (file-backed temp store), [ADR-020](./030-ios-external-edit.md) (External-Edit coordinator / SAF). Shipped in the `integration/device-bug-batch` batch (PR #357).

## Context

External-Edit decrypts a vault file to a plaintext temp, hands it to an editor, and on close re-encrypts it as a **new version** with OCC (`baseVersionId` = the version pinned at open time, spec 007). This worked **online**, but device testing surfaced a **silent data-loss** class of bug **offline**:

- Device A (online) edits a file and syncs. Device B (offline) edits the same file and saves. B reconnects → **B's edit was silently dropped**, no conflict, A's version went live. After an offline save, re-opening the file showed the **pre-edit** version.

Root causes, all from the same gap — *the system had no durable, queryable signal that "a local edit for this file is not yet synced"* while offline:

1. **No `pending_uploads` row exists offline.** The save-back only mints a server `uploadId` (and thus a `pending_uploads` row) at `/uploads/initiate`, which can't run offline. So every guard and badge keyed on `pending_uploads` was blind to an offline edit.
2. **Re-open re-decrypted the cached (old) version** — the edited bytes were never promoted into a cache the re-open path reads, so `resolvePlaintext` returned the stale version (the historical "Gap E").
3. **SSE `ITEM_UPDATED` + full-sync reconcile clobbered local bytes.** `OpenEditGuard` skipped only files pinned *right now* (open in an editor), not files with an *unresolved* edit, so on reconnect the server's current version overwrote B's local edit before its upload could 409.
4. **A successful Keep-Mine recovery upload could loop forever** (see §5).

## Decision

Treat **"an unsynced local edit"** as a first-class, **durable** state, detected the same way whether online or offline, and make every sync/serve path defer to it until the edit syncs or its conflict is resolved.

### §1 — The offline-pending signal: the enqueued save-back Worker itself

The save-back is enqueued as **unique WorkManager work named by `fileId`** (`externalEdit:<fileId>`) with `ExistingWorkPolicy.KEEP`. That work is **WorkManager-persisted** — it stays `ENQUEUED`/retrying across an offline window, process death, and device restart, until it reaches `/uploads/initiate`.

`BackgroundUploadScheduler.hasPendingExternalEditUpload(fileId)` answers "is a save-back still queued?" by querying that unique work (`any { !it.state.isFinished }`). This is the **offline analogue of a `pending_uploads` row** — it exists before `/uploads/initiate`, which is exactly the offline window the old guards missed. iOS returns `false` (External-Edit is Android-only, ADR-020).

### §2 — Local edit wins on re-open (online and offline)

`ExternalEditCoordinator` serves the **local edit**, never the server version, while one is pending:

- **Online, post-save (pending `pending_uploads` row):** decrypt the preserved temp ciphertext (`pending_uploads.temporaryCipherFilePath`) and pin OCC to `row.baseVersionId`.
- **Offline (no row yet, `hasPendingExternalEditUpload` true):** serve the Worker-owned plaintext edit temp verbatim, pinning the open-time versionId.

The edit temp survives repeated re-opens: a **no-write close** (the user re-opens and closes without editing) **preserves** the temp instead of discarding it (tracked per-doc by `unsyncedOfflineServe`), so the second and Nth re-open still show the local edit.

### §3 — Sync paths defer to an unresolved local edit

Both server-driven overwrite paths are gated on §1 + the `pending_uploads` query, so they **never clobber** a file with an unresolved local edit:

- `SyncEventDispatcher.refreshItem` skips `downloadsAligner.onItemUpdated` + `editEnvelopeAligner.onItemVersionAdvanced` for such a file.
- `DownloadsAligner.maybeEnqueueRefresh` skips the proactive pin-refresh.

This widens `OpenEditGuard` semantics from "open right now" to "has an unresolved local edit."

### §4 — Durability: the edit must outlive process death and the orphan sweep

An unsynced offline edit is durable because **both** of its parts are durable: the save-back Worker (WorkManager) and the plaintext temp (on-disk `no_backup/edit_temp/<docId>`, ADR-013). On restart, a re-open re-derives the pending state from those — it does **not** depend on the in-memory serve markers (`pinnedVersionIds`, `unsyncedOfflineServe`), which a re-open re-establishes.

The one durability hole was the **boot orphan sweep** (`EditTempStore.sweepOrphans`), which deleted any edit temp older than 24h. It now **preserves any temp whose save-back is still queued** (via §1), regardless of age — so an edit pending past an extended offline window is never reaped.

### §5 — Conflict on reconnect, and idempotent completion

When B reconnects, its save-back hits `/uploads/initiate` and the server returns `409 FILE_VERSION_CONFLICT` → a local `ConflictRecord` (`AWAITING_CONFLICT_RESOLUTION`, ADR-025). The conflict is surfaced **app-wide** by a global conflict host (independent of which screen is open), not only on the screen that triggered it.

Resolution stays ADR-025 (`keepMine` / `saveAsNew` / `discardLocal`). Two robustness fixes from device testing:

- **Idempotent completion:** a resume that finds the server session already `COMPLETED` (a prior `/complete` committed server-side but the client missed the ack — e.g. a post-commit network blip) is treated as **success**: delete the lingering `IN_FLIGHT` row + temp and return the item. Previously this mapped to a fatal failure, so the lingering row was re-driven forever — an infinite fail-retry of an upload that actually succeeded (hit via Keep-Mine).
- **No double-resolution:** navigation to the conflict dialog uses `launchSingleTop` so a fast double-tap can't stack two dialogs (the second would resolve an already-resolved conflict).

## Consequences

- **The signal of record while offline is WorkManager**, not the database. Any new guard/badge that must "see" an offline edit has to consult `hasPendingExternalEditUpload`, not just `pending_uploads`. iOS, lacking the Android save-back Worker, returns `false` — offline-edit priority is currently an Android guarantee (iOS parity is a follow-up).
- **A pending offline edit is preserved indefinitely** — its temp is never swept and its Worker never dropped until the edit syncs or its conflict is resolved. The only removals are success, conflict resolution, or explicit user cache-clear.
- **The local edit always wins the *display*** until resolution; the authoritative server version reconciles only after the edit syncs (or the user discards it), which is the intended "your edit is never silently lost" contract.
- **Detection stays server-authoritative.** The client never pre-decides a conflict from its cache; it lets `/uploads/initiate` 409. The offline machinery only *preserves and prioritises* the local edit until the server can adjudicate.
