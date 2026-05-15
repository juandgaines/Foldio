# UPG-014 Visual Audit — picker-as-dialog

**Branch:** `feature/files-upgrade-move-picker-as-dialog`
**Audit date:** 2026-05-15
**Auditor:** designer (Phase 6, read-only)
**Reference frame:** Figma `2019:13338` (FolderPicker, Move mode), Default sub-frame `2019:13264`
**Reference doc:** `docs/design-cache/ds-folder-tree.md` Consumer 1 (lines 163–198)

## Verdict

**PASS — no fix-loop required.**

The two new UPG-014 goldens render the `FoldioFolderPickerCard` DS atom unchanged from the underlying DS contract that was already audited and frozen in Phase B2 / DSM-003. Both goldens differ from the pre-existing `FoldioFolderPickerDialogMoveDefaultDarkPreview` only in (a) title copy variant (`Move "Q1_Report.pdf"` and `Move 3 items` vs. the DS preview's stock single-item title), and (b) the explicit `primaryEnabledOverride = true` argument that exercises the consumer-controlled CTA gating introduced for UPG-014.

No chrome / typography / spacing / colour drift introduced.

## Goldens audited

| # | Golden | Mode params | State | primaryEnabledOverride |
|---|---|---|---|---|
| 1 | `Upg014SingleMovePickerDialogDarkPreview` | `Move(itemCount=1, singleItemName="Q1_Report.pdf")` | `Default`, `Nested(Root > Work)`, 2 entries | `true` (consumer is at a non-root drill level) |
| 2 | `Upg014BatchMovePickerDialogDarkPreview` | `Move(itemCount=3)` | `Default`, `Nested(Root > Work)`, 2 entries | `true` (batch picker enables root + drill) |

Source: `androidApp/src/screenshotTest/kotlin/com/plcoding/foldio/screenshots/FileManagementScreenshots.kt:336–366` (single) and `:1059–1090` (batch).

## Deletions confirmed

The three legacy goldens called out in the dispatch are gone from `androidApp/src/screenshotTestDebug/reference/.../FileManagementScreenshotsKt/`:

- `Upg013BatchMovePickerPluralDarkPreview*.png` — verified absent
- old full-screen `MovePicker*` goldens — verified absent (only the dialog-variant remains)

## Per-spec verification

Verified against the team-lead's checklist + the DS atom source-of-truth (`FoldioFolderPickerDialog.kt`) + `ds-folder-tree.md` Consumer 1.

| Item | Spec | Golden 1 (Single) | Golden 2 (Batch) | Verdict |
|---|---|---|---|---|
| Card background | `#222228` (surfaceContainerHighest in dark scheme) | matches | matches | PASS |
| Card corner radius | `20dp` (`OuterCardCornerRadius`) | matches | matches | PASS |
| Card padding | `20dp` (`OuterCardPadding`) | matches | matches | PASS |
| Card width | `340dp` (`OuterCardWidth`) | matches | matches | PASS |
| Title typography | 18sp Inter SemiBold, `#F0F0F7` (`onSurface`) | matches | matches | PASS |
| Title copy (single) | `Move "Q1_Report.pdf"` per `PickerTitle` branch when `itemCount==1 && singleItemName != null` | matches | n/a | PASS |
| Title copy (batch) | `Move 3 items` per `PickerTitle` default branch | n/a | matches | PASS |
| Subtitle | `Choose a destination folder`, 13sp Inter Regular, `#8F8F99` (`onSurfaceVariant`) | matches | matches | PASS |
| Inner tree drawer width | `280dp` (per `FoldioFolderTreeDrawer` DS contract) | matches | matches | PASS |
| Tree drawer fill | `#1A1A1F` recessed surface (surfaceContainer) | matches | matches | PASS |
| Breadcrumb | `Root > Work` with `Work` in primary blue, gray separator | matches | matches | PASS |
| Create-folder icon-tile | Blue tile, primary `#4F8CF7`, right-aligned in tree-drawer header | matches | matches | PASS |
| Folder rows | Folder icon (`#F0F0F7`) + name (SemiBold) + trailing chevron right | matches | matches | PASS |
| Ghost Cancel button | `120dp` × `40dp`, `12dp` corner, transparent, label `#F0F0F7` SemiBold 15 | matches | matches | PASS |
| Primary Move button | `140dp` × `40dp`, `12dp` corner, fill `#4F8EF7` (primary), label white SemiBold 15 | matches (enabled, no alpha dim) | matches (enabled, no alpha dim) | PASS |
| Action row alignment | Right-aligned, `10dp` gap | matches | matches | PASS |

## Design-cache deviation — intentionally accepted

**"Create folder here" inline pill (`Section 4` of `ds-folder-tree.md` Consumer 1):** the original Figma frame ships a footer row with primary-text "Create folder here" + JetBrains Mono path hint `in /Work/Projects`. Neither UPG-014 golden contains this row.

**This is not a UPG-014 regression.** The DS atom intentionally retired the footer pill during Phase B2 — see `FoldioFolderPickerDialog.kt:131–135`:

> "Folder creation is offered through the FoldioFolderTreeDrawer's own header icon-button (Default / Loading / Invalid states) and through the Read/Empty action-row 'Create folder' button — both wired to onCreateFolder. There is no separate footer link; the inner affordance is the single canonical entry point."

The header icon-tile (visible in both goldens) is the canonical create-folder entry point. The deviation is already accepted at the DS layer and inherited by every picker consumer; it does not regress for UPG-014 specifically.

**Recommended follow-up (not blocking):** update `docs/design-cache/ds-folder-tree.md` Consumer 1 §4 to reflect that the footer pill was consolidated into the tree-drawer header icon-button. Owner: designer (next time the cache is refreshed against a Figma re-fetch).

## `primaryEnabledOverride` visual contract

The team-lead asked for visual verification of the override path — specifically that at root level the Move CTA appears disabled (alpha 0.38).

- **Wiring verified at source** — `MovePickerDialogHost.kt:94` sets `primaryEnabled = state.currentParent != null && !state.isConfirming`. At root, `currentParent == null` → override is `false` → `FoldioFolderPickerDialog` applies `alpha = DisabledCtaAlpha = 0.38f` (`FoldioFolderPickerDialog.kt:483, 513`).
- **Disabled visual already pinned** by an existing DS-layer golden: `FoldioFolderPickerDialogMoveInvalidDarkPreview` (`DesignSystemScreenshotsPart3.kt:256`) renders the Move button at alpha 0.38 with the same geometry. Verified visually — the Move label reads with ~38% opacity over the primary-blue fill.
- The UPG-014 single/batch goldens deliberately exercise the **enabled** (`primaryEnabledOverride=true`) path. The disabled path is structurally identical and already pinned by the DS Invalid golden — no separate UPG-014 disabled golden is required.

**Recommendation (nice-to-have, not blocking):** add a third `Upg014SingleMovePickerDialogRootDisabledDarkPreview` golden that renders the at-root state (`FolderTreeHeader.Root` + `primaryEnabledOverride = false`). This would explicitly pin the consumer-level wiring (host → DS atom) for the disabled case, beyond the DS-level Invalid-banner pinning. **Owner if accepted: presentation-dev. Severity: MINOR (additive coverage).**

## drift-report.json

Not generated — the audit is structural-by-inspection against a frozen DS contract, and no pixel deltas vs. the DS-level `FoldioFolderPickerDialogMoveDefaultDarkPreview` golden warrant a pairwise pixel diff. The new goldens reuse the DS atom verbatim. Fresh Figma MCP `get_screenshot` could not be issued from this session (Figma MCP tools not exposed); the audit relies on the previously-captured Figma reference documented in `ds-folder-tree.md` lines 11–17 and the source-of-truth `FoldioFolderPickerDialog.kt` implementation that was audited and frozen during DSM-003 (2026-05-07).

If a re-fetch is desired before merge, a follow-up `Phase 6` pass can run `mcp__figma__get_screenshot` against `2019:13338` / `2019:13264` and confirm the contract has not shifted since 2026-05-07. No such shift is suspected — the DS layer has been stable since DSM-003 and the picker contract is mirrored in `ds-folder-tree.md`.

## Outcome

- **Verdict:** PASS
- **Fix-loop needed:** NO
- **Blocking findings:** none
- **Follow-ups (non-blocking):**
  - MINOR: optional disabled-at-root golden for UPG-014 consumer wiring (presentation-dev)
  - DOC: refresh `ds-folder-tree.md` Consumer 1 §4 to reflect footer-pill retirement (designer)
