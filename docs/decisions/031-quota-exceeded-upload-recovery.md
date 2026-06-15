# ADR-031: Quota-exceeded upload recovery (#299)

**Status:** Accepted.
**Date:** 2026-06-15.
**Specs:** 003 (Upload & Download), 009 (Storage Management), 014 (Reliability).
**Related:** [ADR-015](./015-app-global-batch-upload-sheet-ownership.md) (app-global host pattern — mirrored here), [ADR-016](./016-upload-progress-aggregators.md) (in-flight progress is local-only — why the sheet shows server-acked progress), [ADR-025](./025-client-local-conflict-resolution.md) (the contrasting case — a 409 that IS preserved), [ADR-027](./027-slice-first-stacked-pipeline.md) (slice-first pipeline — shipped as PRs #304 + #305).

## Context

A foreground upload that exceeds the per-user storage quota gets `409 STORAGE_QUOTA_EXCEEDED` at `POST /uploads/initiate`. Pre-#299 the client surfaced a generic failure snackbar with no recovery path. The backend was extended to make recovery actionable: the 409 now carries `details { quotaBytes, storedBytes, reservedBytes, requestedBytes, reclaimableBytes }`, a new `GET /uploads` lists the caller's in-flight sessions across devices, `DELETE /uploads/{id}` frees reserved quota + emits an `UPLOAD_CANCELLED` SSE, and `/uploads/initiate` accepts an optional `deviceName`. This ADR records the **non-obvious client decisions** — several were corrected during on-device testing, which is the source of truth for this strict-scope (upload) feature.

## Decision

### §1 — The quota 409 stays terminal (no AWAITING / temp-blob preservation)
Retry is **manual re-pick**: the 409 deletes the temp cipher blob exactly as a normal failure does — no recoverable `AWAITING_CONFLICT_RESOLUTION`-style state, no preserved ciphertext. After freeing space the user re-triggers the upload. This keeps the data layer simple; the recovery UX lives entirely in presentation. (Contrast ADR-025, where a 409 at initiate IS preserved — that case is a version conflict the user resolves in-place; a quota block has no in-place resolution.)

### §2 — Global mount, not Files-scoped (mirrors ADR-015)
The recovery overlay is driven by a Koin `single` **`QuotaRecoverySignal`** (`StateFlow<QuotaRecoveryRequest?>` + `show(details)`/`dismiss()`, owns a per-open token) and rendered by **`GlobalQuotaRecoveryHost`** mounted once in `App.kt` above the bottom-nav `NavHost` — the same pattern as `GlobalBatchUploadSheetHost`. The first cut mounted it inside the Files route off `FileBrowserState`; device test showed a 409 raised after the user navigated away from Files never surfaced. Upload-error sites now raise the signal; "Free up space" navigates to Files root via the root `NavController`.

### §3 — Cancel via the full `cancel()`, not a remote-only DELETE
The active-uploads sheet lists **every** in-flight session from `GET /uploads`, including **this device's own**. Cancel therefore routes through `UploadRepository.cancel()` (stops the local `UploadWorker` + deletes the temp blob + pending row + best-effort server DELETE), NOT a HTTP-only `cancelRemote()`. A remote-only DELETE left the local Worker chunking and raced the S3 multipart to completion → `500 S3_ERROR "upload does not exist"`. `cancel()` always stops the upload locally and returns `Success` regardless of the server leg. (`cancelRemote()` remains on the interface but is now unused by this flow.)

### §4 — Optimistic row removal + close-when-empty (do NOT re-fetch after cancel)
After a confirmed cancel the cancelled rows are dropped from the list **optimistically**; we do **not** re-`GET /uploads`. The dev backend leaves a cancelled session listed as `IN_PROGRESS` (the `S3_ERROR` dead-session), so re-fetching would resurrect the just-cancelled "stuck" row forever. The overlay closes only when the list becomes empty; a single cancel with rows remaining keeps the sheet open (the vanished row is the feedback). The success snackbar is announced only on close (otherwise it sits behind the still-open sheet) and is shown on a route/app-scoped coroutine — NOT the event collector — so the `Close` event dismisses the sheet *before* the snackbar surfaces.

A consequence (the review bot's finding, **accepted as-is**): because `cancel()` is best-effort, the overlay can close with a success snackbar even if the server DELETE didn't actually reclaim quota. Adopting "keep rows whose server cancel failed" would re-introduce the stuck-dead-session bug (with `S3_ERROR`, "failed" is the common case). The local upload is genuinely stopped; an un-reclaimed server quota is a backend session-cleanup issue, not the client's to paper over by stranding the user.

### §5 — Fresh ViewModel per open (explicit `koinViewModel` key)
`QuotaRecoveryOverlay` resolves its VM with an explicit key `"quota-recovery-<token>"`. `koinViewModel` resolves by type within the `ViewModelStore`, so without a per-open key a second 409 replayed the previous instance — stale `uploads`/`step`, and a VM left on `Step.Sheet` skipped the dialog and never re-fetched. The per-open token guarantees each 409 restarts at the storage-full dialog and re-hits `GET /uploads`.

### §6 — Per-session rows, server-acked progress
The sheet renders **one row per session** verbatim from `GET /uploads` (not grouped by device) — title = file name, subtitle = `device · size · NN%`/`Queued`, progress = `(lastSuccessfulChunk + 1) / totalChunks`. This is **server-acknowledged** progress (per ADR-016, in-flight progress is local-only), so for this device's own upload it lags the local notification — expected, not a bug.

### §7 — Defensive SSE parsing for `UPLOAD_CANCELLED`
`parseUploadCancelled` resolves `uploadId` as `payload.uploadId ?: itemId` (the top-level `itemId` carries it per the SSE doc), mirroring the sibling parsers; `UploadCancelledPayload` is all-optional so a server-omitted field can't throw `MissingFieldException` (which `decodePayload` swallows → the whole Worker-stop event would be dropped); an unknown/missing `reason` defaults to `USER_CANCELLED` so the local Worker still halts. The dispatcher stops a matching **local** in-flight upload (cross-device cancel) and no-ops for remote-only ids. `UploadApiService.listActiveUploads()` returns DTOs; the DTO→domain mapping is the repository's (layer rule).

## Consequences

- A quota block is recoverable from any screen without re-encrypting until the user re-picks; the local upload always stops on cancel; the list never strands a dead session.
- **Device testing drove §2–§6** — the global mount, full-`cancel()`, optimistic-removal, snackbar-ordering, fresh-VM, and the `90%%`/double-percent string fix were all found on-device after green compile + unit tests + bot review. Reinforces the strict-scope = device-gated rule (see ADR-029).
- Shipped as two stacked PRs: **#304** (feature) + **#305** (SSE robustness + DTO boundary + global flow). Device-verified on Pixel 8 Pro + Huawei DBY-W09.

## Follow-ups

- **Backend**: `DELETE /uploads/{id}` / cancellation should remove the session from `GET /uploads` (it currently lingers as `IN_PROGRESS` after `S3_ERROR`), so the client's optimistic removal isn't masking a server inconsistency.
- Designer goldens for the 3 new DS atoms (`FoldioStorageFullDialog`, `FoldioActiveUploadsSheet`, `FoldioActiveUploadSessionRow`) — Figma `2652:14715` / `2652:14768`.
