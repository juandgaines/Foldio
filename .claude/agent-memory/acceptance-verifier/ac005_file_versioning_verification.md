---
name: ac005-file-versioning-verification
description: AC-005 File Versioning acceptance verification — ACCEPTED-WITH-DEVIATIONS at HEAD da67502; 56 PASS, 3 PARTIAL, 0 FAIL, 4 OOS confirmed
metadata:
  type: project
---

Feature: File Versioning (AC-005)
Branch: feature/file-versioning @ HEAD da67502
Date: 2026-05-28
Verdict: ACCEPTED-WITH-DEVIATIONS — CLEARED FOR MERGE

Counts: 56 PASS, 3 PARTIAL, 0 FAIL, 4 OOS-CONFIRMED, 1 NOT-APPLICABLE

**Why:** All blocking criteria pass. Three partials are all explicitly deferred scope (pagination scroll-load, preview viewer destination, presigned-URL retry on 403) or covered by a documented deviation.

Documented deviations:
- DEV-versioning-EXT-3: initial-fetch error auto-display silently swallowed; manual Retry still works. Accepted stop-gap.
- Preview destination stub: `onOpenPreview` is a no-op in HomeNavGraph.kt until the viewer feature (R5.4/ADR-019) lands.

Key resolved fixes before acceptance:
- EXT-1 (Compose slot-table desync): `rememberModalBottomSheetState()` hoisted unconditionally in FileVersionsScreen.kt:139
- EXT-2 (hardcoded "v" prefix): versionLabel is now UiText.Resource; resolved at composition boundary
- EXT-3 (duplicate refresh on subscribe): VM's priming `refresh()` call removed; repo's onStart carries the single refresh
- Phase 6b (Visual-Blockers 1-5 + Should-fix 1-5): goldens re-recorded; ✓ CURRENT chip added; typography consolidated; trailingHint slot on BottomSheetAction; footer line added; FoldioVersionCell got deviceName + deviceKind params

Golden coverage: 13 PNGs across VersioningScreenshotsKt (10) + DesignSystemScreenshotsPart2Kt (3 updated)
No drift-report.json: designer agent had no Bash; layoutlib goldens substituted (documented in versioning-design-audit-followup.md)

Pagination (AC-005-009 / PERF-004): PARTIAL — API plumbed (page/limit/hasMore); scroll-load deferred to future wave.

**How to apply:** Reference this for future versioning-feature work. The preview destination and pagination scroll-load are the two open follow-ups.
