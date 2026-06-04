# Pending — Proactive SSE-driven background refresh of pinned files (ADR-026 Phase J)

- **Status:** Pending (post-ADR-026 follow-up)
- **Tracking issue:** [#199](https://github.com/PL-Coding-GmbH/Foldio/issues/199)
- **Estimated scope:** ~250 LOC including Worker + budget + Sync feed integration
- **Blocking nothing** — the lazy-refresh-on-Edit-open (Phase I, in ADR-026)
  already covers the common case
- **Cross-refs:** [ADR-018](../decisions/018-unified-transfers.md), [ADR-023](../decisions/023-per-version-dek-envelope.md), [ADR-026](../decisions/026-edit-envelope-cache-and-offline-edit.md)

## Why

ADR-026 §5 shipped **lazy** refresh of pinned files: when the user taps
Edit on a pinned file AND we're online AND server is ahead → refresh the
persistent cache first, then decrypt. That solves the offline-edit
conflict-trigger path end-to-end, but it leaves a UX gap vs the industry
standard (Dropbox / Google Drive / OneDrive):

> "Available offline" files in Drive / Dropbox track the server's
> current version in the **background**, without waiting for the user
> to tap Edit. The user opens the app, sees pinned files already at the
> latest version, and an offline window starts from a fresh baseline.

Lazy refresh costs a network RTT on every Edit-open of a pinned file
that the server has advanced past. SSE-driven refresh eliminates that
cost — by the time the user taps Edit, the local pin is already current.

## What ships

### Worker

`RefreshDownloadWorker` (Android `CoroutineWorker`, iOS BGTask handler).
Same shape as `ExternalEditUploadWorker`:

- `NetworkType.CONNECTED` constraint.
- Exponential backoff (matches the existing upload-side policy).
- Input data: `fileId`, `newVersionId`.
- Calls `downloadRepository.refreshDownload(fileId, newVersionId)` then
  emits a Sync feed event.

### SSE event handler

Subscribe to `SyncRepository`'s event stream, filter to
`ITEM_UPDATED` events whose `fileId` is present in
`DownloadDao.findAll()`. For each match:

1. Look up the row's `versionId` vs the event's `currentVersionId`.
2. If event is newer → enqueue a `RefreshDownloadWorker` with the new
   `(fileId, newVersionId)`.
3. Otherwise, no-op (we're already at or ahead of the event).

The filter MUST be against the live Room flow (not a cached snapshot)
so a download row dropped while the SSE backlog drains doesn't trigger
a fetch for a no-longer-pinned file.

### Budget controls

Without limits, a server-side bulk-edit (e.g. a rename that touches
every version of every file in a folder) would cascade into a refresh
storm. Apply:

- **Per-file rate limit:** at most one auto-refresh per `(fileId)` per
  N minutes (proposed: 5 min).
- **Daily bandwidth cap:** soft ceiling — skip auto-refresh once the
  day's cumulative refresh bytes exceed M (proposed: 500 MB). User
  always retains the lazy-refresh path on Edit-open.
- **Battery + storage gates:** match the existing
  `EditEnvelopeSweeperWorker` constraints (`setRequiresBatteryNotLow`,
  `setRequiresStorageNotLow`).

The rate-limit / bandwidth-cap state lives in a new tiny Room table
(`refresh_budget(fileId TEXT PK, lastRefreshAt INTEGER)`) plus a
`DataStore<Preferences>` entry for `refresh_bytes_today`.

### Sync feed integration

Surface refresh activity in the Sync screen as a new row kind:
"Refreshing offline copy". Same component shape as the existing upload
+ download rows; key visual difference is a `cached` / `cloud-download`
icon rather than `upload`.

### Settings affordance (optional)

Settings → Sync → "Auto-refresh offline files" toggle (default on).
When off, lazy-refresh-on-Edit-open (Phase I) still runs — that's the
correctness floor.

## What does NOT ship

- **Cross-device priming via SSE for warm-cache entries.** ADR-026 §
  "Open follow-ups" notes that warm-cached files could also be
  pre-refreshed; that's bigger scope (needs a usage signal to avoid
  bandwidth waste) and decoupled from this work.
- **Bandwidth-resume semantics for partial refreshes.** A
  refresh-mid-fetch interrupted by network loss / process death just
  surfaces as a still-stale pin; the next SSE tick re-enqueues. No
  partial-byte resume.

## Dependencies

This work depends on:

- ADR-026 §5 — `DownloadRepository.refreshDownload` (already shipped).
- ADR-018 — unified Sync feed projection (Sync screen already
  multiplexes upload + download; a third row kind slots in here).
- `SyncRepository` event stream — already exposed for SSE-driven
  invalidation in the file-management feature.

No backend changes. No new permissions.

## Schedule

Pick this up after:

1. ADR-026 PR ships + the device-verification cycle confirms the
   lazy-refresh path is stable.
2. At least one full sync-feed iteration with the new warm-cache to
   gather real eviction telemetry — the budget constants here should be
   sized against actual usage, not guesses.

Estimated calendar: 2-3 dev days for the Worker + handler + budget +
Sync feed integration; plus one round of device testing for the SSE
race conditions (mid-flight refresh + concurrent user-Edit, refresh
while offline, etc.).

## Risks

1. **Refresh storm on bulk SSE replay.** If the user has been offline
   for hours and reconnects to a backlog of `ITEM_UPDATED` events, the
   handler should coalesce: enqueue at most one Worker per `fileId` in
   the batch, picking the latest `currentVersionId`. The
   `enqueueUniqueWork(fileId, KEEP)` policy handles this naturally on
   Android; iOS needs explicit coalescing in the handler.

2. **Refresh during user-Edit.** If the user has just opened
   `(fileId, v2)` for Edit and SSE delivers `ITEM_UPDATED → v3` mid-
   edit, we MUST NOT refresh the persistent cache out from under the
   open editor. ADR-026 §4 already pins the open-time versionId
   in `pinnedVersionIds[docId]`; the Worker should check this map
   (or its persistent equivalent) and skip the refresh if `(fileId)` is
   currently in `pinnedVersionIds`. The next refresh tick (after the
   user closes the editor) picks it up.

3. **Wrap-key churn vs Worker availability.** Each refresh requires the
   masterKey to unwrap the new version's `wrappedDek` for the
   persisted row. The Worker reads from `WorkerMasterKeyProvider`
   (ADR-011) — same as the upload Workers, so no new wiring.
