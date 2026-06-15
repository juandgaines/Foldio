# Design Cache: Quota-Exceeded Upload Recovery (#299)

## Figma Source
- **File:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=2652-14715
- **Recovery flow section node ID:** `2652:14715` ("Row — NEW Variations (2026-06) · Upload quota flow")
- **Error snackbar node ID:** `2652:14768`
- **Sub-frame IDs (recovery flow):**
  | Frame | Node ID |
  |---|---|
  | 1 · Quota exceeded (Storage-full dialog) | `2655:14755` → dialog `2661:14781` |
  | 2 · Active uploads (bottom sheet) | `2655:14774` → sheet `2655:14777` |
  | session-row (device row instance) | `2660:14763` / master `2660:14753` |
  | 2b · Cancel one upload (confirm dialog) | `2652:14718` → dialog `2652:14721` |
  | 3 · Cancel all confirm (confirm dialog) | `2652:14739` → dialog `2652:14742` |
  | 4a · Cancelled success (snackbar) | `2652:14760` → snackbar `2652:14763` |
  | Couldn't cancel uploads (error snackbar) | `2652:14768` → snackbar `2652:14773` |

## Generated: 2026-06-14
## Cache Status: FRESH (dark-only — matches the only theme the Figma frames ship)

## Design Proof (Screenshots)
Captured from Figma via `get_screenshot` / `get_design_context` (inline renders).
The designer agent has no shell/`curl`, so PNG bytes are not landed on disk here — the
short-lived Figma asset URLs below are the provenance; a shell follow-up can persist them
to `docs/design-cache/quota-recovery-*.png` if a local copy is wanted. The Figma node IDs
above are the source of truth for a Phase-6 audit re-fetch.

| Screen | State | Figma node | Asset (7-day URL) |
|---|---|---|---|
| Storage-full dialog | quota exceeded | `2661:14781` | https://www.figma.com/api/mcp/asset/39d259c8-fd4e-457e-8045-06ac1e0043c3 (full row) |
| Active-uploads sheet | 3 devices | `2655:14777` | (see full-row asset above) |
| Session row | MacBook Pro 60% | `2660:14763` | inline render captured |
| Cancel-one confirm | MacBook Pro | `2652:14721` | inline render captured |
| Cancel-all confirm | 3 uploads | `2652:14742` | inline render captured |
| Success snackbar | cancelled | `2652:14763` | inline render captured |
| Error snackbar | couldn't cancel | `2652:14768` | https://www.figma.com/api/mcp/asset/34bb368e-3b7a-486c-b758-ad54da83ed02 |

> Verify designs at the per-frame Figma deep links above (file key `p3GmbWG5ZFgHFM4BzXHzCw`).

## Design Tokens (all map to existing theme tokens — verified against `FoldioColors.kt`)

| Figma hex | Theme token | Usage |
|---|---|---|
| `#222228` | `colorScheme.surfaceVariant` (`SurfaceVariantDark`) | dialog / sheet / snackbar container |
| `#1a1a1f` | `colorScheme.surface` (`SurfaceDark`) | session-row background |
| `#0f0f11` | `colorScheme.background` | screen background behind snackbar |
| `#2a2a32` / `#2a2a30` | `colorScheme.outline` / `extended.outlineSubtle` | progress-bar track |
| `#f2f2f7` | `colorScheme.onSurface` | titles, primary body text, row name |
| `#8e8e9a` | `colorScheme.onSurfaceVariant` | dialog body, row subtitle, close ✕ |
| `#4f8ef7` | `colorScheme.primary` (`FoldioPrimary`) | primary CTA fill, default progress fill |
| `#f24d4d` | `colorScheme.error` (`FoldioError`) | destructive icon plate + confirm pill + error snackbar icon |
| `#f5a623` | `colorScheme.extended.warning` (`FoldioWarning`) | **cloud-off icon tint + amber quota-bar fill** |
| `#23c55e` | `colorScheme.extended.success` (`FoldioSuccess`) | success snackbar check icon |
| `#6b7280` | `colorScheme.extended.offline` (`FoldioOffline`) | quota caption "9.8 GB of 10 GB used" |
| `rgba(245,166,35,0.12)` | `extended.warning.copy(alpha = 0.12f)` | cloud-off icon plate background |
| `rgba(242,77,77,0.12)` | `colorScheme.error.copy(alpha = 0.12f)` | destructive icon plate background |
| `#1d2a44` plate / `#7fb0ff` glyph | primary-tinted plate (see "new tokens" note) | session-row device-icon tile |

**Shapes** (all in `FoldioShapes.kt` / `FoldioTheme.shapes`):
dialog 24dp = `dialogShape`; button/pill 12dp = `buttonShape`; icon plate 16dp; sheet top
corners 16dp = `contextMenuShape`; progress pill 3dp radius (`RoundedCornerShape(50)` in
`FoldioProgressBar`); session-row 12dp; device-tile 10dp.

**Typography** (Figma → `FoldioTypography.kt` mapping — devs use the nearest `MaterialTheme.typography.*`):
- Dialog title 17px Inter Bold → `titleMedium`
- Dialog body 13px Inter Regular → `bodySmall`
- Button label 15px Inter Semi Bold → button components' built-in `labelStyle`
- Row name 14px Inter Medium → `bodyMedium`/`titleSmall`
- Snackbar label 14px Inter Medium → `bodyMedium`
- **Mono captions** ("9.8 GB of 10 GB used" 11px, "12 files · 340 MB · 60%" 12px) render in
  **JetBrains Mono Medium** in Figma. JetBrains Mono is **not** in `FoldioTypography.kt`
  (theme is Inter-only). → render in the nearest Inter style (`labelSmall`). **Accepted
  drift, flagged below** — same disposition the versioning cache took for the mono spec.

---

## Component Specs

### 1. Storage-full dialog — `FoldioStorageFullDialog` (NEW DS atom)
- **Figma:** `2661:14781` (340dp wide, 358dp tall, 24dp radius, surfaceVariant, 8/16 shadow)
- **Anatomy (top→bottom, centered, 24dp padding, 28dp top pad):**
  1. **Icon plate** 52dp, 16dp radius, bg `warning @ 0.12α`, glyph **`cloud_off`** (Material
     `Icons.Default.CloudOff`) 26dp tinted `extended.warning`.
  2. Title **"Storage full"** — `titleMedium`, onSurface, 12dp gap.
  3. Body 292dp, centered, `bodySmall`, onSurfaceVariant:
     "You're out of space. Uploads still running on your other devices are holding it —
     cancel them or free up space, then try again."
  4. **Amber quota bar** 292×6dp, 3dp radius, track `#2a2a32`, fill `extended.warning` at
     `usedFraction` (Figma: ~120/292 → bind to `storedBytes/quotaBytes`).
  5. Caption "9.8 GB of 10 GB used" — mono in Figma → `labelSmall`, `extended.offline` tint.
  6. **CTAs (stacked, 8dp gap, 292dp wide):** primary **"Review active uploads"**
     (`FoldioPrimaryButton`, 48dp) + ghost text **"Free up space"** (`FoldioGhostButton`, 48dp).
  7. Close **✕** top-right (`2661:14794`), onSurfaceVariant, 20dp — dialog-level dismiss.
- **Branch by 409 `details`:** `storedBytes >= quotaBytes` (genuinely full) → primary emphasis
  stays "Free up space" wording-wise but BOTH CTAs always present; else `reclaimableBytes > 0`
  (reserved by other devices) → emphasise "Review active uploads". Implement as button
  order/emphasis swap driven by `QuotaDetails.isGenuinelyFull`; copy unchanged.
- **Reuse-vs-new:** **NEW atom.** `FoldioDialog` is close (52dp plate, 24dp radius, 0.12α
  tint, STACKED layout, `content` slot, ghost-cancel) BUT it cannot render this as-is:
  - Its `kindIconAndTint` only emits `Info`/`Warning(triangle)`/`DeleteOutline` glyphs — this
    needs **`cloud_off`** with the amber `extended.warning` tint (WARNING kind tints amber
    but draws `Icons.Default.Warning`, not `CloudOff`).
  - Its STACKED layout draws confirm = primary + cancel = secondary/ghost. Here the *second*
    button is a ghost and there is no "cancel" semantic — both are forward actions. Plus the
    close ✕ is a separate affordance `FoldioDialog` has no slot for.
  - The `content` slot (quota bar + caption) sits *above* the CTAs, which fits, but the
    icon-glyph and CTA-semantics gaps make a purpose-built atom cleaner than overloading the
    `FoldioDialogKind` enum with a one-off `QUOTA` kind. **Recommendation: new
    `FoldioStorageFullDialog`** that internally reuses `FoldioPrimaryButton`,
    `FoldioGhostButton`, the new amber `FoldioProgressBar` variant (below), and
    `FoldioTheme.shapes.dialogShape`. Hoist `quotaUsedFraction`, `usedLabel`, `totalLabel`,
    `isGenuinelyFull`, `onReviewActiveUploads`, `onFreeUpSpace`, `onDismiss`.

### 2. Active-uploads bottom sheet — `FoldioActiveUploadsSheet` (NEW DS atom)
- **Figma:** sheet `2655:14777` (390dp wide, 16dp top corners, surfaceVariant, drag handle).
- **Anatomy:**
  - Drag handle (40×4dp, `2655:14779`).
  - **Header row** (`2655:14780`): title **"Active uploads"** (`titleMedium`/onSurface) +
    right-aligned count **"N devices"** (`labelMedium`/onSurfaceVariant) + close **✕**
    (onSurfaceVariant, 22dp).
  - **Body:** LazyColumn of `FoldioActiveUploadSessionRow` (one per device group), 8dp gap,
    16dp horizontal inset (rows are 358dp inside a 390dp sheet).
  - **Footer** (`2655:14815`): destructive **"Cancel all uploads"** button, 358dp, 44dp,
    16dp inset — render via `FoldioDestructiveButton`.
- **Reuse-vs-new:** **NEW atom (sheet wrapper).** `FoldioBottomSheet` is `actions`-list-driven
  (icon+label `BottomSheetAction` rows only) — it **cannot** host rich device rows with embedded
  progress bars. Wrap `ModalBottomSheet` directly (same chrome: `containerColor =
  surfaceVariant`, `shape = FoldioTheme.shapes.contextMenuShape`, drag handle) and supply a
  custom header + LazyColumn + footer. Reuse `FoldioDestructiveButton` for the footer.

### 3. Device session row — `FoldioActiveUploadSessionRow` (NEW DS atom)
- **Figma:** `2660:14753` (358×74dp, 12dp radius, bg `surface #1a1a1f`, pl 16 / pr 12, 12dp gap).
- **Anatomy (Row, center-aligned):**
  1. **Device tile** 44dp, 10dp radius, bg `#1d2a44`, glyph 24dp tint `#7fb0ff`. Glyph by
     device kind: `computer`→Laptop, phone→PhoneAndroid, tablet→Tablet, else Devices
     (reuse the `VersionDeviceKind` → glyph mapping pattern from `FoldioVersionRow`).
  2. **Text column** (weight 1, 4dp gap):
     - Device name "MacBook Pro" — `bodyMedium`/onSurface, 1 line ellipsis.
     - Subtitle "12 files · 340 MB · 60%" (or "… · Queued" when not started) — mono in
       Figma → `labelSmall`/onSurfaceVariant.
     - **Progress bar** 230×6dp, default primary fill (`FoldioProgressBar`, primary kind) at
       group progress; **omit/indeterminate when queued**.
  3. **Trailing ✕** (`close`, 22dp, onSurfaceVariant) — per-device cancel, opens confirm #4.
- **Reuse-vs-new:** **NEW atom**, but shares anatomy with `FoldioVersionRow` (40dp plate +
  device glyph + title/subtitle column + trailing affordance). Differs: 44dp plate (not 40),
  a **progress bar in the subtitle stack** (version row has none), single ✕ trailing (no
  chip/pin/kebab). Reuse `FoldioProgressBar` (primary kind) for the bar and the device-glyph
  mapping. testTag each row (e.g. `quota-session-row-{deviceId}`) per audit testTag-hygiene rule.

### 4. Cancel-one confirm dialog — REUSE `FoldioDialog`
- **Figma:** `2652:14721` (340dp, 24dp radius, surfaceVariant).
- **Anatomy:** destructive icon plate 52dp `error @ 0.12α` + glyph **`delete_forever`** (red,
  26dp) → title **"Cancel upload on {device}?"** (centered, `titleMedium`) → body
  "This upload ({n} files · {size}) will stop. You can start it again later from that device."
  (`bodySmall`/onSurfaceVariant) → **HORIZONTAL** two 141dp pills, 10dp gap: ghost
  **"Keep uploading"** + red **"Cancel upload"**.
- **Reuse-vs-new:** **REUSE `FoldioDialog`** with `kind = DESTRUCTIVE`,
  `layout = HORIZONTAL`, `cancelButtonVariant = GHOST`, `confirmText = "Cancel upload"`,
  `cancelText = "Keep uploading"`. **Glyph note:** Figma draws `delete_forever`; `FoldioDialog`'s
  DESTRUCTIVE kind draws `Icons.Default.DeleteOutline`. Both are destructive-red trash glyphs —
  **accepted minor drift** (flagged); do NOT add a one-off glyph param unless audit flags it MAJOR.

### 5. Cancel-all confirm dialog — REUSE `FoldioDialog`
- **Figma:** `2652:14742`. Identical chrome to #4. Title **"Cancel all uploads?"**, body
  "{N} uploads on your other devices will stop. You can start them again later.", pills ghost
  **"Keep uploading"** + red **"Cancel all"**.
- **Reuse-vs-new:** **REUSE `FoldioDialog`** (same params as #4, different copy).

### 6. Snackbars — REUSE `FoldioSnackbar` / `FoldioSnackbarVisuals`
- **Success** (`2652:14763`): icon `check_circle` (green `#23c55e`) + "All active uploads
  cancelled" → `FoldioSnackbarKind.SUCCESS`. (Glyph note: Figma uses filled `check_circle`;
  `FoldioSnackbar` SUCCESS draws `Icons.Default.Check` tinted `extended.success` — accepted
  glyph drift, same as the existing `r5-2a-pending-tasks` snackbar-glyph normalisation item.)
- **Error** (`2652:14768` → `2652:14773`): "Couldn't cancel uploads" → `FoldioSnackbarKind.ERROR`
  (red `ErrorOutline`). **Figma authoring quirk:** the error snackbar reuses the `check_circle`
  glyph tinted red `#f24d4d` instead of a cancel/error glyph — that is a copy-paste artefact in
  the master, NOT the intended design. Implement with the standard ERROR kind (`ErrorOutline`,
  `colorScheme.error`); do **not** replicate the red check_circle. Flagged below.
- **Reuse-vs-new:** **REUSE** both kinds via `FoldioSnackbarVisuals(message, kind)` routed
  through the existing `FoldioScaffold` `snackbarContent` slot + `ObserveAsEvents`. Zero new atoms.

---

## New tokens / variants needed

1. **`ProgressBarKind.WARNING` (amber) on `FoldioProgressBar`** — REQUIRED for the Storage-full
   quota bar (fill `extended.warning #f5a623`). `FoldioProgressBar` today only supports
   `DEFAULT` (primary) and `CRITICAL` (error). Add a third `WARNING` kind whose indicator =
   `MaterialTheme.colorScheme.extended.warning`. The token (`extended.warning`) **already
   exists** — only the enum branch is missing. (The session-row bar uses the existing DEFAULT
   primary fill, so this variant is only for the dialog quota bar.)

   *Do NOT invent a new color* — `extended.warning` is the canonical amber. This is a one-line
   `when` branch, not a token.

2. **No new color tokens.** Every hex in all 6 frames resolves to an existing
   `colorScheme.*` / `colorScheme.extended.*` value (table above). The session-row device tile
   `#1d2a44` plate / `#7fb0ff` glyph is a primary-blue-tinted plate; the dev should render it as
   `colorScheme.primary.copy(alpha = 0.18f)` plate + `colorScheme.primary` glyph (matches the
   `FoldioVersionRow` CURRENT plate pattern). If the exact Figma hex is wanted, it is an
   inline literal in the new atom (same accepted-drift pattern as `FoldioStorageCard`'s
   `#1d2a44`-family plate literals) — **not** a promoted token (single consumer).

---

## Flagged design deviations (for Phase-6 audit awareness)

| # | Item | Disposition |
|---|---|---|
| F1 | Mono captions (JetBrains Mono in Figma) render in Inter `labelSmall` | Accepted — theme is Inter-only; same call as versioning cache |
| F2 | Error snackbar in Figma uses red `check_circle` glyph | Figma authoring artefact — implement standard ERROR `ErrorOutline`; do not copy |
| F3 | Confirm-dialog glyph `delete_forever` vs DS `DeleteOutline` | Accepted minor glyph drift (both destructive trash) |
| F4 | Success snackbar `check_circle` vs DS `Check` | Accepted glyph drift; ties into existing `r5-2a` snackbar-glyph normalisation backlog |
| F5 | Device-tile plate hex `#1d2a44`/`#7fb0ff` | Render as `primary @ 0.18α` plate + primary glyph, OR inline literal (single consumer) — not a new token |

---

## DS component decisions summary

| Component | Decision | Reuses |
|---|---|---|
| Storage-full dialog | **NEW** `FoldioStorageFullDialog` | FoldioPrimaryButton, FoldioGhostButton, FoldioProgressBar(+WARNING), dialogShape |
| Active-uploads sheet | **NEW** `FoldioActiveUploadsSheet` (wraps ModalBottomSheet) | ModalBottomSheet chrome, FoldioDestructiveButton |
| Device session row | **NEW** `FoldioActiveUploadSessionRow` | FoldioProgressBar (primary), device-glyph mapping |
| Cancel-one confirm | **REUSE** `FoldioDialog` (DESTRUCTIVE/HORIZONTAL/GHOST) | — |
| Cancel-all confirm | **REUSE** `FoldioDialog` (DESTRUCTIVE/HORIZONTAL/GHOST) | — |
| Success + error snackbars | **REUSE** `FoldioSnackbar(Visuals)` SUCCESS/ERROR | — |

**Net new DS atoms: 3** (1 dialog, 1 sheet, 1 row) + **1 enum branch** (`ProgressBarKind.WARNING`).
**Net new color tokens: 0.**

## goldens
_(none recorded yet — presentation-dev records `@PreviewTest` goldens for the 3 new atoms +
the two `FoldioDialog` configs in Phase 3; this block is filled then for the Phase-6 three-way audit.)_
```yaml
goldens:
  - state: "Storage-full dialog (reclaimable)"
    figmaNode: "2661:14781"
    figmaScreenshot: null
    composeGolden: null
  - state: "Active-uploads sheet (3 devices)"
    figmaNode: "2655:14777"
    figmaScreenshot: null
    composeGolden: null
  - state: "Session row (uploading 60%)"
    figmaNode: "2660:14763"
    figmaScreenshot: null
    composeGolden: null
  - state: "Cancel-one confirm"
    figmaNode: "2652:14721"
    figmaScreenshot: null
    composeGolden: null
  - state: "Cancel-all confirm"
    figmaNode: "2652:14742"
    figmaScreenshot: null
    composeGolden: null
  - state: "Success snackbar"
    figmaNode: "2652:14763"
    figmaScreenshot: null
    composeGolden: null
  - state: "Error snackbar"
    figmaNode: "2652:14768"
    figmaScreenshot: null
    composeGolden: null
```
