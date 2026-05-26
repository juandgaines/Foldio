---
name: feedback-durable-feed-pure-projection
description: When a feed is sourced from a durable observeX() snapshot, the aggregator becomes a pure projection — no optimistic view-side removal; Clear must delete the durable record
metadata:
  type: feedback
---

When a presentation feed is rewired to a DURABLE source (`Flow<List<X>>` derived from a persisted table ⨝ live state, e.g. ADR-017's `UploadProgressObserver.observeActivity()` over `pending_uploads`), the aggregator/VM must become a PURE PROJECTION of the latest snapshot:

- The aggregator holds one `setActivity(list)` entry that folds the full list into state. Drop all per-row bookkeeping, clocks, and linger/eviction machinery — a completion is now a REMOVAL from the next emission, not a lingering "Done" row.
- NO optimistic view-side removal on Retry/Clear/Cancel. The durable feed is the single source of truth: a removed/changed row only disappears/reclassifies when the feed RE-EMITS without/with it. Optimistic removal would just reappear on the next emission.
- "Clear" becomes DESTRUCTIVE: it must DELETE the durable record (repository `cancel`/clear path that removes the row + any temp file), not hide a UI row. A UI-only clear reappears on the next emission.
- Keep the transient snackbar path (live `observe()` with first-emission dedup) SEPARATE and untouched — the durable feed populates the LIST only; never fire snackbars off it (ghost-snackbar storm on cold start). In Foldio that snackbar path lives in the global batch-upload sheet VM, not the Sync VM.

**Why:** ADR-017 (W5a durable Sync feed) — failed/queued/in-flight uploads must survive process death + stay retryable; the old live-only feed (`observeRunning`+`observe`) left the Sync screen empty after restart and couldn't retry.

**How to apply:** Any time a feed moves from live events to a durable persisted snapshot. Test the projection by emitting a new list and asserting the prior snapshot is replaced wholesale; test Clear/Cancel by asserting the repository delete call + that the row drops only after a follow-up empty emission. Links: [[wave2_review_patterns]].

Pill caveat: a "{done} of {total}" footer copy has NO basis under a durable feed — completed rows leave the feed, so there's no surviving done count. Flag it; pass `doneCount = 0` and surface to the lead.
