---
name: ac-w5a-2-transfers-feed
description: AC checklist for W5a-2 Sync tab active transfers feed; 47 AC items; 1 domain-model GAP (SyncEvent.UploadProgress missing fileName); 4 ambiguous; 7 OOS guards; output at docs/acceptance-criteria/AC-W5a-2-transfers-feed.md
metadata:
  type: project
---

W5a-2 acceptance checklist produced 2026-05-25. Output at `docs/acceptance-criteria/AC-W5a-2-transfers-feed.md`.

**Counts:** 47 AC items across 11 sections: Transferring section (8), Other-device uploads (8), ongoing-operations-pill (6), Transferring scope chip (3), Connectivity-aware empty body (5), Reliability (4), Security (3), Offline (2), Performance (3), Data Durability (1), Platform (4 — AND+iOS+tablet), Edge Cases (6), DS pre-flight (4), OOS guards (7).

**Critical GAP flagged:**
- GAP-001 (BLOCKER): `SyncEvent.UploadProgress` in `sync/domain/SyncEvent.kt` carries only `(uploadId, progress: Int, eventId)` — the spec's `UPLOAD_PROGRESS` event lists `fileName` as a key payload field but the domain model dropped it during R4 Wave 3. Without `fileName`, other-device upload rows cannot display a human-readable label. Fix: add `fileName: String` to `SyncEvent.UploadProgress` and thread through `SyncEventMapper`. `PendingUploadDao.findById` MUST NOT be used as fallback — that DAO only holds this device's sessions.

**4 ambiguous items:**
- AC-W5a-2-013: stale-row eviction timeout (60 s assumed, no spec value).
- AC-W5a-2-016: placeholder label for other-device rows when GAP-001 is not fixed before this PR.
- PERF-002: SSE burst debounce interval (100 ms assumed).
- DS-W5a2-002: `ongoing-operations-pill` drift=yes — verify Cut/Cancel layout variant exists.

**Key data-source facts discovered:**
- `UploadProgressObserver.observeRunning()` emits `UploadRunningProgress(uploadId, displayName, fraction)` — LOCAL device source, `displayName` already available from `UploadProgressSource`.
- `SyncRepository.events: Flow<SyncEvent>` — OTHER-device source. `SyncEvent.UploadProgress` is parsed but has no registered consumer as of HEAD.
- `SyncState.transferringCount` is wired to 0 in W5a-1 and must be live-wired in W5a-2.
- `BatchUploadAggregator` (already in `FileBrowserViewModel`) is NOT re-used by SyncViewModel — the VM builds its own transfer-row map keyed on `uploadId`.

**7 OOS guards:** failed-transfer list (W5a-3), Recent/synced section (W5a-3), Conflicts section (W5a-4/W5'), batch-sheet redesign (W5a-5), cancel/pause controls (W5a-5+), download progress (R5.4), OperationProgress events (W5a-3+).

**Why:** W5a-2 is the first PR that actually consumes `SyncEvent.UploadProgress` (parsed in R4 but unrouted). The GAP-001 fix is a prerequisite for full spec-fidelity; without it the other-device labeled row AC cannot pass.

**How to apply:** Cross-reference [[ac-w5a-1-sync-shell]] for W5a-1 shell ACs; W5a-3/4 checklists should note that stale-row eviction and the `OperationProgress` feed are already OOS-guarded here.
