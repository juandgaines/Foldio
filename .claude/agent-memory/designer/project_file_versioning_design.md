---
name: file-versioning-design
description: 2026-05-28 file-versioning design cache decisions — 3 DS atoms re-skin, AC-005-003 resolution, Figma-vs-spec disagreements
metadata:
  type: project
---

2026-05-28 (`feature/file-versioning` worktree) — Phase 2 DESIGN for AC-005 file-versioning.
Design cache at `docs/design-cache/versioning.md` (Foldio-versions worktree).

**Key decisions:**

1. **3 NEW DS atoms** all have stub Compose impls already on `main` (`FoldioVersionComponents.kt`,
   `FoldioVersionActionsSheet.kt`) that **drift from the revised Figma**. Phase 3 must
   re-implement, not extend.

2. **AC-005-003 resolution** — Figma `item-actions-sheet` (1122:1585 Kind=File) does NOT
   currently draw a "Versions" entry. Decision: **append "Versions" row between Share and
   Delete** in `FoldioItemActionsSheet.actionsForKind()` with `Icons.Filled.History` icon.
   Logged Figma follow-up to draw the row.

3. **Figma vs Spec disagreements (3):**
   - "Save as new file" action in `version-actions-sheet` (1819:11251) maps to the REMOVED
     `/fork` endpoint (spec §5.4). **Do NOT ship.** Figma is stale on this row.
   - `version-cell` (1535:8723) labelled "YOUR VERSION" / "SERVER VERSION" is a
     **conflict-resolution side-by-side atom** (spec §7), NOT a version-history atom. It
     satisfies zero AC-005 rows. Ship the re-skin for the upcoming conflicts feature.
   - JetBrains Mono typography in Figma not present in app theme. Keep Inter. Log
     `DEVIATION:typography`.

4. **Composed-only screens (no Figma frame):**
   - `FileVersionsScreen` itself (LazyColumn of `FoldioVersionRow`, scaffold with browse top-bar)
   - Bulk cleanup confirmation dialog (reuses `dialog` 820:244 destructive variant + Settings
     row 2.2 pattern)
   - Both must ship Phase 6 goldens with `figmaNode: null` per `kmp-visual-comparison`
     naming-bridge convention.

5. **PNG capture blocker** — designer cannot run curl; capture URLs recorded in §10
   provenance table. Shell-capable follow-up required to materialize
   `docs/design-cache/versioning/*.png`. Phase 6 audit reformats via MCP anyway so blocker is
   for Phase 3 dev convenience only.

**Why:** AC-005 (64 rows) needs implementation; Figma section was revised post-2026-05-07 so
existing design caches and Compose stubs are stale; the 3 atoms exist but the full screen
scaffold doesn't, so designer-derived composition is documented.

**How to apply:** Phase 3 (CODE) reads `docs/design-cache/versioning.md`; presentation-dev
re-implements the 3 atoms + builds `FileVersionsScreen` + extends `FoldioItemActionsSheet`
with the "Versions" row; shared-dev wires the 6 endpoints. Phase 6 audit must flag the 3
Figma-vs-spec disagreements (§11) as REDUCED CONFIDENCE Figma-stale findings, not CRITICAL
bugs.

Related: [[project_status]], [[feedback_no_shell_curl_blocker]],
[[feedback_dark_only_this_iteration]], [[feedback_extended_colors_pattern]],
[[feedback_no_remember_in_ds_components]], [[feedback_ds_component_previews_mandatory]],
[[feedback_visual_loop_three_way_gate]].
