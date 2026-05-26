---
name: durable-feed-single-active-classification
description: iOS observeActivity() classification under the single-active-upload BGTask model; why a durable StateFlow active-signal is needed
metadata:
  type: project
---

The W5a durable Sync feed (ADR-017) iOS actual of `UploadProgressSource.observeActivity()` must classify each surviving `pending_uploads` row as Uploading / Failed / Queued, but iOS has NO per-worker state machine like Android's WorkManager (ENQUEUED/RUNNING/FAILED). iOS drains the queue one row at a time inside a single `BGContinuedProcessingTask`.

The fix: `IosUploadRunningProgressBus` carries a durable `StateFlow<UploadRunningProgress?> active` (distinct from its `replay=0` SharedFlow samples) — `emit()` sets it, the BGTask `clearActive()`s on each row settle. `observeActivity()` = `combine(pendingUploadDao.observeAll(), active)`; a row matching `active.uploadId` → Uploading (+fraction), else `lastErrorCode != null` → Failed, else Queued. `lastErrorCode` is persisted by `UploadBGTaskHandler` on the non-retryable `DomainResult.Failure` path via `setLastErrorCode(error.toErrorCode())` before settle (a retryable *throw* leaves the row Queued for the next launch — do NOT mark it Failed there).

**Why:** A `replay=0` sample stream cannot answer "which upload is active?" on a cold subscribe (empty buffer). The durable StateFlow is the cold-readable answer so a fresh Sync-screen subscriber renders the in-flight row correctly.

**How to apply:** Known limitation — between drain passes (app foreground, no BGTask scheduled) `active` is `null`, so a row that WAS uploading shows Queued, not Uploading, until iOS wakes the task. This is faithful to iOS (no upload is genuinely in flight while the BGTask isn't scheduled); Android shows continuous Uploading because its Worker runs in the foreground. Don't "fix" this by faking an active signal. Committed on `feature/w5a-durable-feed` (c4096d6, 2026-05-26).
