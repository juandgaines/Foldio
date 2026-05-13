# DSM-004 PR2 — Code Review (FoldioStorageBreakdownCard)

**Reviewer:** code-reviewer  
**Branch:** `feature/dsm-home-cards-breakdown`  
**Commit:** `6bf5f0b` (stacked on PR1 `834463b`)  
**Date:** 2026-05-13

---

## Status: PASS WITH ISSUES

One warning (PHONE_LANDSCAPE header path is a no-op), one note (modifier parameter order). No critical issues.

---

## Critical issues (MUST FIX)

_None._

---

## Warnings (SHOULD FIX, non-blocking)

**[WARN-001]** `FoldioStorageBreakdownCard.kt:90–112` — `BreakdownHeader(inline:)` parameter is dead code.

The spec (`home-recon.md:291`) states that PhoneLandscape has an **"inline column" — title above subtitle, no flex left-col wrapper**, which is different from Phone/Tablet. The implementation routes `inline = layout == StorageBreakdownLayout.PHONE_LANDSCAPE` (line 74), but the `BreakdownHeader` function has a comment saying the two paths "are folded together" and the `if (inline)` block at lines 107–110 emits nothing — it is an empty no-op with a forward-looking comment. All three layouts currently render identical header markup (a plain `Column { title; subtitle }`).

For the Phone/Tablet spec, the header is described as a "left-col stack … 36dp tall, full row" with a flex left-col wrapper, implying a `Row` with the Column on one side. That Row wrapper is absent — all layouts get the same plain Column. Whether this is a tolerable simplification or a real visual delta needs designer confirmation. The `inline` parameter itself creates a public-ish surface that does nothing, which is misleading.

**Fix options:**
- (A) Remove the `inline` parameter entirely and rename the function's comment to reflect that all three variants share identical markup — simpler and honest.
- (B) Implement the actual Phone/Tablet Row wrapper if Figma `2206:13393` (36dp tall row, left-col) materially differs from a plain Column in a golden.

Designer audit will determine whether (A) is sufficient. Flagging as WARN because it is misleading dead code, not a visual bug (both variants render identical output).

---

## Drift assessment

**0.5dp divider → 1dp: APPROVED.**  
`FoldioStorageBreakdownCard.kt:179–188` — `Modifier.height(1.dp)` with inline comment documenting the Compose sub-dp rounding behavior. Rationale is sound: `0.5.dp` on most densities rounds to 1px anyway; using `1.dp` is explicit and matches the resulting pixel output. This is a known Compose limitation, not a product decision.

**PhoneLandscape preview width 300dp vs 260dp: APPROVED.**  
`DesignSystemScreenshots.kt:1255` — `PREVIEW_WIDTH_PHONE_LANDSCAPE = 300`. Comment context: the 300dp canvas wraps a `DarkSurface` that adds `16dp` padding each side, leaving the inner card ~268dp — close enough to the 260dp Figma spec to be representative in a golden. The card uses `fillMaxWidth()` so it adapts to available space; the preview width captures the layout shape, not a fixed pixel count. Acceptable.

**"Documents" truncation in Phone fixed-grid golden: RECOMMEND DESIGNER CALL.**  
`FoldioStorageBreakdownCard.kt:120` — `Modifier.width(170.dp)` fixed column width for Phone grid. The `LegendRow` label uses `Modifier.weight(1f)` (line 252) to fill remaining space after the 8dp dot + 6dp gap + 16dp icon + 6dp gap + right bytes text. With realistic bytes text ("980 MB"), the label area may be too narrow for "Documents" (9 characters at `labelLarge` ~14sp). The golden captures "Documen" — truncation is real. This is a design trade-off: either widen the column beyond 170dp or accept truncation for long labels. Designer should confirm whether the Figma Phone grid also truncates "Documents" in practice or whether the column width should be wider. Not blocking code review — the implementation faithfully reproduces what the spec calls for (170dp ≈ 158–170dp from Figma `2206:13408`). **APPROVED for now pending designer sign-off.**

---

## Commendations

- `BreakdownGridLayout` is a clean shared implementation for PHONE and TABLET — the `columnModifier: Modifier?` null-means-weight-1f convention is readable and avoids duplication.
- `LegendRowKind` as an internal enum means callers (`BreakdownGridLayout`, `BreakdownColumnList`) decide Empty vs Default declaratively at the call site based on `item.isEmpty` — the row itself doesn't branch on a raw boolean.
- `fileKindDotColor` as a top-level private function keeps the `LegendRow` composable readable.
- `FoldioFileKind.materialIcon()` and `FoldioFileKind.label()` extending the enum in its own file keeps PR1's `FoldioStorageCard.kt` free of concern for icon/label resolution — clean separation of added behavior.
- `formatStorageBytes` reused from `StorageIndicator.kt` — no duplication.

---

## Per-checklist findings

### 1. API shape

| Check | Expected | Actual | Status |
|---|---|---|---|
| `enum class StorageBreakdownLayout` | `{ PHONE, TABLET, PHONE_LANDSCAPE }` | `FoldioStorageBreakdownCard.kt:47–51` | PASS |
| Public composable signature | `(breakdown, modifier, versionHistory?, layout)` | `FoldioStorageBreakdownCard.kt:60–65` | PASS — all 4 params present |
| `modifier` position | First optional param (after required positional params) | `FoldioStorageBreakdownCard.kt:62` — `modifier: Modifier = Modifier` is 2nd param; `versionHistory` is 3rd, `layout` 4th | WARN (NOTE-001 below) |
| `layout` defaults to `PHONE` | `StorageBreakdownLayout.PHONE` | `FoldioStorageBreakdownCard.kt:64` | PASS |
| `data class FoldioStorageBreakdownItem` | `(kind: FoldioFileKind, bytes: Long, isEmpty: Boolean = false)` | `FoldioStorageBreakdownCard.kt:53–57` | PASS |
| `FoldioFileKind` reused from PR1 | No redefinition | `FoldioStorageBreakdownCard.kt` imports none — enum is used directly from same package | PASS |

**NOTE-001** (modifier order): Spec (`home-recon.md:312`) shows `modifier: Modifier = Modifier` as third param (after `breakdown` and `versionHistory`). The implementation puts `modifier` second (before `versionHistory`). The project convention (`feedback_presentation_patterns`) is `modifier` as first optional param — placing it before `versionHistory` is correct per convention. This is a spec/convention discrepancy in favour of convention; acceptable.

### 2. Three layout bodies

| Layout | Expected | Code | Status |
|---|---|---|---|
| PHONE | 2-col grid, 3×2, 14dp h gap, 10dp v gap | `BreakdownGridFixed` → `BreakdownGridLayout` at `FoldioStorageBreakdownCard.kt:116–120`. `Arrangement.spacedBy(14.dp)` for row h-gap (line 139), `Arrangement.spacedBy(10.dp)` for column v-gap (line 135) | PASS |
| TABLET | 2-col flex grid (weight 1f each col) | `BreakdownGridFlex` → `BreakdownGridLayout(columnModifier = null)` (line 127); `Modifier.weight(1f)` path at line 145 | PASS |
| PHONE_LANDSCAPE | Single-column list, inline header | `BreakdownColumnList` (line 164–174); header param `inline=true` passed (line 74) | PASS — layout correct; header difference is dead code (see WARN-001) |

### 3. Shared rules

| Property | Expected | Code | Status |
|---|---|---|---|
| Container | `extended.surfaceElevated` | `FoldioStorageBreakdownCard.kt:70` | PASS |
| No border | None | Confirmed — no `border()` modifier | PASS |
| Padding | 14dp all sides | `FoldioStorageBreakdownCard.kt:71` — `.padding(14.dp)` | PASS |
| Radius | 14dp | `FoldioStorageBreakdownCard.kt:69` — `RoundedCornerShape(14.dp)` | PASS |
| Gap (outer Column) | 14dp between sections | `FoldioStorageBreakdownCard.kt:72` — `Arrangement.spacedBy(14.dp)` | PASS |
| Divider | 0.5dp (→1dp, see drift) `extended.outlineSubtle` | `FoldioStorageBreakdownCard.kt:179–188` | PASS |

### 4. `LegendRow` sub-component

| Check | Expected | Code | Status |
|---|---|---|---|
| `internal` / private scoping | Private sub-component | `LegendRowKind` at line 193 = `private enum`; `LegendRow` at line 196 = `private fun` | PASS |
| 3 kinds: Default / Empty / VersionHistory | All three | `LegendRowKind.kt:193` | PASS |
| Empty = 55% opacity + "Other" label + "0 B" | `.alpha(0.55f)` at line 216; `resolvedKind = FoldioFileKind.OTHER` at line 207; `bytesText = "0 B"` at line 213 | PASS |
| VersionHistory = 8×8 rounded-2dp square | `Box(size=8.dp, clip=RoundedCornerShape(2.dp))` at lines 229–233 | PASS |
| Default = 8dp circle dot | `Box(size=8.dp, clip=RoundedCornerShape(4.dp))` at lines 235–240 | PASS |
| Icon 16dp, tinted `#9ca3af` | `Icon(size=16.dp, tint=ext.fileKindOther)` at lines 242–247 — `fileKindOther = #9CA3AF` | PASS |
| Row height 20dp | `Modifier.height(20.dp)` at line 221 | PASS |

### 5. `FoldioFileKind.materialIcon()` + `label()` helpers

| Kind | Expected icon | Code | Status |
|---|---|---|---|
| IMAGES | `image` (`Icons.Default.Image`) | `FoldioFileKind.kt:48` | PASS |
| VIDEOS | `videocam` (`Icons.Default.Videocam`) | `FoldioFileKind.kt:49` | PASS |
| DOCUMENTS | `description` (`Icons.Default.Description`) | `FoldioFileKind.kt:50` | PASS |
| AUDIO | `music_note` (`Icons.Default.MusicNote`) | `FoldioFileKind.kt:51` | PASS |
| ARCHIVES | `archive` (`Icons.Default.Archive`) | `FoldioFileKind.kt:52` | PASS |
| OTHER | `more_horiz` (`Icons.Default.MoreHoriz`) | `FoldioFileKind.kt:53` | PASS |
| VERSION_HISTORY | `history` (`Icons.Default.History`) | `FoldioFileKind.kt:54` | PASS |

Both functions marked `internal` — correct visibility for DS-internal use. `label()` is `@Composable` to allow `stringResource` — correct. `materialIcon()` is non-composable — correct (returns `ImageVector`, no composition context needed).

### 6. No new `extended` tokens

`FoldioStorageBreakdownCard.kt` references only `ext.surfaceElevated`, `ext.outlineSubtle`, `ext.fileKind*`, `ext.fileKindOther` — all introduced in PR1. `FoldioColors.kt` not modified in this PR (PR1 HEAD is base). PASS.

### 7. Strings

| String key | Value | Used by | Status |
|---|---|---|---|
| `ds_storage_breakdown_title` | "Storage breakdown" | `FoldioStorageBreakdownCard.kt:98` | PASS |
| `ds_storage_breakdown_subtitle` | "By file type" | `FoldioStorageBreakdownCard.kt:103` | PASS |
| `ds_file_kind_images` | "Images" | `FoldioFileKind.kt:63` | PASS |
| `ds_file_kind_videos` | "Videos" | `FoldioFileKind.kt:64` | PASS |
| `ds_file_kind_documents` | "Documents" | `FoldioFileKind.kt:65` | PASS |
| `ds_file_kind_audio` | "Audio" | `FoldioFileKind.kt:66` | PASS |
| `ds_file_kind_archives` | "Archives" | `FoldioFileKind.kt:67` | PASS |
| `ds_file_kind_other` | "Other" | `FoldioFileKind.kt:68` | PASS |
| `ds_file_kind_version_history` | "Version history" | `FoldioFileKind.kt:69` | PASS |

All user-facing copy goes through `stringResource`. No hardcoded English in composable bodies.

### 8. Goldens

| Golden | Preview | Status |
|---|---|---|
| Phone (with VH footer) | `FoldioStorageBreakdownCardPhonePreview` | PRESENT — `FoldioStorageBreakdownCardPhonePreview_..._bb787cd8_0.png` |
| Phone (no footer) | `FoldioStorageBreakdownCardPhoneNoFooterPreview` | PRESENT — `FoldioStorageBreakdownCardPhoneNoFooterPreview_..._7cae0a75_0.png` |
| Tablet (with VH footer) | `FoldioStorageBreakdownCardTabletPreview` | PRESENT — `FoldioStorageBreakdownCardTabletPreview_..._8863a5ec_0.png` |
| PhoneLandscape (with VH footer) | `FoldioStorageBreakdownCardPhoneLandscapePreview` | PRESENT — `FoldioStorageBreakdownCardPhoneLandscapePreview_..._b80229b1_0.png` |
| Tablet (no footer) | Not captured | NOT PRESENT — but ACCEPTABLE: spec (`home-recon.md:338`) says "3–6 PNGs total"; the no-footer state is covered by Phone (no footer). Tablet no-footer adds no new layout path since the footer branch is shared across all layouts. |
| PhoneLandscape (no footer) | Not captured | NOT PRESENT — same rationale. The footer code path is layout-agnostic; Phone no-footer golden already covers the `versionHistory = null` branch. |

4 goldens captured — adequate coverage.

### 9. Accepted drifts — see Drift Assessment section above.

### 10. Architecture compliance

| Check | Status |
|---|---|
| Lives in `core/designsystem` (package `com.plcoding.foldio.core.designsystem.components`) | PASS |
| Stateless — no `remember {}` / `mutableStateOf` | PASS — grep confirmed zero internal state |
| `modifier: Modifier = Modifier` present as first optional param | PASS — `FoldioStorageBreakdownCard.kt:62` (second param overall, first optional) |
| No presentation-layer, feature, or platform imports | PASS — imports are only `androidx.compose.*`, `com.plcoding.foldio.core.designsystem.*`, and resource references |
| No backward-compat hacks | PASS |

### 11. Hard rules

| Rule | Status |
|---|---|
| Rule 9 — no new `DEV-NNN` entries | PASS — no new files in `docs/deviations/` |
| Rule 11 — no existing `*Test.kt` modified | PASS — only `FoldioStorageBreakdownCard.kt`, `FoldioFileKind.kt` (extended), `strings.xml`, and `DesignSystemScreenshots.kt` (new previews appended, nothing existing modified), plus 4 new reference goldens |

### 12. No regression on PR1 code

Files confirmed untouched vs PR1 base (`834463b`):
- `FoldioStorageCard.kt` — not in PR2 diff (no changes)
- `FoldioColors.kt` — not in PR2 diff (no changes)
- Row golden (`FoldioStorageCardRowPreview_..._8e5eaa94_0.png`) — filename/hash unchanged
- Column golden (`FoldioStorageCardColumnPreview_..._df92499d_0.png`) — filename/hash unchanged

PASS.

---

## Fix-loop-1 re-verification (2026-05-13)

### Status: PASS WITH ISSUES

### Item-by-item

- **WARN-001 (dead `inline` param): CLOSED.**  
  `FoldioStorageBreakdownCard.kt:89` — `BreakdownHeader()` takes no parameters. The `inline: Boolean` param is gone. Call site at line 73 is `BreakdownHeader()` — no argument passed. CLOSED.

- **MUST-FIX cell sizing (`Modifier.width(170.dp)` → `Modifier.weight(1f)`): CLOSED.**  
  `FoldioStorageBreakdownCard.kt:118` — `Box(modifier = Modifier.weight(1f))`. The `170.dp` literal is gone. Filler Spacer at line 126 also uses `Modifier.weight(1f)`. Both PHONE and TABLET now route through the single `BreakdownGrid` (see Fix #3 below). CLOSED.

- **Fix #3 (collapse PHONE + TABLET bodies): APPLIED.**  
  `FoldioStorageBreakdownCard.kt:74–78` — `when` arm `StorageBreakdownLayout.PHONE, StorageBreakdownLayout.TABLET -> BreakdownGrid(items = breakdown)`. The prior `BreakdownGridFixed` / `BreakdownGridFlex` / `BreakdownGridLayout` trio is replaced by a single `BreakdownGrid` composable (lines 107–131). The comment at line 108–110 explains the rationale: layout-driven width variation is handled by the card's parent, not cell sizing strategy. APPLIED and clean.

- **NEW: `labelLarge` → `labelMedium` typography deviation: NEEDS DESIGNER CALL — but the correct token is `bodySmall`, not `labelMedium`.**

  The dev's stated rationale is that 14sp couldn't fit "Documents" with `weight(1f)`, so they dropped to `labelMedium`. However the Figma spec calls for **13sp Inter Regular** — which maps exactly to `bodySmall` in this project's custom type scale (`FoldioTypography.kt:87–91`: `fontSize = 13.sp, fontWeight = FontWeight.Normal`). The dev chose `labelMedium` instead: **12sp Medium** with 0.5sp letter-spacing (`FoldioTypography.kt:99–104`).

  Comparative table:

  | Option | fontSize | weight | letterSpacing | Matches Figma? |
  |---|---|---|---|---|
  | `labelLarge` (original) | 15sp | SemiBold | 0sp | No — too large |
  | `labelMedium` (current HEAD) | 12sp | Medium | 0.5sp | No — 1sp smaller, wrong weight, extra tracking |
  | `bodySmall` | 13sp | Normal | 0sp | **Yes — exact match** |

  `fontSize = 13.sp` literal overrides exist only in `FoldioTypography.kt` (the type scale definitions) and nowhere in DS component files — this codebase does not use in-component `fontSize` literal overrides. That precedent rules out a raw `13.sp` override. The correct fix is `style = MaterialTheme.typography.bodySmall` at `FoldioStorageBreakdownCard.kt:220` and `:226`.

  **Verdict: REJECT `labelMedium`. Recommend `bodySmall`.** This is a one-line change and does not require designer input — `bodySmall` is the exact token match for the Figma spec value (13sp Normal). Flagging as a new WARN rather than blocking merge, but it should be fixed before Phase 7 acceptance.
