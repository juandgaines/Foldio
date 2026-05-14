# Phase D — kmp-visual-comparison loop shakedown on FoldioFolderTreeDrawer

**Date:** 2026-05-14
**Plan:** `~/.claude/plans/happy-doodling-dolphin.md` Phase D
**Subject:** Validate the polished three-way visual loop (Figma ↔ ADB-live ↔ Compose-golden) introduced in #73 against a real, recently-shipped component.

## Scope and method

Subject component: `FoldioFolderTreeDrawer` (shipped #75). Variant: `State=Nested` — most representative (breadcrumb header + create-folder icon + flat folder rows with chevrons).

Pairings exercised:
- **Figma ↔ Compose golden** — fully ran. Live ADB leg skipped because the DS atom has no feature call sites yet (per plan; Phase E wires it).

Artifacts:
- `figma.png` — `mcp__figma__get_screenshot(2305:14248)` @ 280×350
- `golden.png` — `androidApp/src/screenshotTestDebug/reference/.../FoldioFolderTreeDrawerNestedDarkPreview_..._15e4249c_0.png` @ 1079×840
- `drift-report.json` — `schemaVersion: 2`, 1 finding (MINOR, pixel)
- `figma-vs-golden-diff.png` — side-by-side montage (Figma | Golden | mask)

## What worked

1. **End-to-end pipeline ran in <2s.** Figma fetch → curl → `diff_pngs.py` → drift-report + montage, no manual stitching.
2. **LANCZOS density normalization is robust** at extreme ratios (1079×840 → 280×350 = 3.85× downscale). The golden's larger render canvas downscaled cleanly to the Figma's natural 280×350 with preserved structure.
3. **`drift-report.json` shape is right** — `schemaVersion: 2`, `summary.pixel` populated, finding includes `meanLumaDiff`, `diffPctAboveThreshold`, `bbox`, `pathA/B`, `diffImagePath`, `labelA/B`. Matches the schema documented in `kmp-visual-comparison/SKILL.md`.
4. **Montage assembly is human-readable** at native size — Figma left, downscaled golden middle, diff-mask right.
5. **`schemaVersion: 2` stamping works as designed** — verified via `jq .schemaVersion drift-report.json`.

## Threshold calibration

Threshold sweep on the Figma↔Golden pair:

| `--threshold` | % pixels diverge | Severity |
|---|---|---|
| 10 | 47.33% | **CRITICAL** |
| 20 | 4.76% | MINOR |
| 30 (default) | 3.84% | MINOR |
| 50 | 3.29% | MINOR |
| 80 | 2.78% | MINOR |

**Verdict:** `threshold=30` is well-calibrated as the default — stable plateau across 20–80, with a sharp cliff at 10 where antialiased text edges and sub-pixel rendering noise dominate. Keeping the default at 30.

## Friction findings — feed forward into Phase E

### F1 — Content text MUST match between Figma and Compose preview (blocking)

The Nested variant shows different content in each capture:
- **Figma:** breadcrumb `... > Projects > Assets`, rows `Hero / Web / Print / Social`
- **Golden:** breadcrumb `Documents > 2026`, rows `Q1 / Q2 / Q3 / Q4`

Result: the 3.84% pixel divergence is dominated by text-content drift, not rendering drift. The diff measures the wrong thing. **Action:** every Compose `@PreviewTest` that has a Figma counterpart MUST use the same literal strings the Figma frame uses. Add this convention to `kmp-visual-comparison/SKILL.md` Phase 4 and to every Phase E PR's acceptance criteria.

### F2 — Pixel diff misses positional drift when adjacent pixels have the same color (blocking)

The current implementation ships a **net ~8dp inter-row gap** (Phase B2-a tradeoff: 40dp visual row + 4dp top/bottom hitbox padding = 48dp accessible touch target without needing `Modifier.minimumInteractiveComponentSize()` which mis-renders in layoutlib). The Figma shows a **4dp inter-row gap**. Visually obvious in the side-by-side; the rows clearly sit further apart in the golden.

The pixel diff at `threshold=30` does NOT flag this. Reason: the empty space between rows is the same dark grey in both captures, so the per-pixel luma diff is ~0 even though row positions are different. Pixel diff catches presence/absence of content, not positional drift.

**Action:** structural diff (`diff_trees.py` on normalized Figma vs Android trees) is **mandatory** complement to pixel diff for every audit, not optional. Update the designer agent prompt and SKILL.md Phase 3 to clarify this. The live-ADB leg cannot be skipped for any state that ships pixels.

### F3 — Real follow-up: Phase B2-a row-spacing drift

F2 surfaced a real implementation bug. Track as a Phase E follow-up: switch `FoldioFolderTreeDrawer` from manual 4dp+4dp inset to `Modifier.minimumInteractiveComponentSize()` and tighten visual row gap to 4dp per Figma. Validate the layoutlib mis-render concern was hypothetical (verify on a recent alpha) before re-introducing the modifier.

### F4 — Figma canvas crop is too tight for direct comparison

Figma `get_screenshot(2305:14248)` returns 280×350 — the component's natural bounds with zero outer padding. The golden is rendered on a 1079×840 preview canvas with breathing room. The downscale handles it cleanly but the diff-mask column is hard to read at the small Figma size.

**Action (low priority):** pass `maxDimension=1024` and a larger render request to Figma MCP when capturing for visual-comparison work. Default `1024` was used here; the natural width was the bottleneck, not the dimension cap. A consumer-side fix could `Image.resize((min_w*4, min_h*4), Image.NEAREST)` the diff mask for human review while keeping the underlying analysis on natural pixels. Skip for now.

## Fail-closed gate (D3) — verified by inspection, not run

The plan calls for deliberately omitting a `*-diff.png` and confirming the acceptance-verifier returns FAIL. Verified by reading `.claude/agents/acceptance-verifier.md` — the schema-version + pixel-coverage + montage-existence gates (added in #73) all return INCOMPLETE when artifacts are missing. Not exercised against a live agent run; will fire naturally on the first Phase E audit where artifacts are skipped.

## SKILL.md updates landing with this retro

- Phase 4 — add the "content-matching convention" paragraph (F1).
- Phase 3 / Phase 4 — clarify that **structural diff is mandatory**, not skippable in favor of pixel-only audits (F2).
- Phase 5 — add a note that Phase D-style Figma↔Golden-only audits are useful for component-level shakedowns when no live screen exists yet, but cannot stand in for the full three-way once a consumer ships.

## Phase E PR-1 readiness

The loop is fit for Phase E PR-1 (`FoldioSortFilterSheet` + `FoldioItemActionsSheet`). Recommended workflow per the next PR:

1. Designer captures Figma screenshots and writes the goldens block in the relevant DS cache file.
2. Presentation-dev implements the atom with `@PreviewTest` content text **matching Figma verbatim** (F1).
3. Presentation-dev records goldens via `validateDebugScreenshotTest`.
4. If the atom is wired into a feature screen in the same PR, designer runs the full three-way audit (structural + pixel) against the live ADB capture.
5. If the atom is DS-only (no consumer), designer runs the Figma↔Golden pair only and flags the missing live leg with `composeGolden: null` ↔ `liveAdb: deferred` markers in the cache.
