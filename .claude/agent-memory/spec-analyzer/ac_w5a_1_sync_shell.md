---
name: ac-w5a-1-sync-shell
description: AC checklist for W5a-1 Sync tab screen shell + status header + connectivity states; 43 ACs total; 3 ambiguous items; 10 OOS guards
metadata:
  type: project
---

W5a-1 acceptance checklist produced 2026-05-25. Output at `docs/acceptance-criteria/AC-W5a-1-sync-shell.md`.

**Counts:** 43 AC items across 10 sections: Screen Shell (4), Connection Header (7), Scope Chips (5), Empty States (3), Reliability (2), Security (1), Offline (2), Performance (2), Platform (3 — AND+iOS+adaptive), Edge Cases (4), DS Pre-flight (4).

**3 ambiguous items flagged:**
- DS-W5a-003 `[AMBIGUOUS]`: existing `FoldioSyncStatusPill` (pill) + `FoldioSyncErrorBanner` (ERROR-only banner) may not satisfy the full-width `inline-card` Warning variant for the Wi-Fi-only paused state (Row 2.1) — a new `FoldioInlineCard(Warning)` component may be needed.
- AC-W5a-1-008 `[AMBIGUOUS]`: design cache shows no zero-count chip badge variant — hide badge when count = 0 until designer confirms.
- AC-W5a-1-012 `[AMBIGUOUS]`: no spec trigger distinguishes "No syncs yet" from "All synced" — treat "No syncs yet" as pre-first-SYNCED; confirm with product.

**10 OOS guards:** Active transfers, ongoing-operations-pill, failed-transfer list, Recent section, Conflicts section content, conflict-resolution dialog, ConflictRepository wiring, Transferring/Queued chip counts, skeleton placeholders (optional), W5a-2/3/4/W5'.

**Key grounding facts discovered:**
- `SyncRoute` + `SyncPlaceholderScreen` already exist in codebase — W5a-1 replaces the placeholder, not a new route.
- `SyncRepository.status: StateFlow<SyncStatus>` + `retry()` are fully implemented (Wave 3 + R4).
- `FoldioSyncStatusPill` and `FoldioSyncErrorBanner` already exist; both need re-use/verification in the new `SyncScreen`.
- `SyncStatus` has 5 values: CONNECTING, SYNCED, PAUSED, ERROR, OFFLINE — all covered by the AC set.
- Design cache Figma node IDs for 5 confirmed phones: A=`1444:8115` (active sync), B=`1444:8208` (paused/Wi-Fi), C=`1444:8291` (offline), D=`1444:8385` (failures), E=`1444:8483` (idle/all-synced).

**Why:** W5a is the first user-visible Sync surface; W5a-1 is the shell-only PR (~400 lines) gating W5a-2 (transfers) and W5a-3 (recents). SyncRepository data plumbing is complete from Wave 3 + R4.

**How to apply:** When W5a-2/3/4 AC sets are requested, cross-reference this memory to avoid re-issuing OOS guards already captured here. The ambiguous inline-card component gap is likely to surface again in W5a-2 (which adds more inline-card variants).
