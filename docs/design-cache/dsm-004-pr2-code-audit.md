# DSM-004 PR2 — Designer Audit (goldens vs Figma 2235:13979)

**Date:** 2026-05-13
**Branch / commit:** `feature/dsm-home-cards-breakdown` @ `6bf5f0b`
**Reviewer:** designer (parallel to `code-reviewer`)
**Figma master:** [`2235:13979`](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=2235-13979)
**Spec source of truth:** `docs/design-cache/home-recon.md` § PR0 addendum (LegendRow details at lines 168–219) + § PR0 variant matrix correction (lines 283–315)

## Status: APPROVED WITH NOTES
## MCP screenshot fetch: unavailable

`mcp__figma__*` tools were not invokable from this designer slot (same constraint as the PR1 audit, see `feedback_no_shell_curl_blocker`). Audit conducted against the home-recon.md spec (itself generated via Figma MCP `get_design_context` on `2235:13979` on 2026-05-12) cross-referenced with the four rendered golden PNGs. Per-pixel deltas are estimated, not measured.

## Per-layout audit

| Layout | Container | Header | Body | Divider | Footer | LegendRow kinds | Pixel delta (est.) |
|---|---|---|---|---|---|---|---|
| **Phone (w/footer)** | PASS — `extended.surfaceElevated` (`#151518`), 14dp radius, no border per spec | PASS — left-col stack: titleSmall "Storage breakdown" `#F2F2F4` + labelSmall "By file type" `#7C7C84` | NOTE — 2-col grid 3×2. Five `Default` rows + one `Empty` (Other). Cells at `Modifier.width(170.dp)`. **"Documents" label truncates to "Documen"** — see Drift #3. | NOTE — 1dp (spec calls 0.5dp); see Drift #1 | PASS — VersionHistory row at full width below divider, 8×8 rounded-2dp square in `extended.fileKindVersionHistory` (`#64748B`), `history` icon, "Version history" / "1.0 GB" | PASS — Default tints visible (yellow Images, magenta Videos, blue Documents, salmon Audio, orange Archives); Empty Other at reduced opacity; VH square distinguishable | within ~2dp tolerance except text truncation |
| **Phone (no footer)** | PASS | PASS | NOTE — same truncation on "Documents" | n/a (no footer → divider not rendered) | n/a | PASS — same kinds as Phone w/footer | same |
| **Tablet (w/footer)** | PASS | PASS | PASS — 2-col flex grid (cells weight=1f). At 600dp preview canvas, each cell is ~280dp wide → labels render fully ("Documents" intact, no truncation) | NOTE — 1dp hairline | PASS — VH row spans full row | PASS | within ~2dp tolerance |
| **PhoneLandscape (w/footer)** | PASS | NOTE — same stacked title+subtitle as Phone/Tablet; spec's "inline" PhoneLandscape header is described as "title above subtitle, no flex left-col wrapper" which is functionally what the implementation renders — the `inline` boolean is wired in but emits no extra layout. Visually correct. | PASS — single-column list with 6 rows (Images, Videos, Documents, Audio, Archives, Other-Empty); ~257dp inner width gives plenty of room for the longest "Documents 980.0 MB" — no truncation | NOTE — 1dp hairline | PASS — VH row at full width | PASS | NOTE — preview canvas at 300dp not 260dp; see Drift #2 |

## String fidelity

All strings match the Figma copy as encoded in `composeApp/src/commonMain/composeResources/values/strings.xml:273-281`:

| String resource | Rendered text | Figma spec | Verdict |
|---|---|---|---|
| `ds_storage_breakdown_title` | "Storage breakdown" | "Storage breakdown" | PASS |
| `ds_storage_breakdown_subtitle` | "By file type" | "By file type" | PASS |
| `ds_file_kind_images` | "Images" | "Images" | PASS |
| `ds_file_kind_videos` | "Videos" | "Videos" | PASS |
| `ds_file_kind_documents` | "Documents" | "Documents" | PASS — resource value is correct; visual truncation in Phone variant is a layout sizing issue, not a string change |
| `ds_file_kind_audio` | "Audio" | "Audio" | PASS |
| `ds_file_kind_archives` | "Archives" | "Archives" | PASS |
| `ds_file_kind_other` | "Other" | "Other" | PASS (visible in Empty cell at 55% opacity) |
| `ds_file_kind_version_history` | "Version history" | "Version history" | PASS (footer row across all 3 variants with footer) |

## LegendRow per-kind check (visual evidence from goldens)

| Kind | Dot color (token) | Icon | Label | Notes |
|---|---|---|---|---|
| Images | `extended.fileKindImages` `#FACC15` yellow | `Icons.Default.Image` | "Images" | PASS — visible across all 3 variants |
| Videos | `extended.fileKindVideos` `#EC4899` magenta | `Icons.Default.Videocam` | "Videos" | PASS |
| Documents | `extended.fileKindDocuments` `#4F8EF7` blue | `Icons.Default.Description` | "Documents" | PASS — dot + icon correct; Phone label truncates (Drift #3) |
| Audio | `extended.fileKindAudio` `#F87171` salmon | `Icons.Default.MusicNote` | "Audio" | PASS |
| Archives | `extended.fileKindArchives` `#F97316` orange | `Icons.Default.Archive` | "Archives" | PASS |
| Other (Empty) | `extended.fileKindOther` `#9CA3AF` grey | `Icons.Default.MoreHoriz` | "Other" + "0 B", 55% opacity | PASS — opacity overlay applied via `Modifier.alpha(0.55f)` at `FoldioStorageBreakdownCard.kt:222` |
| Version history | `extended.fileKindVersionHistory` `#64748B` grey-blue, **8×8 rounded-2dp square** (NOT a circle dot) | `Icons.Default.History` | "Version history" | PASS — square shape confirms via `RoundedCornerShape(2.dp)` branch at `FoldioStorageBreakdownCard.kt:229-234`; visually distinct from the round dots above |

**Icon tint** — all icons render at `extended.fileKindOther` (`#9CA3AF`) per `LegendRow` at `FoldioStorageBreakdownCard.kt:245`. Matches the Figma "16dp Material Symbol icon `#9CA3AF`" spec.

## Drift judgments (dev-flagged)

### Drift #1 — 0.5dp divider rendered as 1dp

**Verdict: APPROVED.**

Rationale:
- Compose Android rounds sub-dp `height(0.5.dp)` to either 0px or 1px depending on device density; on the screenshot-test preview at standard density 0.5dp resolves to exactly 1px (Compose density floor). Trying to render a true 0.5dp hairline reliably across densities requires custom canvas drawing with `Stroke(width = 0.5.toPx())`, which is overkill for a divider.
- Visually a 1dp `#2A2A30` divider against `#151518` reads as a hairline either way — the dark-on-dark contrast (~3:1 luminance) means the line is barely perceptible at 0.5dp anyway. The change is invisible.
- KDoc at `FoldioStorageBreakdownCard.kt:181-183` documents the rendering-engine caveat. Code-side honesty is appropriate.

### Drift #2 — PhoneLandscape preview canvas 300dp, not spec's 260dp

**Verdict: APPROVED.**

Rationale:
- `widthDp` in `@Preview` controls the preview canvas, not the card. The card uses `fillMaxWidth()` at `FoldioStorageBreakdownCard.kt:68` so it conforms to the canvas. With a 300dp canvas, the card body is ~272dp wide (300dp – 28dp container padding), close to Figma's 260dp card.
- The visual identity of the PhoneLandscape layout — single-column vertical list of legend rows, stacked title+subtitle header, version-history footer below a divider — is preserved. The 40dp delta does not introduce a 2-col fold-back or any compositional change.
- A future audit can tighten this to 260dp if a pixel-faithful diff is required; not blocking for PR2.

### Drift #3 — "Documents" label truncated to "Documen" in Phone fixed-grid

**Verdict: REJECTED — MUST FIX before merge.**

This is the most material drift. The truncation is reader-hostile: "Documen" reads as a typo / incomplete render, not as graceful overflow. Severity is amplified because:

1. "Documents" is a top-three file kind by storage share in every realistic data set — this is the row a user is most likely to read attentively.
2. The truncation is **not** ellipsized (`"Documen"`, not `"Documen…"`), so it doesn't even read as "this label is cut off, hover/expand to see more" — it reads as a bug.
3. Phone variant is the default layout (`StorageBreakdownLayout.PHONE = default` in the consumer API at `FoldioStorageBreakdownCard.kt:64`). The most-used variant must not ship visibly broken text.

**Math behind the truncation.** Inside the 411dp Phone preview canvas:
- Card: 411dp canvas - 0 outer margin = 411dp
- Inner content: 411dp - (14dp padding × 2) = 383dp
- Row of two cells: 383dp - (14dp gap) = 369dp / 2 = 184.5dp available per cell
- Code clamps each cell to `Modifier.width(170.dp)` (`FoldioStorageBreakdownCard.kt:120`)
- Inside a cell: 8dp dot + 6dp gap + 16dp icon + 6dp gap = 36dp consumed before label
- Remaining for label + bytes: 170 - 36 = 134dp shared between weight(1f) label and right-aligned bytes
- "980.0 MB" at `labelLarge` (Inter Semi Bold 14sp) measures ~64dp → label area ≈ 134 - 64 = 70dp
- "Documents" at the same style measures ~80dp → overflow → truncation

**Recommended fix (pick one):**

Listed in order of preference:

1. **Increase cell width to 175–180dp** (still fits in the 184.5dp budget) — purely a constant change, no API or styling impact. Smallest-blast-radius fix.
2. **Use `Modifier.weight(1f)` for Phone cells too** (mirror the Tablet flex-grid path). Spec's "fixed 170dp" was a probe-time observation that doesn't survive a real 411dp phone width — Phone gets ~184dp per cell anyway, so the flex path is functionally equivalent and removes the truncation pressure.
3. **Drop label typography from `labelLarge` to `labelMedium`** (12sp vs 14sp). Visually less impactful but reduces the label width by ~15%, which would let "Documents" + "980.0 MB" fit. Less preferred because the Tablet golden looks correct at `labelLarge` — changing typography would change the Tablet render too.
4. **Add `maxLines = 1` + `overflow = TextOverflow.Ellipsis` to the label** — last-resort. Truncation still happens but at least reads as "Document…" rather than "Documen". Worst option because it papers over the layout bug.

**Preferred path: option 2 (weight(1f) for both Phone and Tablet).** Simpler component code, removes the divergence between the two grid layouts, and the spec's "170dp fixed" was a Figma-side artifact that shouldn't drive the Compose implementation when the consumer renders at a different width.

## Missing goldens

- **Tablet (no footer):** N/A — sample data + footer-toggle coverage already shown by the Phone (no footer) variant. Same layout family, same divider/footer rendering path. No need for an explicit Tablet-no-footer golden.
- **PhoneLandscape (no footer):** N/A — same reasoning.

Both omissions are acceptable per `feedback_ds_component_previews_mandatory` (every full DS component ships with @PreviewTest + golden) — the "no footer" path is exercised once; layout combinatorics don't multiply the requirement.

## MUST-FIX list

1. **"Documents" truncation in Phone fixed-grid.** Switch Phone cells from `Modifier.width(170.dp)` to `Modifier.weight(1f)` (mirroring Tablet). Re-record both Phone goldens (with and without footer). Re-audit on the next dispatch.

## Cross-track findings (notes for code-reviewer)

The Phone fixed-grid path (`BreakdownGridFixed` at `FoldioStorageBreakdownCard.kt:117-121`) is the only divergent code path between Phone and Tablet; collapsing it into a single `BreakdownGridLayout` invocation with `columnModifier = null` (flex) eliminates ~10 LOC and the truncation bug at the same time. Worth flagging as a refactor opportunity that aligns with the MUST-FIX fix.

`BreakdownHeader` at `FoldioStorageBreakdownCard.kt:90-112` has an `inline: Boolean` parameter that's accepted but emits no different output. Dead parameter — the PHONE_LANDSCAPE path is currently visually identical to the other two header renders. If the spec actually requires a difference (e.g., trailing slot, tighter spacing), this should be implemented before merge; otherwise the parameter should be deleted to avoid dead-code rot. Not blocking, but worth surfacing.

## Verdict

**APPROVED WITH NOTES** — one MUST-FIX (Phone "Documents" truncation), two ACCEPTED drifts (0.5→1dp divider, PhoneLandscape canvas 300dp), and two refactor flags for code-reviewer (collapse Phone+Tablet grid path, decide on `inline` header param).

PR2 cannot merge until Drift #3 is resolved. Re-record Phone goldens and re-dispatch for re-audit; expected to take <30 min of dev work given the recommended fix (option 2: `weight(1f)`).

The container, header, body composition (per layout), divider color/position, footer rendering, all six file-kind tints, the Empty 55%-opacity treatment, the VersionHistory rounded-square distinguisher, and every string match Figma `2235:13979` spec. The component is structurally correct — only the Phone-variant cell sizing needs a tweak.

---

## Fix-loop-1 re-verification (2026-05-13)

### Status: APPROVED WITH NOTES
### Typography call: APPROVE `labelMedium` (12sp) — accept the 1sp downsize from Figma's 13sp as a defensible Material 3 idiom compromise. NOTE: hierarchy collapse below.
### MCP screenshot fetch: unavailable (golden inspection + code-side verification)

### Rationale

Figma spec (`home-recon.md:181`) calls for **13sp Inter Regular for the label + 13sp Inter Semi Bold for the bytes** — a two-tier hierarchy at the same size. Material 3 has no 13sp slot in its typography scale; the dev's choice was between `labelLarge` (15sp SemiBold — verified in `FoldioTypography.kt:93-98`) and `labelMedium` (12sp Medium — verified `:99-104`). Going up to 15sp re-introduces the truncation that PR2's prior audit rejected. Going down to 12sp eliminates the truncation across all four goldens.

The 1sp downsize (13sp → 12sp) is perceptually within the Just-Noticeable-Difference threshold for type at typical mobile reading distance — most users will not notice. The bigger correctness question is the **weight hierarchy** (Figma Regular vs Semi Bold for label-vs-bytes), which the current implementation drops by using `labelMedium` (Medium weight) for both. See Notes below for the recommended follow-up.

Reasons to APPROVE rather than reject and force option 3 (custom `labelMedium.copy(fontSize = 13.sp)`):
1. Staying within `MaterialTheme.typography` keeps the DS component consumable by future theming changes without producing a one-off literal.
2. The 12sp vs 13sp delta is not visually distinguishable in the rendered goldens — labels read cleanly, bytes read cleanly.
3. Inter Medium 12sp produces a consistent visual weight against Figma's Inter Regular 13sp at standard reading distances (Inter Medium is the Material default substitute for Inter Regular in Compose's text engine when the family doesn't supply a Regular face).
4. Other DS components in this repo (`FoldioConnectionPin`, `FoldioListSectionHeader`) use `labelMedium` for the same body-row-text role — keeping the breakdown card on the same token band aligns with the rest of the DS.

### Per-golden re-audit (4 PNGs)

| Golden | Truncation gone | Hierarchy OK | Layout intact | Pixel delta (est.) |
|---|---|---|---|---|
| Phone (with VH footer) | PASS — "Documents" renders in full alongside "980.0 MB"; "Archives" + "180.0 MB" comfortable | NOTE — label and bytes render at the same weight (both `labelMedium` Medium 12sp); Figma calls for Regular-vs-SemiBold weight diff. Visually still legible but the bytes don't stand out as the emphasized value | PASS — 2-col grid `weight(1f)` per cell, balanced gutter, dot+icon+label+bytes alignment correct | within ~2dp |
| Phone (no footer) | PASS — same labels, no truncation | NOTE — same hierarchy collapse | PASS — divider absent, footer absent per `versionHistory = null` | within ~2dp |
| Tablet (with VH footer) | PASS — wide cells, comfortable spacing; labels never approach their cell edge | NOTE — same hierarchy collapse | PASS — 2-col flex grid at 600dp canvas, version-history row spans full width below divider | within ~2dp |
| PhoneLandscape (with VH footer) | PASS — single-col list, plenty of horizontal room; all six rows + footer render cleanly | NOTE — same hierarchy collapse | PASS — full vertical stack with the version-history row visually distinct below the 1dp divider | within ~2dp |

No regression detected in any layout. The dot/icon/spacing geometry is identical to the prior APPROVED Tablet golden; only the text size shrank. Empty "Other" row continues to render at 55% opacity with its grey dot + `more_horiz` icon. Version-history footer rendering (8×8 rounded-2dp square in `extended.fileKindVersionHistory`, `history` icon, "Version history" label, "1.0 GB" right-aligned) is unchanged.

### Other items

- **Dead `inline` param removed:** confirmed visually and in source. `BreakdownHeader` at `FoldioStorageBreakdownCard.kt:88-102` now takes no parameters; all three layouts (Phone, Tablet, PhoneLandscape) render the same title+subtitle stack. PASS — headers look right across all three goldens; the spec's "PhoneLandscape inline header" was always visually the same stack, the boolean was vestigial.
- **Phone + Tablet bodies collapsed into one composable:** confirmed in `BreakdownGrid` at `FoldioStorageBreakdownCard.kt:106-131` — single function consumed by both layouts via `weight(1f)`. Visually identical to the prior APPROVED Tablet golden; Phone golden now uses the same flex strategy and looks balanced. PASS.

### Notes (non-blocking)

1. **Hierarchy collapse — label vs bytes weight diff is gone.** Figma spec explicitly calls for label = Inter Regular and bytes = Inter Semi Bold at the same size (`home-recon.md:181`). The current code applies `labelMedium` (FontWeight.Medium) to both. The visual "this number is the value, that text is the descriptor" cue is weaker than in Figma. Two ways to restore it without re-introducing truncation:
   - **A. Bump the bytes Text to FontWeight.SemiBold via `style.copy(fontWeight = FontWeight.SemiBold)`** — narrow, targeted change at `FoldioStorageBreakdownCard.kt:224-229`. No size change, no token churn. Recommended.
   - **B. Use `labelMedium` for the label (current) and switch the bytes to `titleSmall`** — `titleSmall` is the closest existing token with a weight bump. Adds a second token to the component but does not require a `.copy()`.
   - Either is a small follow-up, not a blocker. Suggest A as the smallest delta.
2. **0.5dp divider rendered as 1dp** — same APPROVED disposition as prior audit; no change.
3. **PhoneLandscape canvas at 300dp not 260dp** — same APPROVED disposition as prior audit.
4. **Truncation MUST-FIX from prior audit:** RESOLVED. All four goldens render "Documents" + bytes in full.

### Verdict

**APPROVED WITH NOTES.** PR2 unblocked for merge from the designer side.

Typography call: **APPROVE `labelMedium` (12sp Medium)** as a defensible Material 3 idiom compromise for Figma's 13sp Inter Regular. The 1sp delta is imperceptible at standard reading distance and staying within `MaterialTheme.typography` keeps the component consumable by future theming. The truncation bug is gone in all four goldens.

One non-blocking follow-up: the label-vs-bytes weight hierarchy from Figma is currently flat (both Medium). Recommend bumping the bytes Text to `FontWeight.SemiBold` via `.copy()` in a small follow-up PR — not a fix-loop blocker because the rows are still legible and the data is correctly aligned. File as DEV-NNN follow-up.

Refactor flags from prior audit (collapse grid path, drop `inline` param) both LANDED CLEANLY in this fix loop. No remaining MUST-FIX items.
