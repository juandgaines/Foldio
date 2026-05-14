---
name: phase-c-files-gap-analysis
description: 2026-05-13 Phase C DS gap analysis on revised Figma 1139:1595; 50 states cataloged (8 with node IDs, 42 TBD); 18 net-new DS atoms; 7-PR stack planned
metadata:
  type: project
---

Phase C of happy-doodling-dolphin.md completed 2026-05-13 by designer (this agent).

**What was done:**
- Rewrote `docs/design-cache/files-browsing.md` with full 50-state matrix (Phone-Portrait base 1–5, additions 6–8, Landscape 9, Tablet 10–11, additions 12–16, gap closure 17–24, cross-cutting 25–28, delete-undo 29–31 + 39–40, upload collision 32–34, drag-to-move 35–38, copy/paste 41–43, move-to 44–46, download 47–50, Tablet T1–T4, Landscape L1–L4).
- Appended Phase E stacked-PR sequencing table to `ds-components-inventory.md` (PR B in flight + PRs 1–7 for ~18 net-new atoms).
- Captured 17 Figma screenshots (7 confirmed feature states + 10 DS atom proofs); URLs in `files-browsing-screenshots/_README.md` with curl commands.

**Why:** Plan author wanted DS gap closed before W4.5 Files polish kicks off. Code can't proceed against undrawn or unimplemented atoms.

**How to apply:** Phase E (W4.5 Files polish flow integration) is blocked until PRs B + 1–7 land in `core/designsystem/`. PR sequencing is in `ds-components-inventory.md` "Phase E stacked-PR sequencing" section. Follow that order; the candidate "atoms" `FoldioContextMenuSheet`, `FoldioDownloadRowVariant`, `FoldioPartialErrorRow`, `FoldioBulkOutcomeSnackbar` are NOT separate — they fold into existing Figma frames (`item-actions-sheet`, `file-list-item·v2` Sync axis, `snackbar` Kind=BulkPartial).

**Blocker still open:** 42 of 50 states have `TBD` node IDs because `mcp__figma__get_metadata(1139:1595)` returned 107,801 chars single-line and there's no `Bash`/`jq`. Next dispatch from Bash-equipped session needs to `jq` the dumped file at `tool-results/mcp-figma-get_metadata-1778726265964.txt` to populate the IDs. Same shape blocker as the 2026-05-07 dispatch (see [[feedback_section_metadata_too_large]] and [[feedback_no_shell_curl_blocker]]).

**Drift on existing atoms uncovered (informs PR 3 + 4 scope):**
- `file-list-item·v2`: 75 variants in Figma, ~10 in code. Missing Drag (4 states), Stale, UploadQueued/DownloadQueued/DownloadFailed, Conflict, ContextMenu split, Selection=Unchecked.
- `app-bar/browse`: 4 variants, code may only cover Default.
- `breadcrumb`: Expanded state missing.
- `sync-badge`: 12 states declared, code covers ≤7.
- `snackbar`: 6 Kind variants declared, verify BulkPartial + Move action-slot in code.
- `fab`: Expanded mini-menu states not in code (collapsed only).
- `nav`: Drawer + Rail variants entirely missing.

**Figma gaps flagged to design lead:**
1. `FoldioDragOverlay` (state 38) — undrawn at DS-atom level.
2. Info / file-details sheet (state 13) — no clear variant.
3. Tablet two-pane scaffold composition — no assembled view (ADR-008 specifies layout but no Figma frame).
4. 42 unresolved screen nodes inside `1139:1595`.
