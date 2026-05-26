---
name: durable-upload-feed-classification
description: How the Android durable Sync feed (observeActivity) classifies a pending_uploads row that lost its WorkInfo, and why no first-emission flush is used there.
metadata:
  type: feedback
---

`observeActivity()` (Android `WorkManagerUploadProgressSource`, ADR-017) classifies a `pending_uploads` row whose WorkInfo WorkManager has pruned (past ~24h retention) as **Failed** — folded into the same `else ->` branch as FAILED/CANCELLED in `when(info?.state)`, so `info == null` needs no dedicated arm.

**Why:** A successful upload DELETES its `pending_uploads` row. Therefore any row that outlives its WorkInfo necessarily ended without success → Failed is the only sound classification. SUCCEEDED can never appear in this feed. Team-lead confirmed this collapse was the right call.

**How to apply:** When extending the durable feed (Android or the iOS analog), keep the invariant "surviving row + no live success signal = Failed". Do NOT add a first-emission/historical flush to `observeActivity()` — that flush exists only on the transient snackbar path (`observe()`) to prevent ghost-snackbar storms ([[feedback_first_emission_flush_workinfos_flow]]). The durable feed's entire purpose is to RE-SURFACE Queued/Failed/Uploading rows on cold start; it populates the list only and must never fire snackbars. Build a `Map<uploadId, WorkInfo>` once per `combine` emission (via `recoverUploadIdFromTags`) so per-row classify is O(1) with the entity as the single read — no extra DAO calls in the hot path.
