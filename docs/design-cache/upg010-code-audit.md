# UPG-010 Visual Audit — Files E-flow-1

**Branch:** `feature/files-upgrade-e-flow-1-drag-multiselect-delete`
**HEAD:** `7a33936`
**Auditor:** designer agent
**Date:** 2026-05-14
**Drift report:** `/tmp/visual-comparison/upg010/drift-report.json` (schemaVersion: 2)
**Method:** multimodal-fallback (Phase 4b of `kmp-visual-comparison` — designer agent has no Bash; pixel-diff was performed by direct visual inspection of Figma references vs Compose goldens)

## Verdict at a glance

**Overall: PASS WITH ISSUES — fix-loop required for state 39 (multi-delete dialog).**

| State | Figma node | Golden | Severity | Fix-loop? |
|---|---|---|---|---|
| 4 — Multi-select (list row) | `1139:1954` | `Upg010ListSelectionModeDarkPreview` | MINOR | No |
| 21 — Grid · Selection mode | `1160:3452` | `Upg010GridSelectionModeDarkPreview` | MINOR | No |
| 35 — Drag overlay (single) | `1167:4549` | `Upg010DragOverlaySingleDarkPreview` | OK | No |
| 39 — Multi-delete dialog | `1173:4818` | `Upg010MultiDeleteDialogDarkPreview` | **MAJOR** | **Yes** |
| 31 — Delete success snackbar | `1166:4289` | `Upg010DeleteSuccessSnackbarDarkPreview` | MINOR | No |

Live ADB capture: **deferred for all 5 states** per `feedback_visual_loop_three_way_gate` `liveAdb: deferred` convention. All 5 goldens are DS-component content-template previews (row pair, single card, overlay chip, dialog, snackbar) with no direct app entry point on this branch — the goldens deliberately crop to the atom under audit, not the full FileBrowserScreen surface. Live capture will fire automatically once the upcoming flow-integration PRs wire these atoms into reachable screen states.

Structural diff (`diff_trees.py`) was NOT run because none of the 5 goldens depicts a full screen with the typical chrome (app bar, content list, bottom nav). Per Phase 4 F2 limitation note, this audit is **visual-only** and any positional/spacing drift between elements with same-color backgrounds may be undetectable. Recommend a follow-up full-screen audit once `FileBrowserScreen` post-merge goldens are recorded.

---

## CRITICAL findings

_None._

---

## MAJOR findings

### M1 — Multi-delete dialog Cancel button border style (state 39)

**Figma node:** `1173:4818`
**Golden:** `Upg010MultiDeleteDialogDarkPreview`

The golden renders the Cancel button with a **blue 1-dp border outline** while Figma renders it as a **text-only ghost button** (no border, no fill, just blue label text). This is a DS-component drift on `FoldioDialog` secondary-action treatment for `Kind=Destructive`.

**Recommendation:** Verify against DS Figma node `813:158` (DS components canonical source). If DS canon is text-only ghost, fix the `FoldioDialog` Kind=Destructive variant to drop the border on Cancel. If DS canon already moved to bordered outline, update the Figma files-browsing state 39 mock — but that is not this PR's scope.

**Owner:** presentation-dev (FoldioDialog lives in `core/designsystem`); confirmation needed from designer that DS canon ≠ bordered.

### M2 — Multi-delete dialog body copy (state 39)

**Figma node:** `1173:4818`

Figma body reads `"These 3 files will be permanently deleted and cannot be recovered."` Golden body reads `"This action cannot be undone."`

Two divergences:

- **"items" vs "files":** UPG-010-011 spec wording uses `"N items"`; Figma uses `"files"`. Spec wins (rule of order: when spec text and Figma text disagree, spec is authoritative — `feedback_figma_over_kdoc` codifies the inverse for design intent, but copy is the spec's call). Golden is correct here.
- **"This action cannot be undone." vs Figma's more contextual line:** UPG-010-012 only requires "count-only body, no item enumeration" — both versions satisfy that, so spec is silent on the exact body string. Figma's wording is more user-friendly (explains both the permanence and the irreversibility); the golden's "This action cannot be undone." is more concise.

**Recommendation:** Soft MAJOR — product call. If you want to match Figma's tone, update the dialog body string to `"These N items will be permanently deleted and cannot be recovered."` (and keep "items" plural per spec). Otherwise the golden is spec-compliant.

**Owner:** presentation-dev + product sign-off.

---

## MINOR findings

### m1 — Multi-select list row sync-badge presence (state 4)

**Figma node:** `1139:1954`

Figma state 4 shows the sync-badge column (green check) on the right edge of selected and unselected rows alike — selection mode does not suppress the sync badge. The golden omits the sync-badge column entirely.

**Recommendation:** Confirm `FoldioFileItemRow` Selection axis: should sync-badge persist in selection mode? If yes, the `@PreviewTest` body needs `syncState` params on each row so the golden re-renders with badges. If no, document the suppression as an intentional DS axis interaction.

**Owner:** presentation-dev (preview body update) + designer (DS axis confirmation).

### m2 — Multi-select list row unchecked-checkbox shape (state 4)

Figma renders unchecked rows in selection mode with a **hollow circle**. Golden renders them with a **hollow square** (Material 3 default checkbox shape).

**Recommendation:** Confirm with DS canon. If Material 3 default square is intentional (most common Compose choice), update Figma. If Figma's circle is the design intent, fix the DS atom.

### m3 — Grid card sync-badge in Selection axis (state 21)

Same question as m1 but for `FoldioGridCard`: Figma state 21 shows green sync-check at top-right alongside the blue selection checkbox at top-left. Golden has only the selection checkbox.

### m4 — Snackbar leading-icon background (state 31)

Figma Kind=Move snackbar (used here as proxy for post-delete since the post-delete frame isn't drawn — see "Provenance issue" below) shows the leading green-check icon inside a small green-tinted circle. Golden renders the green check as a bare glyph at left edge.

**Recommendation:** Verify against `FoldioSnackbar` DS canon (PR #85). If the circle background is canonical for Kind=Success, update the golden.

---

## Provenance issues (not findings — design-cache hygiene)

### P1 — State 31 Figma reference points to a Kind=Move frame, not post-delete

`docs/design-cache/files-browsing.md` state 31 entry maps `Upg010DeleteSuccessSnackbarDarkPreview` to Figma node `1166:4289` ("Flow · Undo snackbar"). That frame shows a **Kind=Move** snackbar ("Moved to Design Assets"), not the Kind=Success post-delete state the golden renders.

This is **not** a drift in the implementation: per GAP-010-002 (RESOLVED 2026-05-14), Undo-delete was dropped from E-flow-1, and UPG-010-015 + UPG-010-042 explicitly require `Kind=Success` post-delete with copy `"N items deleted"` and **no action slot** — which is exactly what the golden renders.

The Figma frame at `1166:4289` was repurposed in the design cache as the closest available reference for the post-delete success state because no dedicated Kind=Success post-delete frame exists in Figma yet.

**Recommendation:** Designer to draw a new Figma frame for Kind=Success post-delete snackbar (no action slot, copy `"N items deleted"`, leading green check) and update `docs/design-cache/files-browsing.md` state 31 to point at it. This is a designer follow-up, not a fix-loop trigger for this PR.

---

## What this audit could NOT verify

Per Phase 4 F2 (`feedback_visual_loop_three_way_gate`), pixel diff alone cannot catch:

- Positional drift between elements whose displaced regions share the same background color (e.g., row gap changes within an empty container).
- Spacing inside the dialog (8dp vs 12dp padding looks identical at this zoom).
- Bottom-bar / status-bar safe-insets (the goldens crop them).

These will be re-caught when:
- Flow-integration PRs land a reachable `FileBrowserScreen` state with selection mode active, and a full-screen ADB capture can be paired with a full-screen Figma frame.
- The structural diff (`diff_trees.py`) becomes runnable from full-screen captures.

For now, this audit is **REDUCED CONFIDENCE** on layout drift and **HIGH CONFIDENCE** on atom-level rendering, copy, and DS-axis composition.

---

## Recommendation to team-lead

**Verdict:** PASS WITH ISSUES.

**Fix-loop scope (single MAJOR):**
- M1 — Cancel button border on multi-delete dialog. Block on designer confirmation against DS Figma node `813:158`; if ghost-text is DS canon, fix `FoldioDialog` Kind=Destructive variant before merge.

**Soft MAJOR (M2 — body copy) and all MINORs:** can be addressed in a follow-up PR alongside the design-cache provenance updates and DS Selection-axis sync-badge clarification. None of them blocks E-flow-1 functionally.

**Deferred to follow-up:**
1. Designer adds Kind=Success post-delete Figma frame; update design cache state 31 mapping.
2. Designer confirms sync-badge in Selection axis for both `FoldioFileItemRow` and `FoldioGridCard`.
3. Designer confirms unchecked-checkbox shape (circle vs square) in DS canon.
4. Full-screen ADB-paired audit once `FileBrowserScreen` flow-integration PRs land.

## Artifacts

- `/tmp/visual-comparison/upg010/drift-report.json` (schemaVersion: 2)
- `/tmp/visual-comparison/upg010/README.md`
- This audit md: `docs/design-cache/upg010-code-audit.md`

No diff-PNG montages were generated (designer has no Bash; `diff_pngs.py` cannot be invoked). Per SKILL.md Phase 4b, multimodal findings were appended as `dimension: "visual"` entries to `drift-report.json` and the audit md narrates them by severity.
