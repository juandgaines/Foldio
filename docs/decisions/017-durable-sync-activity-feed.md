# ADR-017: Durable Sync activity feed (survives restart; Queued + Failed recoverable; Retry re-initiates)

**Status:** Accepted (W5a durable-feed, branch `feature/w5a-durable-feed`)
**Date:** 2026-05-26
**Related:** [ADR-016](./016-upload-progress-aggregators.md) (aggregators; in-flight is local-only), [ADR-011](./011-worker-accessible-master-key.md) (Worker key), [ADR-013](./013-persistent-temp-cipher-store.md) (persistent temp cipher store), [DEV-W5a-durable-001](../deviations/DEV-W5a-durable-001-queued-cancel.md) (×-on-queued)

## Context
The Sync feed was built **only from live WorkManager events**: `observeRunning()` mapped `WorkInfo.State.RUNNING` only, and the terminal observer **suppressed historical terminals on cold start** (the ghost-snackbar fix — [[feedback_first_emission_flush_workinfos_flow]]). Maintainer device-report (2026-05-26): after an app restart the Sync screen came up **empty** and **failed/queued uploads couldn't be retried**, even though the durable `pending_uploads` row is RETAINED on terminal failure (deleted only on success/cancel). Further device findings folded into this ADR: a missing/expired server session was retried forever (404 mis-read as a network blip), a session whose S3 object was lost 500'd on `/complete` forever (`S3_ERROR "Upload not found"`, 2026-05-26), and there was no "Queued" state at all. Together these violate spec 014 reliability ("uploads survive kill; surface failures with actionable recovery").

## Decision — how the feed is maintained (persistence model)

**The feed is a *projection*, never a stored list.** The durable source of truth is the `pending_uploads` Room table — the ledger of "uploads that exist and haven't successfully committed." We do **not** persist a separate feed; on every emission (and every cold start) we **cross-reference** the ledger against the live platform work-state and derive the feed:

```
observeActivity() = pending_uploads (Room, durable)  ⨝  WorkManager/BGTask state (live)
                    └── what uploads exist ──┘          └── what each is doing now ──┘
```

Concretely `UploadProgressObserver.observeActivity(): Flow<List<UploadActivity>>`:
- **Android:** `combine(pendingUploadDao.observeAll(), workManager.getWorkInfosByTagFlow(TAG))`; per ledger row, classify by its WorkInfo state.
- **iOS:** the same `observeAll()` combined with the single-active BGTask signal (`IosUploadRunningProgressBus`).

| Ledger row + work-state | Feed status |
|---|---|
| WorkInfo `RUNNING` | **Uploading** (+ fraction from `WorkInfo.progress`) |
| WorkInfo `ENQUEUED` / `BLOCKED` (waiting on network/Wi-Fi) | **Queued** |
| WorkInfo `FAILED` / `CANCELLED` | **Failed** (reason from `lastErrorCode`) |
| **No WorkInfo** (WorkManager pruned it) but ledger row present | **Failed** — a row only survives if it didn't succeed (success deletes it) |
| `SUCCEEDED` | absent — the row is already deleted on completion |

**The source-of-truth invariant:** every state change goes through the ledger, never an optimistic UI mutation. Clear deletes the row; Retry/re-initiate mutate the row; completion deletes it. The UI reflects whatever the next `observeActivity()` emission says. This is why a cold start rebuilds the exact feed, and why there's no in-memory state to lose. The `SyncActivityAggregator` is a thin live projection of this flow (no `Done`-linger machinery: a completion deletes its ledger row and so simply leaves the feed — that also retired the earlier "stuck at 100%" class of bug).

### Why the work-state alone isn't enough
WorkManager persists its work across restarts, so a fair question is: why not just use `getWorkInfosByTagFlow` as the durable source and drop the ledger join? Because the work-state can't carry the feed on its own:

- **Terminal WorkInfos are pruned.** SUCCEEDED/FAILED/CANCELLED `WorkInfo`s are retained only for a bounded window (WorkManager GC + `pruneWork`). A failed upload's `WorkInfo` can disappear — so a WorkManager-only feed would *silently lose* the Failed row and make it unretryable. The `pending_uploads` row persists until explicit success/cancel/clear, so it outlives the `WorkInfo` — this is exactly the "no WorkInfo + ledger row present → Failed" branch in the table above.
- **`WorkInfo` carries no upload metadata.** It has state + tags + progress `Data` and nothing else — no `displayName`, size, `parentId`, mimeType, error reason, expected ciphertext SHA, chunk cursor, or temp-blob handle. You cannot render "{folder} · {size} · {reason}", nor resume/re-initiate, from a `WorkInfo`. All of that lives in the ledger.
- **It's Android-only.** The feed is `commonMain` and must work on iOS, which has no WorkManager (it uses BGTask + the in-process bus). A WorkManager-sourced feed simply wouldn't exist on iOS. The shared Room ledger is the only cross-platform durable source; the platform work-state is a thin per-platform *status overlay*.
- **Recovery reads ledger-only fields.** Resume needs the chunk cursor + temp-blob handle; re-initiate needs `fileId`/`versionId`/metadata/SHA. None of these are in `WorkInfo`.

Conversely, the **ledger alone can't tell you live status** (Running vs Queued/Blocked vs the live fraction). So neither source is sufficient by itself — that's the whole point of the join: **ledger = durable existence + metadata + recovery data; work-state = live status overlay.**

### Supporting pieces
1. **Persist the failure reason.** `PendingUploadEntity.lastErrorCode: String?` (Room **v4→v5**, manual `Migration_4_5` ALTER TABLE, registered in `CoreModule`). The Worker/BGTask writes the mapped `UploadError.toErrorCode()` string **before** a terminal failure; `uploadErrorCodeToUiText(code)` maps it back to a message — so a row restored after restart shows its real reason, not a generic one.
2. **`PendingUploadDao.observeAll()`** (reactive) alongside `findAll()`.
3. **Snackbar path is separate and unchanged.** The transient terminal snackbar still comes from the live `observe()` flow (with first-emission dedup) in `GlobalBatchUploadSheetViewModel`. `observeActivity()` populates the **list only** and fires zero snackbars — so a restored Failed row never replays a stale toast on cold start.

## Decision — Retry re-initiates an expired session

**A dead server session is terminal, not transient — and it surfaces in *three* observable ways**, all of which were originally mis-mapped to `UploadError.Network → Worker Result.retry()`, so WorkManager re-enqueued a session that could never complete, forever (stuck "active"). All three now map to terminal `UploadError.SessionExpired`, settling the row to **Failed** with a clarifying message ("Upload session expired. Retry to upload it again."):

1. **`404` on `/uploads/{id}/status`** — the session expired past `expiresAt` or never existed. Mapped in `streamResume`.
2. **`404`/`410` on `/uploads/{id}/complete`** — the session was torn down server-side. Previously fell through `finalize`'s `toUploadError()` to `Network`; now mapped to `SessionExpired`.
3. **`500 S3_ERROR "…Upload not found"` on `/complete`** (device report 2026-05-26) — the **session metadata row survives** (so `/status` keeps returning `200 IN_PROGRESS` with all chunks present, and resume skips straight to `/complete`) but its backing **S3 multipart object was aborted/expired**. `/complete` then 500s forever. This is the nastiest variant: `/status` *lies*, so only the `/complete` response reveals the dead session.

> **Detection robustness (case 3).** The S3-gone signal is matched on the **raw response body text** (`bodyAsText()` + substring scan for `s3_error` and `not found`/`does not exist`/`nosuchupload`), **not** typed `response.body<ErrorResponseDto>()`. Typed deserialization of an unconstrained 500 body can throw `JsonConvertException`/`NoTransformationFoundException` (which are *not* `SerializationException`, so they escape uncaught) or a `SerializationException` (silently caught → `SERVER_ERROR`) — either way the signal is **masked** and the retry loop persists. A raw substring scan is immune to the body shape and to content-negotiation failures; any read error falls back to the retryable `SERVER_ERROR` (never crashes the Worker). A *generic* `S3_ERROR` (transient storage hiccup, message not object-gone) deliberately **stays `SERVER_ERROR`** so a real transient blip is still retried rather than forcing a needless full re-upload.

**Retry on a session-expired row re-initiates rather than resumes** (`UploadRepository.reinitiate(uploadId)`). Resuming is impossible — the server session is gone. Re-initiate opens a **fresh** session and re-uploads, reusing the work already done:
- The temp cipher blob is keyed by **`fileId`** (`tmp-$fileId`), not `uploadId`, so it **survives** across sessions. Re-initiate re-runs only the *initiate → persist → enqueue* steps of `upload()`, reusing the existing ciphertext + metadata. **No re-encryption** — and re-encrypting would be unsafe (re-deriving nonces produces different bytes; see ADR-013 / the resume nonce rule).
- `uploadId` is **server-assigned** by initiate, so re-initiate yields a new id. We upsert a new ledger row (new `uploadId`, same `fileId`/`versionId`/blob/metadata, `lastSuccessfulChunk = -1`, `lastErrorCode = null`, new `expiresAt`), **delete the old row**, and `enqueueUpload(newId)`. The Worker's resume re-PUTs the existing blob from chunk 0 and completes against the same `expectedCiphertextSha256`.
- `reinitiate` needs **no master key** (it only initiates + enqueues; the Worker pulls its own key per ADR-011).

### Failure-recovery routing (what Retry does, by terminal reason)
| Terminal `UploadError` | Worker result | Retry behaviour |
|---|---|---|
| `Network`, `ChunkRetryExhausted` | `Result.retry()` (not terminal) | auto-retried by WorkManager; never reaches the Failed list as terminal |
| `SessionExpired` (status 404; complete 404/410; complete 500 `S3_ERROR` object-gone) | terminal | **re-initiate** (fresh session, reuse blob) |
| `ChecksumMismatch`, `FatalUploadProtocol`, `FileTooLarge`, `StorageQuotaExceeded`, `SourceUnreadable`, … | terminal | resume re-enqueue (existing path); a genuinely unrecoverable one will just re-fail with the same reason — acceptable, the message is shown |

### Why user-triggered (not auto re-initiate in the Worker)
Re-initiating silently in the Worker would re-upload a (potentially large) file without the user's say — bad on metered networks, and it hides the failure. Surfacing it as a Failed row + an explicit **Retry** keeps the user in control and informed. (Consistent with ADR-016: in-flight upload state is a local concern; `pending_uploads` is a local ledger, so none of this is cross-device.)

### Idempotency / double-tap
The first `reinitiate` **deletes the old ledger row**, so the Failed row leaves the feed immediately; a second Retry tap finds no row for that `uploadId` and no-ops. The ledger debounces duplicate sessions naturally — no extra guard needed.

## Other decisions folded in
- **Clear / Clear all DELETE the durable record** (row + temp cipher file via `UploadRepository.cancel`), not just hide a UI row — else a cleared row reappears on the next emission. Correct for a dead upload (no committed server file). Supersedes the W5a-3 "Clear = UI-only" note for the durable model.
- **Per-row `×` clear on Failed rows** (maintainer override of the earlier bulk-only spec) — same destructive delete path as Clear all.
- **Queued rows** render in their own "Queued · N" section, are cancellable (× kept — DEV-W5a-durable-001), and the footer pill is **hidden** when nothing is actively Uploading (Queued ≠ in-progress).

## Consequences
- Failed/Queued/in-flight uploads survive process death and are recoverable → reliability spec satisfied; closes bug 3 (Queued); kills the session-gone retry-storm in all three forms (status 404, complete 404/410, complete 500 dead-S3).
- **One-tap recovery for new failures; two-tap for a pre-fix stuck row.** A row that hit dead-S3 *before* this fix has a stale non-`SessionExpired` `lastErrorCode`, so its first Retry resumes (and re-fails, now reclassified to `SessionExpired`); the second Retry re-initiates. Any failure that occurs *after* the fix lands directly on `SessionExpired` → single Retry re-initiates.
- **Re-initiate restarts from chunk 0** (a fresh session has no cursor) — prior network transfer is re-sent, but the *encryption* work (the expensive part) is reused. Acceptable: the old session is dead anyway.
- A per-entity WorkInfo lookup inside the combine is fine (Room main-safe; mirrors the old `observeRunning` findById).
- **Known gap — orphan GC:** a `pending_uploads` row that's expired, never retried, and never cleared lingers in the Failed section indefinitely (and in the table). There is currently no time-based sweep. Candidate follow-up: an `expiresAt`-based cleanup (or auto-clear of long-dead Failed rows) so the table/feed don't accumulate stale entries. Flagged, not implemented here.
- **iOS caveat:** between BGTask drain passes (no task scheduled, app foreground) a row that was uploading reads as **Queued** until iOS wakes the task — faithful to the single-active-upload model, unlike Android's continuous Worker.
- If the temp cipher blob is gone when Retry/re-initiate runs (e.g. OS reclaimed it — though ADR-013 stores it under `filesDir`/`NSDocumentDirectory` to avoid that), the Worker's resume fails naturally with `SourceUnreadable` and the row returns to Failed with that reason; no upfront existence check needed.
