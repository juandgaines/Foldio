# ADR-017: Durable Sync activity feed (survives restart; Queued + Failed recoverable)

**Status:** Accepted (W5a durable-feed, branch `feature/w5a-durable-feed`)
**Date:** 2026-05-26
**Related:** [ADR-016](./016-upload-progress-aggregators.md) (aggregators), [ADR-011](./011-worker-accessible-master-key.md), [ADR-013](./013-persistent-temp-cipher-store.md)

## Context
The Sync tab's transfer/failed/queued feed is built **only from live WorkManager events**: `UploadProgressObserver.observeRunning()` maps `WorkInfo.State.RUNNING` only, and the terminal observer deliberately **suppresses historical terminals on cold start** (the ghost-snackbar fix — [[feedback_first_emission_flush_workinfos_flow]]). Consequence (maintainer device-report, 2026-05-26): after an app restart the Sync screen is **empty** and **failed/queued uploads can't be retried**, even though the durable `pending_uploads` row is RETAINED on terminal failure (only deleted on success/cancel). This violates spec 014 reliability ("uploads survive kill; surface failures with actionable recovery") and is why "Queued" never appears (ENQUEUED/BLOCKED work emits nothing).

## Decision
Source the Sync feed from a **durable** signal: the `pending_uploads` table (source of truth for "what uploads exist") ⨝ the platform work-state (live status), exposed as one flow.

### New pieces
1. **Persist the failure reason.** Add `lastErrorCode: String?` to `PendingUploadEntity` (Room **v4→v5**, manual `Migration_4_5` ALTER TABLE, register in `CoreModule`). The Worker / BGTask writes the mapped `UploadErrorCode` string **before** returning a terminal failure, so a restored Failed row shows the real reason.
2. **`PendingUploadDao.observeAll(): Flow<List<PendingUploadEntity>>`** (reactive; `findAll()` stays for one-shots).
3. **`UploadActivity`** domain model + **`UploadProgressObserver.observeActivity(): Flow<List<UploadActivity>>`** (expect/actual). `UploadActivity(uploadId, displayName, sizeBytes, parentId, status, fraction, errorCode?)` where status ∈ {Queued, Uploading, Failed}.
   - **Android actual:** `combine(pendingUploadDao.observeAll(), workManager.getWorkInfosByTagFlow(TAG))` → for each pending entity, classify by its WorkInfo state: `RUNNING`→Uploading(+fraction), `ENQUEUED`/`BLOCKED`→Queued, `FAILED`→Failed, **no WorkInfo (pruned) + entity present**→Failed (it ended without success, since success deletes the entity). `errorCode` from the entity's `lastErrorCode`. `SUCCEEDED` won't appear (entity already deleted).
   - **iOS actual:** analogous over the shared `pending_uploads` + the BGTask/`IosUploadRunningProgressBus` state (single active upload); persist `lastErrorCode` in `UploadBGTaskHandler` on failure.
4. **Aggregator** consumes `observeActivity()` as the feed source (Queued/Uploading/Failed all derived from it, live). Keeps: Done-linger eviction for completions seen this session, monotonic progress, failure-time ordering, and the VM-side parentId→folderName resolution.

### Semantic shifts (intentional)
- **Clear / Clear all now DELETE the durable record** (the `pending_uploads` row + temp cipher file via `UploadRepository.cancel`/a clear path), not just hide a UI row — otherwise a cleared failed row reappears on the next `observeAll()` emission. This is correct: "Clear" = give up on a dead upload (no committed server file exists yet). This supersedes the W5a-3 "Clear = UI-only" note (DEV-W5a-3 / DUR-W5a-3-001) for the durable model. **Retry** still re-enqueues the Worker (the row reclassifies Queued→Uploading via the feed).
- **Snackbars are unaffected.** The transient terminal-event snackbar path (live `observe()` with first-emission dedup) stays exactly as-is — the durable feed populates the LIST only and must **not** fire snackbars for historical failures. Keep the two paths separate; verify no ghost-snackbar regression on cold start.

## Consequences
- Failed + Queued + in-flight uploads survive process death and are retryable → satisfies the reliability spec. Delivers the "Queued" state (closes bug 3).
- A per-entity WorkInfo lookup inside the combine is acceptable (Room main-safe; mirrors the existing `observeRunning` findById).
- Clear becomes destructive of the pending record — documented above; ensure the temp cipher file is also deleted (no orphan).
- Watch: don't double-count a row that's both in `observeActivity` (durable) and a live progress sample — `observeActivity` is now the single source; the aggregator should not also consume `observeRunning` for the feed (retire that path for the Sync feed, or have observeActivity subsume it).
