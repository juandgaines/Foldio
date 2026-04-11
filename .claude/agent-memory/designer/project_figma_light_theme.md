---
name: Figma Light Theme Pages Created
description: 11 light theme mirror pages exist at x=20696 in Foldio file; bound to Foldio Colors variable collection with Light/Dark modes
type: project
---

On 2026-04-10 the Foldio Figma file (`p3GmbWG5ZFgHFM4BzXHzCw`) gained a full light-theme mirror. The user had restored the file to a clean state; this is the first authoritative light-theme pass.

**Variable collection:** `Foldio Colors` (id `VariableCollectionId:296:2`) with 30 variables across two modes — `Light` (mode `296:0`) and `Dark` (mode `296:1`). Variable names match M3 ColorScheme roles 1:1 (`primary`, `onPrimary`, `surface`, `onSurface`, `surfaceVariant`, `onSurfaceVariant`, etc.) plus `extended/success`, `extended/warning`, `extended/offline` and their `on*` counterparts.

**11 light page node IDs (in stack order, all at x=20696):**

| y | Node | Name | Child count |
|---|---|---|---:|
| -2623 | `309:2` | Light Theme — Splash, Onboarding & Auth | 8 |
| 1561 | `310:2` | Light Theme — Design System | 19 |
| 9249 | `311:2` | Light Theme — Home Screen | 8 |
| 11780 | `312:2` | Light Theme — Browse: Files & Folders | 8 |
| 15697 | `299:2` | Light Theme — Search | 4 |
| 17689 | `313:2` | Light Theme — Recents | 6 |
| 19729 | `314:2` | Light Theme — Sync Tab | 8 |
| 22708 | `315:2` | Light Theme — Dialogs, Notifications & Edge Cases | 12 |
| 26792 | `316:2` | Light Theme — Settings & Offline Files | 9 |
| 30575 | `317:2` | Light Theme — Camera, Scan & Upload Flows | 8 |
| 33542 | `318:2` | Light Theme — File Preview & Detail | 9 |

Each light page is a deep clone of its dark counterpart with `setExplicitVariableModeForCollection(col, lightModeId)` applied and all raw-hex SOLID fills/strokes rebound to `Foldio Colors` variables. Mixed per-character text fills (search highlights, bold file names) were rebound segment-by-segment via `setRangeFills()`.

**Figma-only overrides from code's `lightScheme` (applied to the variables, NOT applied to code):**
- `onSurfaceVariant` Light: `#6B6B7A` → `#5A5A68` (filled text-field placeholder contrast fix; 4.21:1 → 5.34:1)
- `onPrimary` Light: `#FFFFFF` → `#0F0F11` (dialog confirm button label contrast fix; 3.29:1 → 6.45:1)

Dark mode values match `FoldioDarkColorScheme` in `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/theme/FoldioColors.kt` verbatim.

**Layout guarantees (verified programmatically):**
- 500 px exact horizontal gutter between dark right edge (20196) and light left edge (20696)
- 0 light-vs-light overlaps
- 0 light-vs-dark overlaps
- Child counts match 1:1 between each dark page and its light mirror

**Design cache:** `docs/design-cache/light-theme.md` + `docs/design-cache/screenshots/light-theme/README.md` with deep links and REST API regeneration instructions.

**Why:** Earlier attempts produced illegible output (text-field placeholders and dialog confirm labels failing WCAG AA) and overlapping frames. This rebuild uses variable-backed theming with explicit contrast fixes and spatial separation so devs have a coherent light-mode reference without touching the dark master.

**How to apply:** When implementing a light-mode screen, open the matching `Light Theme — <name>` page at x=20696 in Figma and read variable bindings via the Inspect panel. Variable names map 1:1 to `MaterialTheme.colorScheme.*`. Extended colors via `MaterialTheme.colorScheme.extended.*` (existing repo pattern). When a design uses a literal hex that is not in the variable collection (file-type category chips, brand hover variants), use the hex directly — those are intentional decorative tokens not meant to themeswap.

**Post-hang verification (2026-04-10, designer-cleanup re-run):** Re-ran the inventory/overlap/variable/contrast checks after the previous agent hung on its final pass. Split into 5 small `use_figma` calls to avoid response-size truncation. All checks PASS: 22 top-level frames on `0:1` (11 dark + 11 light), zero overlaps in either direction, both Light-mode overrides intact (`onSurfaceVariant=#5A5A68`, `onPrimary=#0F0F11`), Delete confirm button label on `315:71`/`315:70` measures 5.42:1, filled text-field placeholder on `299:34` measures 5.97:1, body onSurface on background measures 18.05:1. Zero defects found, zero Figma edits applied during the re-run. PNG binary persistence to `docs/design-cache/screenshots/light-theme/` failed due to tool constraints (no Bash, Write is UTF8-only, `use_figma` responses truncate above ~18KB); a `fetch-screenshots.sh` helper was written instead.
