---
name: ac-r5-2d-multi-file-batch
description: AC checklist for R5.2d multi-file selection + batch upload — 55 ACs (VISUAL=14, FUNCTIONAL=30, INFRA=11); 3 ambiguous items flagged; 6 OOS guards
metadata:
  type: project
---

R5.2d AC output at `docs/acceptance/r5-2d-multi-file-batch.md`.

**Counts by category:**
- VISUAL: 14 (Sections 7–8: BatchUploadProgressSheet DS component + 4 golden previews)
- FUNCTIONAL: 30 (Sections 1–2, 5–6, 9–10, cross-cutting, edge cases)
- INFRA: 11 (Sections 3–4 Android/iOS actuals, Section 7 component declaration, Section 8 file locations)

**Ambiguous items (3):**
1. AC-R5-2d-041 — FAB UX entry point (long-press chips vs single-tap multi-file) — must be locked by designer in Phase 2.
2. IOS-002 — IosUploadTerminalEventBus extraBufferCapacity=16 may overflow for >16-file batches completing in rapid succession; developer must verify or bump to 64.
3. ERR-006 — iCloud Drive >20-file batch picker behavior (known iOS quirk); Phase 7 treats as known-limitation, not FAIL.

**OOS guards (6):** concurrent Worker tuning (W8), folder upload via OpenDocumentTree (W8), drag-and-drop (separate), UI pause (W5b), Wi-Fi-only pref (W4 settings), Pass-1-in-Worker (post-ADR-013 deferred).

**Key design decisions tracked:**
- PickResult.PickedBatch additive (R5.2a callers untouched); PickResult.Picked stays for single-file path
- MAX_BATCH_FILES=50 in commonMain constant; both actuals enforce same cap
- uploadBatch enqueues N independent Workers; one encryption failure does not abort siblings
- BatchUploadState.isVisible=false when batch size == 1 (snackbar path preserved)
- Cancel-before-clear ordering from ADR-011 §Consequences applies to batch cancel path
- IosUploadTerminalEventBus replay=0 preserved; batch terminal events may drop if foreground unsubscribed

[[ac_r5_2c_upload_worker]] [[ac_r5_2b_worker_key_slot]]
