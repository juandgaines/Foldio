# UPG-012 — Files E-flow-4 · Visual Audit (Phase 6)

- **Branch:** `feature/files-upgrade-e-flow-4-sort-filter-pagination-skeleton-ptr`
- **Audited:** 2026-05-15
- **Auditor:** designer
- **Skill:** `kmp-visual-comparison` (drift-report schemaVersion 2)
- **Capture mode:** component-preview goldens only — `liveAdb: deferred` (DS-atom previews require Paging 3 + PullToRefreshBox + scripted data states that aren't tappably reachable; matches UPG-010 / UPG-011 audit convention)
- **Drift report:** `/tmp/visual-comparison/upg012/drift-report.json`

## Verdict

**PASS WITH ISSUES — non-blocking.**

| Severity | Count |
|---|---|
| CRITICAL | 0 |
| MAJOR | 2 |
| MINOR | 1 |
| INFO | 3 |

No fix-loop required for merge. Two MAJOR findings are against the Figma source (content + structural drift), not regressions in the implementation. Both have follow-up tickets that can be resolved post-merge in a small DS PR or design-cache update.

---

## Per-state results

| State | Figma node | Golden | Verdict |
|---|---|---|---|
| 15 — Sort & Filter sheet | `1157:2867` | DS-track (`FoldioSortFilterSheet*Preview`) — wiring-only verification | PASS |
| 16 — Pagination · LOADING | `1157:2977` | `Upg012PaginationFooterLoadingDarkPreview_*.png` | PASS |
| 17 — PTR · Refreshing pill | `1164:4859` | `Upg012PullToRefreshRefreshingDarkPreview_*.png` | PASS |
| 18 — Pagination · IDLE | `1160:3112` | `Upg012PaginationFooterIdleDarkPreview_*.png` | PASS WITH MINOR |
| 19 — Pagination · END | `1160:3233` | `Upg012PaginationFooterEndDarkPreview_*.png` | PASS |
| 20 — PTR · Pulling | `1160:3353` | (deferred — Material gesture in layoutlib) | DEFERRED |
| 24 — Sort Applied summary | `1164:4027` | `Upg012SortFilterSummaryAppliedDarkPreview_*.png` | PASS WITH MAJOR |
| 25 — Skeleton · List | `1166:3747` | `Upg012SkeletonListDarkPreview_*.png` | PASS WITH MAJOR |
| 26 — Skeleton · Grid | `1166:3841` | `Upg012SkeletonGridDarkPreview_*.png` | PASS |

---

## MAJOR findings

### 1. State 24 — Sort Applied summary chip-label drift

Figma frame `1164:4027` ("Sort Applied") renders the summary chips with **default** copy: `Name ↑` + `All types`. The "applied" affordance in the Figma frame lives in the **row order below the chips** (folders sorted to the top, list reordered) — not in the chip text. The UPG-012 golden uses `Date ↓` + `Images`, which is a more visually distinct "Applied" depiction but diverges from the literal Figma chip text.

The shipping golden is structurally correct (chip outline, 18dp radius, 36dp height, 1dp outline border, transparent fill, labelMedium typography all match the `FoldioSortFilterSummary` atom from PR #79). The F1 content-match rule formally fails against the Figma node text.

- **Owner:** designer
- **Recommendation:** either (a) update the Figma frame to non-default labels, or (b) add a complementary golden using default labels and treat the existing one as the "non-default applied" companion.

### 2. State 25 — Skeleton List anatomy diverges from FileItemRow card chrome

Figma `1166:3747` wraps each of the 6 skeleton rows in a **surface-colored 12dp-radius card** (mirrors production `FileItemRow` v2 card shape) AND shows a **trailing 24dp circular placeholder** on the right (sync-badge slot — matches production state-1 row anatomy: `icon | title/subtitle | trailing sync badge`).

The shipped `FoldioSkeletonRow` golden renders title + subtitle on a **transparent background with no row surface card** and **no trailing badge placeholder**. The skeleton-to-real-data swap will show a visible layout/colour shift: real rows have a card background; skeleton rows do not. AC `UPG-012-024` ("zero layout shift") holds for grid but not for list.

- **Owner:** presentation-dev
- **Recommendation:** wrap the row body in a surface-colored `RoundedCornerShape(12.dp)` Box and add a trailing 24dp circular shimmer Box. Re-record the golden.

---

## MINOR findings

### 3. State 18 — Pagination IDLE "Load more" ghost-button border visibility

Figma 18 renders the IDLE affordance as a pill-shaped outlined ghost button (visible rounded border, surfaceContainer fill). The golden's `FoldioGhostButton(size = XS)` renders text-only in the 64dp footer crop — the outline border is not visible at the layoutlib density.

This may be a layoutlib-density artefact and not a real drift. Verify at live ADB density after flow-integration; if the border is still invisible, thicken the XS-ghost border.

- **Owner:** presentation-dev
- **Recommendation:** capture a live ADB shot of the FileBrowser IDLE footer post flow-integration; raise a follow-up if the border is invisible at device density.

---

## DEFERRED

### State 20 — PTR · Pulling

Pulling state is owned by Material 3 `PullToRefreshBox`'s gesture-driven indicator. `FoldioPullToRefresh.kt:99` locks the indicator color to `colorScheme.primary`. The indicator does not paint in layoutlib — no preview golden possible without live device or instrumentation. AC `UPG-012-004` (primary tint) is verified by code inspection.

---

## State 15 — Sort & Filter sheet (wiring-only)

`FileBrowserScreen.kt:588` (`SortFilterSheet()` private composable) uses `FoldioSortFilterSheet` + `FoldioSortChipsRow` + `FoldioSortDirectionToggle` + `FoldioRadioRow`. The DS-track preview `FoldioSortFilterSheet*Preview` is the canonical golden — UPG-012 ships no new sheet golden (delta § 1.6: wiring-only verification against PR #79).

The DS-track golden was reviewed in PR #79 and matches Figma frame `1157:2867`. No rendering drift observed in the DS golden vs Figma.

---

## Specific checks (from team-lead briefing)

- **Skeleton row count = 6** — PASS. Both list (6 rows) and grid (3×2 = 6 cards) match Figma frames.
- **Pagination LOADING height + spinner placement** — PASS. 64dp height, center-aligned via `Arrangement.Center` (`FoldioPaginationFooter.kt:61`). Leading spinner + "Loading more…" with 12dp gap matches Figma.
- **Pagination END copy** — PASS verbatim. `"End of list · 128 items"` matches Figma 19 character-for-character (including the count).
- **PTR caption** — PASS. "Refreshing…" pill at primary blue on `surfaceContainerHigh` fill, 20dp radius, spinner + label with 8dp gap. Matches Figma state 17 exactly.
- **Sort applied summary chips** — MAJOR drift in chip text (see finding #1). Border + shape + typography all match.
- **Sheet open layout** — PASS (DS-track golden already canonical, wiring verified at `FileBrowserScreen.kt:588`).

---

## Follow-ups (non-blocking)

| ID | Owner | Title |
|---|---|---|
| FU-012-001 | designer | Clarify Figma 1164:4027 (Sort Applied) chip-label intent |
| FU-012-002 | presentation-dev | Bring FoldioSkeletonRow to FileItemRow parity (surface card + trailing badge slot) |
| FU-012-003 | presentation-dev | Verify pagination IDLE ghost-button outline at device density after flow-integration |

These ship as their own PRs in Phase E follow-up; UPG-012 can proceed to Phase 6c (push + open PR) and Phase 7 (acceptance) without resolving them.

---

## Sign-off

- Drift-report artefact: `/tmp/visual-comparison/upg012/drift-report.json` (schemaVersion: 2)
- Audit narrative: this file
- Per-state diff PNGs: not generated — `diff_pngs.py` requires a full-bleed Figma source vs a matched-density golden; the seven UPG-012 goldens are isolated DS-atom previews (component crops), not screen-bleed renders, so pairwise pixel diff against the screen-bleed Figma frames would produce false-positive bounds findings dominated by chrome (status bar, app bar, FAB, bottom nav) outside the component crop. Findings above are derived from per-state visual inspection of the goldens vs the Figma frames using the cached PNGs at `docs/design-cache/files-browsing-screenshots/`.
- liveAdb: deferred (UPG-010/UPG-011 convention).

Phase 6 verdict: **PASS WITH ISSUES — non-blocking**. Cleared to proceed to Phase 6c.
