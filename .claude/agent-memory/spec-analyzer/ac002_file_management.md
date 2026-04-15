---
name: AC-002 File & Folder Management
description: 101 AC items for Wave 2 file management; 1 ambiguous item flagged; output at docs/acceptance-criteria/AC-002-file-management.md
type: project
---

Wave 2 acceptance checklist generated 2026-04-13 from spec 002, API docs 03/07/08/00-overview, and wave-2 plan.

101 criteria across 11 sections: Browse & Navigation (9), Folder Creation (6), Rename (7), Move (8), Delete (6), Search (8), Recents (5), Storage (4), Offline Behavior (8), Pull-to-Refresh (3), Error Handling (7), Performance (4).

**Why:** Consumed by code-reviewer and acceptance-verifier agents in Phase 6–7 of the Wave 2 pipeline.

**How to apply:** Reference AC-002-xxx item IDs when filing spec-gap comments in code review. Deferred items (batch ops, share/export, SSE, upload, camera) are not testable in Wave 2.

Flagged item:
- AC-002-073 [AMBIGUOUS]: spec does not state whether versionHistoryBytes must be surfaced in Wave 2 UI; domain model must retain the field but Wave 2 display is optional.
