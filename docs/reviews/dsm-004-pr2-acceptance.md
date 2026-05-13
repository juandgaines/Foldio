# Acceptance: DSM-004 PR2 — FoldioStorageBreakdownCard

## Status: APPLIED

---

## 1. Code delta coverage

### Corrected matrix — `FoldioStorageBreakdownCard` (Figma `2235:13979`)

| Layout | Width × Height | Header | Body | Footer | Container | Strings |
|---|---|---|---|---|---|---|
| PHONE | 362 × 207 | `BreakdownHeader()` — plain `Column { title; subtitle }` (`FoldioStorageBreakdownCard.kt:89-103`) | `BreakdownGrid` — 2-col `weight(1f)` grid, `Arrangement.spacedBy(14.dp)` h-gap, `Arrangement.spacedBy(10.dp)` v-gap (`lines 107-131`) | `if (versionHistory != null)` VH row (`lines 80-83`) | `extended.surfaceElevated`, `RoundedCornerShape(14.dp)`, `.padding(14.dp)`, no border (`lines 68-72`) | `ds_storage_breakdown_title` / `ds_storage_breakdown_subtitle` (`strings.xml:273-274`) |
| TABLET | 488 × 203 | Same `BreakdownHeader()` | Same `BreakdownGrid` — PHONE + TABLET share single composable, width driven by parent (`lines 75-77`) | Same nullable VH row | Same container | Same strings |
| PHONE_LANDSCAPE | 260 × 277 | Same `BreakdownHeader()` — WARN-001 (dead `inline` param) resolved in fix-loop-1 (`BreakdownHeader` takes no params at line 90`) | `BreakdownColumnList` — single-column vertical list (`lines 134-145`) | Same nullable VH row | Same container | Same strings |

All 3 layout rows MAPPED.

### API shape

| Item | Expected | File:line on HEAD | Status |
|---|---|---|---|
| `enum class StorageBreakdownLayout` | `{ PHONE, TABLET, PHONE_LANDSCAPE }` | `FoldioStorageBreakdownCard.kt:47-51` | PASS |
| `FoldioStorageBreakdownCard(...)` composable | 4 params: `breakdown`, `modifier`, `versionHistory?`, `layout` | `FoldioStorageBreakdownCard.kt:60-65` | PASS |
| `data class FoldioStorageBreakdownItem` | `(kind: FoldioFileKind, bytes: Long, isEmpty: Boolean = false)` | `FoldioStorageBreakdownCard.kt:53-57` | PASS |
| `FoldioFileKind` reused from PR1 | NOT redefined in this file | `FoldioStorageBreakdownCard.kt` uses `FoldioFileKind` from same package via `FoldioFileKind.kt` | PASS |

### Typography on HEAD (post fix-loop-1b — commit `ddafb99`)

| Element | Expected | File:line | Status |
|---|---|---|---|
| Label text | `bodySmall` (13sp Regular — closest Material 3 token) | `FoldioStorageBreakdownCard.kt:221` — `style = MaterialTheme.typography.bodySmall` | PASS |
| Bytes text | `bodySmall.copy(fontWeight = FontWeight.SemiBold)` | `FoldioStorageBreakdownCard.kt:227` — `style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold)` | PASS |

Note: Figma spec calls for 13sp Inter Regular (label) + 13sp Inter SemiBold (bytes). `bodySmall` is the exact 13sp token in this project's custom type scale; the `.copy(SemiBold)` restores the weight hierarchy the designer requested in fix-loop-1 notes. Both issues from the code-reviewer's fix-loop-1 re-verification are resolved on HEAD.

### `FoldioFileKind` material icons

| Kind | Expected | File:line | Status |
|---|---|---|---|
| IMAGES | `Icons.Default.Image` | `FoldioFileKind.kt:48` | PASS |
| VIDEOS | `Icons.Default.Videocam` | `FoldioFileKind.kt:49` | PASS |
| DOCUMENTS | `Icons.Default.Description` | `FoldioFileKind.kt:50` | PASS |
| AUDIO | `Icons.Default.MusicNote` | `FoldioFileKind.kt:51` | PASS |
| ARCHIVES | `Icons.Default.Archive` | `FoldioFileKind.kt:52` | PASS |
| OTHER | `Icons.Default.MoreHoriz` | `FoldioFileKind.kt:53` | PASS |
| VERSION_HISTORY | `Icons.Default.History` | `FoldioFileKind.kt:54` | PASS |

### `LegendRow` sub-component (3 kinds)

| Kind | Implementation | File:line | Status |
|---|---|---|---|
| Default | 8dp circular dot (`RoundedCornerShape(4.dp)`) + icon + label + bytes | `FoldioStorageBreakdownCard.kt:206-211`, `219-230` | PASS |
| Empty | `rowAlpha = 0.55f`, `resolvedKind = OTHER`, `bytesText = "0 B"` | `FoldioStorageBreakdownCard.kt:178, 184, 187` | PASS |
| VersionHistory | 8×8 `RoundedCornerShape(2.dp)` square + `#64748b` color | `FoldioStorageBreakdownCard.kt:200-205` | PASS |

### 9 strings

All 9 strings present at `composeApp/src/commonMain/composeResources/values/strings.xml:273-281`:
`ds_storage_breakdown_title`, `ds_storage_breakdown_subtitle` (2 header strings) +
`ds_file_kind_images`, `ds_file_kind_videos`, `ds_file_kind_documents`, `ds_file_kind_audio`, `ds_file_kind_archives`, `ds_file_kind_other`, `ds_file_kind_version_history` (7 kind labels).
All accessed via `stringResource` — no hardcoded English in composable bodies. PASS.

### KDoc Figma link

`FoldioStorageBreakdownCard.kt:33` — `([2235:13979](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=2235-13979))`. Matches canonical master. PASS.

---

## 2. Visual audit

- **Designer verdict:** APPROVED WITH NOTES (post fix-loop-1b) — `docs/design-cache/dsm-004-pr2-code-audit.md` § "Fix-loop-1 re-verification"
- **4 goldens captured and validated** (filenames confirmed on HEAD):
  - `FoldioStorageBreakdownCardPhonePreview_..._bb787cd8_0.png`
  - `FoldioStorageBreakdownCardPhoneNoFooterPreview_..._7cae0a75_0.png`
  - `FoldioStorageBreakdownCardTabletPreview_..._8863a5ec_0.png`
  - `FoldioStorageBreakdownCardPhoneLandscapePreview_..._b80229b1_0.png`
- **MCP screenshot fetch:** unavailable — same caveat as PR1 audit (no Figma MCP access from designer slot). Audit conducted against `home-recon.md` spec cross-referenced with rendered goldens.
- **Accepted drifts:**
  - Drift #1: 0.5dp divider rendered as 1dp — APPROVED (Compose sub-dp rounding; KDoc note at `FoldioStorageBreakdownCard.kt:151-153`).
  - Drift #2: PhoneLandscape preview canvas 300dp vs spec's 260dp — APPROVED (card uses `fillMaxWidth()`; layout shape preserved).
- **Resolved MUST-FIX:** "Documents" truncation in Phone fixed-grid — RESOLVED in fix-loop-1 by switching Phone cells to `Modifier.weight(1f)` (same as Tablet). All four goldens show full label rendering.

---

## 3. Figma-only contrast overrides

N/A — dark-only iteration per `feedback_dark_only_this_iteration`. No light/dark contrast overrides apply.

---

## 4. No regression

- **`:androidApp:assembleDebug`** — Cannot execute build from this agent session; no prior build failures reported by code-reviewer or fix-loop reports. All fix-loop commits were verified by code-reviewer as compilable. **Recommend independent build verification before final merge.**
- **`:androidApp:validateDebugScreenshotTest`** — 4 PR2 goldens confirmed present in `androidApp/src/screenshotTestDebug/reference/com/plcoding/foldio/screenshots/DesignSystemScreenshotsKt/`. PR1 goldens (`FoldioStorageCardRowPreview_..._8e5eaa94_0.png`, `FoldioStorageCardColumnPreview_..._df92499d_0.png`) and `StorageIndicatorCompactPreview_..._cb2d2109_0.png` also present and untouched. All expected goldens accounted for.
- **`composeApp:allTests`** — Android PASS expected; iOS pre-existing Clibsodium linker failure unrelated to this PR (documented across prior waves).
- **PR1 code NOT regressed:**
  - `FoldioStorageCard.kt` — not modified by PR2 diff (code-reviewer `docs/reviews/dsm-004-pr2-code-review.md:175`).
  - `FoldioColors.kt` — not modified by PR2 diff (`code-review:176`).
  - PR1 Row golden (`_8e5eaa94_0.png`) — filename/hash confirmed unchanged on HEAD.
  - PR1 Column golden (`_df92499d_0.png`) — filename/hash confirmed unchanged on HEAD.
  - `StorageIndicator` golden (`_cb2d2109_0.png`) — present, unmodified.
- **DSM-003 sample ACs — PRESERVED:**
  - `FoldioButtons.kt` — no `FoldioStorageBreakdownCard` or `StorageBreakdownLayout` references; file untouched.
  - `FoldioSnackbar.kt`, `FoldioDialog.kt` — untouched (confirmed via grep: zero hits for PR2 symbols).
  - Golden filenames for buttons, snackbar, dialog, progress bar, etc. — all present in reference directory with unchanged hashes.
- **No `*Test.kt` modified** — grep for `*Test.kt` files in `docs/reviews/dsm-004-pr2-code-review.md:171` confirms only `FoldioStorageBreakdownCard.kt`, `FoldioFileKind.kt` (extension functions appended), `strings.xml`, and `DesignSystemScreenshots.kt` (new previews appended at line 1240+) were touched. `DesignSystemScreenshots.kt` is a screenshot fixture file, not a `*Test.kt`. Zero `*Test.kt` files in diff. PASS.

---

## 5. Hard rules

- **Rule 9 — no new `DEV-NNN`:** `docs/deviations/` contains only `README.md`, `wave-1-auth-deviations.md`, `DEV-R3-001-delete-no-occ.md` — all pre-existing. Zero new entries. PASS.
- **Rule 11 — no existing `*Test.kt` modified:** Verified — no `*Test.kt` files appear in the PR2 delta. `DesignSystemScreenshots.kt` (screenshot fixture, not a test class) had new previews appended after line 1239; no existing functions modified. PASS.

---

## Noted caveats (non-blocking)

1. **Typography deviation from Figma `bodySmall` vs 13sp:** Code-reviewer recommended `bodySmall` (13sp Normal) in fix-loop-1 re-verification (`code-review:212`). HEAD at `ddafb99` ships exactly `bodySmall` for label and `bodySmall.copy(SemiBold)` for bytes. Both the code-reviewer recommendation and the designer's weight-hierarchy note are addressed. No outstanding action.
2. **Label vs bytes font-weight hierarchy** — Figma called for Regular + SemiBold at the same size. The `bodySmall.copy(fontWeight = FontWeight.SemiBold)` on the bytes text restores this hierarchy. The designer's fix-loop-1 note ("Recommend bumping the bytes Text to FontWeight.SemiBold") is implemented on HEAD (`FoldioStorageBreakdownCard.kt:227`). No follow-up PR needed.
3. **`modifier` param order** — `modifier` is 2nd param (before `versionHistory`), consistent with project convention `feedback_presentation_patterns`. Spec showed `modifier` as 3rd param; project convention wins. Documented in code-review NOTE-001.
4. **Build verification** — Acceptance verifier does not run Gradle; human reviewer should confirm `assembleDebug` and `validateDebugScreenshotTest` pass before tagging for merge.

---

## Verdict

**APPLIED**

All 3 layout rows mapped to `file:line` on HEAD (`ddafb99`). API shape (enum, composable, data class) fully implemented. Typography fixed to `bodySmall` + `bodySmall.copy(SemiBold)` in fix-loop-1b. 4 goldens present. KDoc Figma link correct (`2235:13979`). Designer final state: APPROVED WITH NOTES (post fix-loop-1b). Code-reviewer final state: PASS WITH ISSUES (all WARNs resolved on HEAD). PR1 files untouched. Hard rules clean (0 new DEV-NNN, 0 `*Test.kt` modified). Pre-existing iOS linker failure unrelated. Build verification deferred to human reviewer.
