# Home — Responsive Variants

**Date:** 2026-05-12 · **Updated:** 2026-06-10
**Figma section:** `755:3` — https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=755-3
**Scope:** documents the **non-phone-portrait** layouts the Home section exposes, per the FIX-LOOP-3 #1 blocking deliverable in the designer agent definition.

> **2026-06-10 housekeeping:** Two stale facts corrected. (1) `QuickActionsRow`
> was removed from the Home body in a prior iteration — all references below
> are struck. (2) Tablet-landscape is **not** a two-pane split; the current
> Figma frame (`1080:1159`) and the shipped body lay the Recents list out as a
> **2-column grid** under a full-width storage card + header. Descriptions
> updated to match.

A phone-portrait-only design cache is **insufficient** — this file is the gate that lets Phase 3 (CODE) accept Home. If the Figma file exposes a Tablet Portrait, Tablet Landscape, or Foldable variant, it MUST be documented here AND have a screenshot golden in `androidApp/src/screenshotTest/...` before Phase 7 (acceptance) passes.

---

## Variants the Figma section publishes

From the 755:3 overview screenshot the Home section publishes phone-portrait frames in row 1, additional state variants in rows 2–5, then **tablet portrait** in row 6 and **tablet landscape** in row 7+. No explicit foldable frame was identified in this pass (recon noted `Foldable` may appear in additional rows further down — non-blocking pending per-frame node-id drill).

| Variant | Width × Height (approx, dp) | Composition rule | Section row |
|---|---|---|---|
| **Phone portrait** | 362 × ~800 | Single-column vertical stack (see `home.md` § Composition). Default development target. | Row 1 (default), Row 3 (empty/error states) |
| **Tablet portrait** | 488 × ~1100 | Single column at wider container width; storage card body stays 362dp left-aligned with trailing space, breakdown card uses `StorageBreakdownLayout.TABLET` (488dp, 2-col flex grid). | Row 6 |
| **Tablet landscape** | ~1180 × ~820 | **Full-width header + 2-column grid** (Figma `1080:1159`): storage card + breakdown + the "Recent" header span the full content width, then the Recents list flows **two-per-row** in a `LazyVerticalGrid(2)`. Top bar + bottom bar span full width. | Row 7+ |

---

## Implementation rules per variant

Each row below specifies what the W4.5 presentation-dev MUST implement, plus the screenshot golden that must accompany the implementation. Goldens go in `androidApp/src/screenshotTest/.../HomeScreenshots.kt`.

### Phone portrait

- **Default container width:** 362dp content area (within a 24dp horizontal-safe inset on phones up to 411dp wide).
- **Composition:** see `home.md` § HomeScreen — phone portrait (default state).
- **Required golden:** `HomeScreenshots.kt` → `HomePhonePortraitDefault_*` (default + empty + sync error + storage critical + offline = 5 PNGs).
- **Render hint:** `Modifier.widthIn(max = 412.dp)` on the screen root so it doesn't unexpectedly stretch on tablet portrait.

### Tablet portrait (widthDp >= 600, heightDp > widthDp)

- **Default container width:** 488dp content area (24dp horizontal inset on tablets up to 600dp wide; centred at higher widths).
- **Composition:** same vertical stack as phone portrait, but:
  - `FoldioStorageCard` renders at full container width; its multi-segment donut + sync block stay at intrinsic 362dp internal layout, padded with end space.
  - `FoldioStorageBreakdownCard(layout = TABLET)` — 488×203dp, 2-col flex grid (each col `weight(1f)`).
  - ~~`QuickActionsRow`~~ — **removed** (no quick-actions row on Home anymore).
- **Required golden:** `HomeTabletPortraitDefault` (1 PNG; states inherit from phone portrait).
- **Render hint:** gate on `currentWindowAdaptiveInfo().windowSizeClass.widthSizeClass >= MEDIUM`.

### Tablet landscape (widthDp >= 840 OR foldable spread)

> **Superseded 2026-06-10.** The earlier two-pane split (left storage pane +
> right recents pane) was replaced to match Figma `1080:1159`: a **single
> vertically-scrolling `LazyVerticalGrid(GridCells.Fixed(2))`** where the
> header blocks span both columns and recents flow two-per-row. The
> `HomeTabletLandscape` composable in `HomeScreen.kt` is the source of truth.

- **Layout:** `LazyVerticalGrid(columns = GridCells.Fixed(2))`, the whole
  surface scrolls as one (no independent panes).
- **Full-width header blocks (`span = { GridItemSpan(maxLineSpan) }`):**
  - `FoldioStorageCard(layout = ROW)` + 14dp `Spacer` + `FoldioStorageBreakdownCard(layout = TABLET)` (via `StorageSection`)
  - `FoldioOperationsPill` (only when `activeOperationsCount > 0`)
  - `FoldioListSectionHeader(title = "Recent", trailing = "See all")`
- **Recents grid cells:** each `FileItemRow` occupies one cell (two per row);
  `horizontalArrangement`/`verticalArrangement` `spacedBy(12.dp)`. The empty
  state spans the full width.
- **Shared shell:** `FoldioBrandTopBar` above spans full width; the inline
  error / offline / storage banners render above the grid (in `HomeBanners`).
- **Required golden:** `HomeTabletLandscapeDefault` (1 PNG; states inherit from phone portrait — only the storage card / breakdown / banner content changes).
- **Render hint:** gate on `DeviceConfiguration.TABLET_LANDSCAPE` (and `DESKTOP`) via `currentDeviceConfiguration()` (ADR-008), which reads `currentWindowAdaptiveInfo().windowSizeClass`.

### PhoneLandscape (widthDp 600–840, landscape orientation)

Not separately depicted in the section overview at the resolution captured. **Implemented as** `HomeMobileLandscape`: a two-pane split (360dp left storage card + scrolling right recents pane), `StorageBreakdownLayout.PHONE_LANDSCAPE` for the breakdown card. (No quick-actions row — that element was removed.)

- **Required golden:** `HomePhoneLandscapeDefault` (1 PNG). If this configuration is rare in practice, can be deferred — flag at Phase 7 acceptance whether it's needed for shipping.

---

## Goldens checklist (Phase 6 visual audit blocker)

The following golden tests MUST exist in `androidApp/src/screenshotTest/kotlin/.../HomeScreenshots.kt` before Phase 7 acceptance can pass. Use the existing screenshot-test infrastructure (`@PreviewTest` + Compose preview + `validateDebugScreenshotTest`).

| Golden | widthDp | heightDp | State |
|---|---|---|---|
| `HomePhonePortraitDefault` | 360 | 800 | default |
| `HomePhonePortraitEmpty` | 360 | 800 | empty |
| `HomePhonePortraitSyncError` | 360 | 800 | sync error banner |
| `HomePhonePortraitStorageCritical` | 360 | 800 | storage warning banner |
| `HomePhonePortraitOffline` | 360 | 800 | offline banner + disabled actions |
| `HomeTabletPortraitDefault` | 600 | 1024 | default (488dp content) |
| `HomeTabletLandscapeDefault` | 1280 | 800 | 2-column recents grid |
| `HomePhoneLandscapeDefault` (optional) | 800 | 360 | single-column phone-landscape |

Minimum to ship: **all 5 phone portrait states + tablet portrait + tablet landscape = 7 PNGs**. Phone landscape is optional and can ship in a follow-up if Phase 7 doesn't block on it.

---

## Verdict for FIX-LOOP-3 #1

- **Documented:** YES (this file)
- **Goldens:** **PENDING** — W4.5 presentation-dev creates `HomeScreenshots.kt` with the 7 entries above as part of the W4.5 PR. Phase 7 acceptance verifier will check for these files; if missing, blocks merge.
- **Visual audit:** PENDING — Phase 6 designer agent will diff each variant against its Figma frame once W4.5 lands.

If a Figma variant is later identified (foldable spread, additional orientation) and not represented in this file, the agent definition mandates it become a CRITICAL audit finding and block merge.
