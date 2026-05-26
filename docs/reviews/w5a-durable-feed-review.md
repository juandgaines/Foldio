# W5a Durable Sync Feed — Review + Audit (Phase 6)

Branch `feature/w5a-durable-feed` (stacked on #116). Contract: [ADR-017](../decisions/017-durable-sync-activity-feed.md).

## code-reviewer — PASS
All 8 review buckets clear (migration, Android/iOS `observeActivity` classification, Worker/BGTask error-persist, Clear=destructive correctness, snackbar-not-regressed, onStart guard, single-source). No critical/warning. 3 non-blocking notes — all folded into the fix loop:
- cancel/clear → `uploadRepository.cancel` now best-effort (try/catch, rethrow CancellationException). ✅
- iOS `UploadBGTaskHandler` reschedule block wrapped in try/finally so `scope.cancel()` always runs even if a DAO call throws (commit `a397719`). ✅
- row-group iteration computed once. ✅

## designer — PASS (after fixes)
- **restored Failed: PASS** — repopulates after restart, renders identically to live Failed (the core durability win).
- Queued state had 2 blocking fixes, both applied (commit `8e50f7b`):
  1. Per-bucket section headers — Uploading→"Transferring · N", Queued→"Queued · N", Failed→"Failed · N" (header binds to the group). ✅
  2. Footer pill hidden in all-queued state (predicate `transferring>0 || failed>0`; Queued is not active). ✅
- Copy "Queued" → "Queued to upload". ✅
- **Deviation (product decision):** × cancel kept on Queued rows (Figma queued is badge-only) — [DEV-W5a-durable-001](../deviations/DEV-W5a-durable-001-queued-cancel.md).

## Net
Failed/Queued/in-flight uploads survive app restart and stay retryable (spec 014 reliability); closes bug 3 (Queued). Build green (`:androidApp:assembleDebug` + iOS test-compile). iOS test *run* still blocked by the pre-existing Clibsodium link issue — compile is the gate.

> Process note: the first fix-loop attempt used `run_in_background` agents which branched worktrees from `main` (not this branch) — discarded + re-dispatched via TeamCreate (direct-to-branch). See `feedback_worktree_from_main` memory.
