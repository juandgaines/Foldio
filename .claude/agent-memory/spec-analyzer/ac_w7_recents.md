---
name: ac-w7-recents
description: W7 Recents standalone tab — 35 ACs (15 functional, 5 loading/empty/error, 7 offline/perf/reliability/security/durability, 2 platform, 6 edge cases); 4 AMBIGUOUS items flagged; output at docs/specs/W7-recents-acceptance.md in worktree w6-w7-search-recents
metadata:
  type: project
---

# W7 Recents Acceptance Criteria

35 ACs produced for the W7 Recents standalone tab promotion.

**Key finding:** The scaffold already exists at `filemanagement/presentation/recents/` (Screen, ViewModel, State, Action, Event) and `RecentsRoute` is already in the bottom-bar nav. W7 is primarily a polish + gap-fill wave, not a net-new feature.

**Biggest open design question:** Loading state — Figma Screen 5 specifies 6 × `skeleton · Kind=ListRow` rows but the current `RecentsScreen.kt:54` renders a centered `FoldioLoadingIndicator` spinner. W7 must decide: upgrade to skeleton rows (matches Figma) or keep spinner.

**4 AMBIGUOUS items:**
1. AC-W7-016 — spinner vs skeleton loading state
2. AC-W7-022 — whether refresh failure clears cached items from state (ViewModel may overwrite `items` on failure)
3. AC-W7-027 — `isOffline` field not in `RecentsState`; needs to be added
4. ERR-006 — no concurrent-refresh guard in ViewModel

**Data source correction:** replan §W7 mentions `sort=updatedAt` but the actual API has a dedicated `GET /files/recents` endpoint (already wired in `FilesApiService.kt:81`). ACs use the correct endpoint.

**Output files:**
- `docs/design-cache/recents.md` — updated with W7 promotion context + DS reuse table (worktree w6-w7-search-recents)
- `docs/specs/W7-recents-acceptance.md` — 35 ACs (worktree w6-w7-search-recents)

**Why:** [[ac002_file_management]] — Recents is a sub-feature of file management spec §2.3.
