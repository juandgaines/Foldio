# ADR-029: Resumable background download (W5b / Gap B)

**Status:** Accepted.
**Date:** 2026-06-09.
**Specs:** 003 (Upload & Download), 008 (Offline Access), 013 (Performance), 014 (Reliability).
**Related:** [ADR-011](./011-worker-accessible-master-key.md) (Worker-accessible key — downloads need none), [ADR-014](./014-ios-26-bg-continued-processing-task.md) (iOS BGTask types), [ADR-018](./018-unified-transfers-surface.md) (unified transfers / Sync feed), [ADR-019](./019-downloads-custom-downloader-decrypt-on-access.md) (custom downloader + decrypt-on-access), [ADR-023](./023-per-version-dek-envelope-encryption.md) (per-version DEK — cache coordinate is inert), [ADR-026](./026-edit-envelope-cache-and-offline-edit.md) (two-cache), [ADR-027](./027-slice-first-stacked-pipeline.md) (slice-first pipeline — shipped as PRs #207/#212/#209/#210), [ADR-028](./028-storage-placement-and-backup-policy.md) (`.part`/`.bin` placement + backup exclusion).

## Context

"Available offline" (`DownloadRepository.queueDownload`) was an inline `viewModelScope` single-GET of the whole encrypted envelope: not resumable, died with the app process (row stuck `DOWNLOADING`), no disk-space guard, no progress, and a double-tap could race two rows. This is **Gap B** of the storage-lifecycle master plan. W5b converts it into a **WorkManager/BGTask-driven, resumable, streaming ranged download** that survives app-kill + reboot, mirroring the proven upload-Worker infrastructure. Android + iOS ship in lockstep (parity rule).

## Decision

### §1 — Streaming `Flow<RangeEvent>` fetch API
`DownloadApiService.fetchCiphertextRangeStreaming(url, startByte): Flow<RangeEvent>` — a cold flow built on Ktor `prepareGet().execute` and wrapped in **`channelFlow`** (NOT plain `flow`): `execute` drains the body on `Dispatchers.IO`, and emitting from that off-collector context is exactly what `channelFlow.send` is for (a plain `flow` trips the collect-context invariant). It emits exactly one `RangeEvent.Header(isFullRestart, totalLength, alreadyComplete)` then zero-or-more `RangeEvent.Chunk(bytes)`. **HTTP/transport errors are thrown, not emitted** — a mapped status throws `DataErrorException` (the codebase's Paging boundary type), a mid-stream socket drop throws the raw I/O exception; the collector maps both. (An earlier revision used `(onResetForRestart, onBytes)` callbacks + a `RangeFetchOutcome` return; reworked to the flow on review feedback so the repository owns the write side without inverted callbacks.)

### §2 — Chunk-aligned resume from `.part`
The repository streams `Range: bytes=$partialSize-` straight onto a `.part` file (ADR-028 placement). `206` → append; `200` (server ignored Range) → the restart `Header` truncates the `.part` before the first chunk so bytes land from offset 0; `416` → already complete, promote as-is. On success the `.part` is atomically promoted to `.bin`. App-kill safe: the `.part` + the durable QUEUED/DOWNLOADING row are all the next run needs. **No master key** — downloads store ciphertext at rest and decrypt on access (ADR-019/ADR-023), so the cache coordinate is cryptographically inert.

### §3 — Per-request infinite timeout (the device-test bug)
`HttpClientFactory` sets a global `requestTimeoutMillis = 30s` for REST calls. A large download (an 80 MB envelope over a constrained tunnel) exceeds that and the global cap **guillotines the stream mid-transfer**. The streaming fetch + the full `fetchCiphertext` therefore override it per-request to `HttpTimeoutConfig.INFINITE_TIMEOUT_MS` — infinite overall budget, while the unchanged `socketTimeoutMillis = 30s` still aborts a genuine stall (no bytes flowing). Downloads thereby join uploads (`UploadApiService.putChunk`) and SSE, which already opt out of the request timeout. **Any large-binary transfer added later must do the same.**

### §4 — Live progress via the durable row
`resumeDownload` updates the row's `bytesDownloaded` every ~4 MiB (throttled — NOT per 64 KiB stream window) as chunks land. Because `observeDownloads()` derives `progressFraction = bytesDownloaded/totalBytes`, this single write drives BOTH the Sync-feed progress bar (ADR-018) and the Worker's foreground notification `%` — the Worker observes `observeDownloads()` and republishes into the notification, the same observe-and-publish shape as `UploadWorker`. The `download_progress` notification channel is `IMPORTANCE_LOW` (silent, shade-only) by design — background pre-fetch the user does not actively watch.

### §5 — Platform runners
**Android `DownloadWorker`** (`CoroutineWorker` + `KoinComponent`): `trySetForeground` 3-catch wrapper, `FOREGROUND_SERVICE_TYPE_DATA_SYNC`, transient `DataError` → `Result.retry()` / terminal → `Result.failure()`. `AndroidBackgroundDownloadScheduler.enqueueUniqueWork("download-$fileId-$versionId", KEEP)` + `NetworkType.CONNECTED` + `setRequiresStorageNotLow`. **iOS** uses a silent `BGProcessingTask` (identifier `com.plcoding.foldio.downloadFetch`) — NOT `BGContinuedProcessingTask` (that's upload's Control-Center pill); a pin is fire-and-forget. The interface `BackgroundDownloadScheduler` is a platform-only Koin binding (no commonMain default — would collide under `allowOverride=false`); PR2 bound a `NoOpBackgroundDownloadScheduler` placeholder, PR3/PR4 edited it to the real scheduler.

### §6 — Self-heal + transient retry
`queueDownload` does NOT dead-end on an existing QUEUED/DOWNLOADING/PAUSED row — it re-calls `enqueueDownload` (KEEP dedups a live Worker, recreates a missing one) so a row with no live Worker behind it (Worker died, or a no-op scheduler during partial rollout) self-heals on re-tap instead of stranding. **It keys on `existing.versionId`, NOT the call parameter** — the Worker runs `resumeDownload(fileId)` which streams into `(fileId, existing.versionId).part`; keying on a divergent param version (SSE advanced the server version mid-flight) would spawn a second un-deduped Worker into the same `.part` → AEAD corruption (caught post-merge, fixed in #213). Migrating a pin to a newer version is `refreshDownload`'s job. Mid-stream drops map to a transient code so the Worker retries + resumes; terminal failures `markFailed`. `COMPLETED` short-circuits.

## Consequences

- An offline pin survives app-kill, reboot, and tunnel slowness; resumes from the chunk cursor; shows live progress; self-heals a stranded row.
- **Device testing found three bugs that compile + unit tests + adversarial review + the review bots all missed** (the recurring "static gates miss runtime behavior" lesson): the §3 timeout, the §4 missing-progress, and a §6 transient/zombie dead-end. All were fixed and are baked into this ADR. Reinforces that strict-scope (crypto/Worker/download/on-disk) features are **device-gated**, not pipeline-gated.
- Diagnostics for this subsystem: WorkManager state lives in `no_backup/androidx.work.workdb` (unencrypted — pull + sqlite3) NOT the SQLCipher `foldio.db`; `adb shell am broadcast -a androidx.work.diagnostics.REQUEST_DIAGNOSTICS -p <pkg>` dumps every WorkSpec; `.part`/`.bin` sizes under `run-as … files/download_cipher_cache/` prove byte flow.

## Follow-ups

- **iOS device test** — the iOS BGProcessingTask path (#210) is merged for parity but was not exercised on a device this session.
- **Phase 3 / Gap A (#199 Phase J)** — SSE + periodic refresh of pinned files **converges onto this `DownloadWorker`** (`enqueueRefresh(fileId, newVersionId)` → version-migration branch). Built next.
- Deferred (not v1): user-facing Pause/Resume control, Wi-Fi-only setting, a heads-up (non-LOW) progress notification.
