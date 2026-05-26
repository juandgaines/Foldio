---
name: ac-w5a-3-failed-recent
description: AC checklist for W5a-3 Sync tab Failed transfers + Retry/Clear-all + Recent section; 42 AC items + 4 new SyncAction entries; 2 data-source GAPs; 6 ambiguous items; 7 OOS guards; output at docs/acceptance-criteria/AC-W5a-3-failed-recent.md
metadata:
  type: project
---

W5a-3 acceptance checklist produced 2026-05-25. Output at `docs/acceptance-criteria/AC-W5a-3-failed-recent.md`.

**Counts:** 42 numbered AC items + 4 SyncAction additions across sections: Failed data model (5), Failed rendering (7), Retry/Clear-all actions (5), Retry logic (3), Failed chip (4), Recent data model (4), Recent rendering (7), cross-cuts (Reliability=5, Security=3, Offline=3, Performance=4, Durability=3), platform (Android=2, iOS=2, tablet=1), edge cases (8), DS pre-flight (3), OOS guards (7).

**2 critical data-source GAPs:**
- GAP-W5a-3-001 (MUST RESOLVE): "Recent synced" data source — in-memory SyncEvent log (ephemeral, needs DAO lookup per row for displayName) vs Room `observeRecents(): Flow<List<Item>>` (recommended: durable, live, full metadata). Implementer must decide and document as ADR.
- GAP-W5a-3-002 (LOW): Retry of session-expired upload — second failure is safe default; product decides if special affordance needed.

**6 ambiguous items:**
- AC-W5a-3-019: row move on retry (stays in Failed vs optimistic move to Transferring until Worker confirms).
- AC-W5a-3-021: "Failed" chip — add to `SyncScopeChip` enum or inline under ALL? Current enum has no FAILED entry.
- AC-W5a-3-027: Recent section item cap (20 default).
- AC-W5a-3-028: Dedup between Transferring and Recent rows for same file.
- AC-W5a-3-036: "Recent" chip — replaces "Queued" or is a fifth chip?

**Key implementation facts:**
- `SyncActivityAggregator.onLocalTerminal(Failed)` currently EVICTS the Failed row — W5a-3 must retain it in a parallel Failed store (new `FailedUploadStore` Koin `single` or extended Aggregator).
- Retry path = `BackgroundUploadScheduler.enqueueUpload(uploadId)` only; no master key access in ViewModel (ADR-011).
- Clear all = in-memory view removal only; no Room delete, no server cancel (DUR-001).
- `FileRepository.getRecents(limit = 20)` already exists as a suspend fun; needs a `Flow` variant (`observeRecents`) for live updates without SSE-driven re-fetch thundering-herd.
- New `SyncAction` subtypes required: `OnRetryUpload(uploadId)`, `OnClearFailedUpload(uploadId)`, `OnRetryAllFailed`, `OnClearAllFailed`.
- `SyncScopeChip` enum needs a FAILED entry AND potentially a RECENT entry (current enum: ALL, TRANSFERRING, QUEUED, CONFLICTS).

**Why:** W5a-2 evicts Failed rows immediately — they are W5a-3's surface. The Recent section is the "completed state" signal required by spec 006 §6.3 ("completed state is shown when sync finishes"). Both sections must be in scope for the spec's "failure with clear error + manual retry" and "completed state visible" criteria to be testable.

**How to apply:** Cross-reference [[ac_w5a_2_transfers_feed]] for the SyncActivityAggregator CAS contract (must not break). Cross-reference [[ac_w5a_1_sync_shell]] for SyncScopeChip enum baseline and SyncState shape. W5a-4 checklist should note that OOS guards OOS-W5a-3-001/002 (Conflicts section) are still in force.
