---
name: w5a2-transfers-feed-verification
description: W5a-2 Sync tab active-transfers feed acceptance result — HEAD on feature/w5a-transfers-feed, 2026-05-25. 53 PASS, 0 FAIL, 1 PARTIAL (TAB-001 tablet layout). Cleared for merge with deviation records.
metadata:
  type: project
---

W5a-2 Sync tab active-transfers feed (branch feature/w5a-transfers-feed) verified 2026-05-25.

Result: 53 PASS, 0 FAIL, 1 PARTIAL (TAB-001 — tablet two-column layout + bottom-right pill not implemented), 7 OOS correctly absent.

**Why:** All behavioral, security, reliability, offline, performance, and durability criteria pass. The single gap is the responsive tablet layout (Row 4.1/4.2 in Figma `1444:8111`) — no `WindowWidthSizeClass.EXPANDED` branch in `SyncScreen.kt`. This is tracked as a W6 (device compatibility wave) deliverable, not a W5a-2 blocker.

**Key verified facts:**
- GAP-001 (fileName missing from SyncEvent.UploadProgress) resolved — `SyncEvent.UploadProgress` carries `fileName: String`; mapper threads it from wire payload.
- Dedup (local-wins) and stale eviction (60s) implemented via CAS in `SyncActivityAggregator._internal`.
- WARN-001/002 from code review resolved in commit `4dc3742` — CAS pattern mirrors BatchUploadAggregator; PERF-003 single-derivation of aggregateFraction confirmed.
- Pill copy deviation ("N in progress" vs Figma "Syncing N of M items") accepted by reviewer + designer — deviation record needed.
- Bespoke `SyncTransferItem` row (not `FileItemRow · v2`) blessed by reviewer.

**How to apply:** Create deviation records DEV-W5a-2-001 (pill copy) and DEV-W5a-2-002 (bespoke transfer row) before merge. Schedule TAB-001 for W6.

[[w5a1_sync_shell_verification]]
