# Home — Responsive Variants

**Date:** 2026-05-12
**Figma section:** `755:3` — https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=755-3
**Scope:** documents the **non-phone-portrait** layouts the Home section exposes, per the FIX-LOOP-3 #1 blocking deliverable in the designer agent definition.

A phone-portrait-only design cache is **insufficient** — this file is the gate that lets Phase 3 (CODE) accept Home. If the Figma file exposes a Tablet Portrait, Tablet Landscape, or Foldable variant, it MUST be documented here AND have a screenshot golden in `androidApp/src/screenshotTest/...` before Phase 7 (acceptance) passes.

---

## Variants the Figma section publishes

From the 755:3 overview screenshot the Home section publishes phone-portrait frames in row 1, additional state variants in rows 2–5, then **tablet portrait** in row 6 and **tablet landscape** in row 7+. No explicit foldable frame was identified in this pass (recon noted `Foldable` may appear in additional rows further down — non-blocking pending per-frame node-id drill).

| Variant | Width × Height (approx, dp) | Composition rule | Section row |
|---|---|---|---|
| **Phone portrait** | 362 × ~800 | Single-column vertical stack (see `home.md` § Composition). Default development target. | Row 1 (default), Row 3 (empty/error states) |
| **Tablet portrait** | 488 × ~1100 | Single column at wider container width; storage card body stays 362dp left-aligned with trailing space, breakdown card uses `StorageBreakdownLayout.TABLET` (488dp, 2-col flex grid). | Row 6 |
| **Tablet landscape** | ~1180 × ~820 | **Two-pane horizontal split**: left pane (488dp, fixed) carries storage card + breakdown + quick actions; right pane (remaining width) carries the Recent section header + Recents list. Top bar + bottom bar span full width. | Row 7+ |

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
  - `QuickActionsRow` — each of the 3 buttons gets ~150dp width since `weight(1f)` of 488dp / 3 minus 8dp gaps.
- **Required golden:** `HomeTabletPortraitDefault` (1 PNG; states inherit from phone portrait).
- **Render hint:** gate on `currentWindowAdaptiveInfo().windowSizeClass.widthSizeClass >= MEDIUM`.

### Tablet landscape (widthDp >= 840 OR foldable spread)

- **Layout:** two-pane horizontal split using `Row(Modifier.fillMaxSize())`.
- **Left pane (`Modifier.width(488.dp)`):**
  - `FoldioStorageCard(layout = ROW)`
  - 14dp `Spacer`
  - `FoldioStorageBreakdownCard(layout = TABLET)`
  - 14dp `Spacer`
  - `QuickActionsRow`
  - 16dp bottom padding
- **Right pane (`Modifier.weight(1f).fillMaxHeight()`):**
  - `FoldioListSectionHeader(title = "Recent", trailing = "See all")`
  - `LazyColumn` of `FileItemRow`s — `Modifier.weight(1f)` so it scrolls independently of the left pane.
- **Shared shell:** `FoldioBrandTopBar` above the Row spans full width; `FoldioBottomBar` below the Row spans full width.
- **Inline error / warning banners:** when present, they render **above the Row** spanning full width, not inside a pane.
- **Required golden:** `HomeTabletLandscapeDefault` (1 PNG; states inherit from phone portrait — the panes themselves don't change composition for empty/error/offline, only the storage card / breakdown / pill content).
- **Render hint:** gate on `currentWindowAdaptiveInfo().windowSizeClass.widthSizeClass >= EXPANDED`. If using simple Material 3 adaptive helpers, `ListDetailPaneScaffold` is **NOT** appropriate here because Home doesn't navigate between panes — use a plain `Row` gate instead.

### PhoneLandscape (widthDp 600–840, landscape orientation)

Not separately depicted in the section overview at the resolution captured. **Recommendation for W4.5:** render the same single-column phone-portrait stack but apply `StorageBreakdownLayout.PHONE_LANDSCAPE` (260×277dp, 1-col list) for the breakdown card. The Storage card stays Row layout. Quick actions row stays 3 weighted buttons.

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
| `HomeTabletLandscapeDefault` | 1280 | 800 | two-pane split |
| `HomePhoneLandscapeDefault` (optional) | 800 | 360 | single-column phone-landscape |

Minimum to ship: **all 5 phone portrait states + tablet portrait + tablet landscape = 7 PNGs**. Phone landscape is optional and can ship in a follow-up if Phase 7 doesn't block on it.

---

## Verdict for FIX-LOOP-3 #1

- **Documented:** YES (this file)
- **Goldens:** **PENDING** — W4.5 presentation-dev creates `HomeScreenshots.kt` with the 7 entries above as part of the W4.5 PR. Phase 7 acceptance verifier will check for these files; if missing, blocks merge.
- **Visual audit:** PENDING — Phase 6 designer agent will diff each variant against its Figma frame once W4.5 lands.

If a Figma variant is later identified (foldable spread, additional orientation) and not represented in this file, the agent definition mandates it become a CRITICAL audit finding and block merge.
