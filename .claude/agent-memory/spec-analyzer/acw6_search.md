---
name: acw6-search
description: W6 Search — 40 ACs; 2 AMBIGUOUS (scope-chip API gap, offline chip state); design cache refreshed; 7 rework items identified; output in worktree w6-w7-search-recents
metadata:
  type: project
---

# AC-W6 Search

**Output files (worktree w6-w7-search-recents, branch feature/w6-w7-search-recents):**
- Design cache: `docs/design-cache/search.md` (refreshed from 2026-05-07 — added Component Reuse Plan, Drift/DSM Blockers, Open Design Question sections)
- Acceptance criteria: `docs/specs/W6-search-acceptance.md`

**AC count:** 40 items total:
- Query Input: AC-W6-001 to AC-W6-010 (10)
- Scope Chips: AC-W6-011 to AC-W6-015 (5, including 1 AMBIGUOUS)
- Results List: AC-W6-016 to AC-W6-023 (8)
- Empty/Loading States: AC-W6-024 to AC-W6-027 (4)
- Error States: AC-W6-028 to AC-W6-030 (3, including 1 AMBIGUOUS)
- Navigation: AC-W6-031 to AC-W6-035 (5)
- Reliability: REL-001 to REL-004 (4)
- Security: SEC-001 to SEC-004 (4)
- Offline: OFF-001 to OFF-004 (4)
- Performance: PERF-001 to PERF-004 (4)
- Data Durability: DUR-001 to DUR-002 (2)
- Android: AND-001 to AND-003 (3)
- iOS: IOS-001 to IOS-003 (3)
- Edge/Error: ERR-001 to ERR-010 (10)

**AMBIGUOUS items (2):**
- AC-W6-015: Offline "Everywhere" chip disabled state — depends on resolving AC-W6-030
- AC-W6-030 (BLOCKER): `GET /search` has no `scope` or `parentId` parameter. Figma shows "Current folder" vs "Everywhere" scope chips but the API cannot differentiate them server-side. Options: (a) always query globally in W6 [recommended], (b) client-side parentId post-filter, (c) backend API extension. Decision required before implementation.

**Existing scaffolds inventory (what exists on main/HEAD):**
- REUSABLE: `SearchPagingSource`, `FilesApiService.search()`, `FileRepository.searchPaged()`, `SearchViewModel` (debounce/flatMapLatest/cachedIn), `SearchRoute`, `FoldioScopeChips`, Files-to-Search nav
- REWORK NEEDED (7 items): inline `SearchResultRow` → migrate to `FoldioSearchListItem`; `parentPath` resolver in domain; `ToggleSearchEverywhere` API wiring; offline chip disabled state; Variant G error retry button; Home→Search entry point; empty-state DS scenarios
- DO NOT WIRE: `FoldioRecentSearchesList` (search history OOS per replan)

**Figma:** node `1211:6744` — 8 phone-portrait variants (A-H) + 3 adaptive (landscape, tablet portrait, tablet landscape). Screenshots not yet materialized to disk (URLs in design cache, short-lived).

**Why:** W6 is the first discovery-and-control tail feature. Most of the data layer exists from Wave 2 file management. The main gaps are UI-layer: `SearchResultRow` must become `FoldioSearchListItem`, the scope chip needs an offline disabled state, and Home needs a search entry point.

**How to apply:** When shared-dev or presentation-dev pick up W6, direct them to `docs/specs/W6-search-acceptance.md` for all ACs and `docs/design-cache/search.md` (W6 refresh) for component specs. The AC-W6-030 AMBIGUOUS must be resolved (option a recommended) before presentation-dev implements scope chips.
