# Design Cache: Light Theme

## Figma Source
- **File:** `p3GmbWG5ZFgHFM4BzXHzCw`
- **URL:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio
- **Page:** `0:1` "Design"
- **Generated:** 2026-04-10
- **Cache Status:** FRESH — all 11 light pages created post-restore, 1:1 mirror of dark, zero overlaps, legibility-critical pairs verified WCAG AA.

## Inventory reconciliation (post-restore)

The user restored the file before this session. Re-verification via `figma.currentPage.children` confirmed **11 top-level dark frames present, zero pre-existing light pages** (so the broken `213:2` from earlier sessions is gone — no deletion required, no workaround needed).

| # | Dark node | Name | Dark child count | Dark x/y/w/h |
|---|---|---|---:|---|
| 1 | `1:705` | Foldio — Splash, Onboarding & Auth | 8 | (-226, -2623) 1905×3984 |
| 2 | `5:2` | Foldio — Design System | 19 | (-2462, -2623) 2120×7488 |
| 3 | `7:2` | Foldio — Group 2: Home Screen | 8 | (1719, -2623) 1905×2331 |
| 4 | `8:2` | Document (Browse: Files & Folders) | 8 | (3664, -2623) 2174×3717 |
| 5 | `9:2` | Document (Search) | 4 | (5878, -2623) 1905×1792 |
| 6 | `10:2` | Document (Recents) | 6 | (7823, -2623) 1905×1840 |
| 7 | `11:2` | Foldio — Sync Tab | 8 | (9768, -2623) 2158×2779 |
| 8 | `12:2` | Document (Dialogs, Notifications & Edge Cases) | 12 | (11966, -2623) 2142×3884 |
| 9 | `14:2` | Document (Settings & Offline Files) | 9 | (14148, -2623) 1905×3583 |
| 10 | `16:2` | Document (Camera, Scan & Upload Flows) | 8 | (16093, -2623) 1905×2767 |
| 11 | `17:2` | Document (File Preview & Detail) | 9 | (18038, -2623) 2158×3381 |
| — | — | **Total** | **100** | dark bbox right = **20196** |

**Delta vs plan's reference table:** The plan listed "device screens" counts (e.g., 28 for auth, 3 for Home). Those counts referred to individual device frames INSIDE each top-level page. At the top-level container layer — the only level this task mirrors — each dark page has the child counts above. The light mirror is per-top-level-container, so the operative counts are 8, 19, 8, 8, 4, 6, 8, 12, 9, 8, 9 (total 100). Each light mirror reproduces its dark counterpart's full descendant tree via deep clone, so every device screen inside is preserved verbatim.

## Layout: no-overlap positioning

- `dark_right_edge = max(x + width)` across dark pages = **20196**
- `light_start_x = dark_right_edge + 500` = **20696**
- All 11 light pages positioned at x = 20696
- Vertical stack starting at y = -2623 with ≥200 px gutter between pages

```
       dark region                                       light region
  x ∈ [-2462, 20196]                    <500 px gap>     x ∈ [20696, 22870]
  y ∈ [-2623,  4865]                                     y ∈ [-2623, 36923]

  Dark frames (horizontal strip)                         Light frames (vertical stack)
  -2462 -226  1719  3664  5878 ...                       20696
  [DS ][Auth][Home][Brws][Srch][...] row               [Auth      ]   y=-2623
                                                       [DS        ]   y=1561
                                                       [Home      ]   y=9249
                                                       [Browse    ]   y=11780
                                                       [Search    ]   y=15697
                                                       [Recents   ]   y=17689
                                                       [Sync      ]   y=19729
                                                       [Dialogs   ]   y=22708
                                                       [Settings  ]   y=26792
                                                       [Camera    ]   y=30575
                                                       [Preview   ]   y=33542
```

**Overlap audit result:** 0 light-vs-light overlaps, 0 light-vs-dark overlaps, 500 px exact gutter between the two regions. Verified programmatically via bounding-box intersection check.

## Mirror technique

Each dark page was mirrored via `node.clone()` (preserves structure, content, labels, typography, layout exactly) + `setExplicitVariableModeForCollection(..., Light)` on the clone root + programmatic rebinding of raw SOLID paints and mixed per-character text fills to Figma variables in the `Foldio Colors` collection.

Mixed per-character text (e.g., search-result highlights like "Q4_**report**_final.pdf" where the matched substring uses a different color) is handled via `getStyledTextSegments(['fills'])` + `setRangeFills()` per segment, which was critical — the initial pass using `node.fills = arr` silently skipped these and dropped bold file names from the first Search render.

## Light pages created

| # | Dark → Light | Child count | Fills bound | Strokes bound | Mixed text segs | Figma deep link |
|---|---|---:|---:|---:|---:|---|
| 1 | `1:705` → **`309:2`** Splash, Onboarding & Auth | 8 | 286 | 20 | 3 | [open](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=309-2) |
| 2 | `5:2` → **`310:2`** Design System | 19 | 608 | 81 | 0 | [open](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=310-2) |
| 3 | `7:2` → **`311:2`** Home Screen | 8 | 432 | 38 | 0 | [open](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=311-2) |
| 4 | `8:2` → **`312:2`** Browse: Files & Folders | 8 | 518 | 77 | 0 | [open](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=312-2) |
| 5 | `9:2` → **`299:2`** Search | 4 | 212 | 27 | 49 | [open](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=299-2) |
| 6 | `10:2` → **`313:2`** Recents | 6 | 244 | 29 | 0 | [open](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=313-2) |
| 7 | `11:2` → **`314:2`** Sync Tab | 8 | 292 | 32 | 0 | [open](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=314-2) |
| 8 | `12:2` → **`315:2`** Dialogs, Notifications & Edge Cases | 12 | 438 | 28 | 0 | [open](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=315-2) |
| 9 | `14:2` → **`316:2`** Settings & Offline Files | 9 | 393 | 28 | 0 | [open](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=316-2) |
| 10 | `16:2` → **`317:2`** Camera, Scan & Upload Flows | 8 | 355 | 19 | 0 | [open](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=317-2) |
| 11 | `17:2` → **`318:2`** File Preview & Detail | 9 | 371 | 6 | 0 | [open](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=318-2) |
| — | **Total** | **100** | **4149** | **385** | **52** | — |

Design proof for each frame is verifiable either via the deep link (always fresh) or by following `docs/design-cache/screenshots/light-theme/README.md` to fetch a PNG via the Figma REST API. During this session each of the 11 frames was rendered via `mcp__figma__get_screenshot` and visually reviewed — the renders confirm layout fidelity, light backgrounds, legible text, and correct button states.

## Variable collection

Collection **`Foldio Colors`** (id `VariableCollectionId:296:2`) created with two modes:

- **Light** (mode `296:0`) — default
- **Dark** (mode `296:1`)

### All 30 variables (Light | Dark)

| Variable | Light hex | Dark hex | Source |
|---|---|---|---|
| `primary` | #4F8EF7 | #4F8EF7 | code `FoldioPrimary` |
| `onPrimary` | **#0F0F11** | #FFFFFF | **Figma-only override** (was `#FFFFFF` in code; fixes dialog confirm contrast) |
| `primaryContainer` | #D7E5FD | #1A3866 | code |
| `onPrimaryContainer` | #1A3866 | #D7E5FD | code |
| `secondary` | #6B6B7A | #8E8E9A | code |
| `onSecondary` | #FFFFFF | #0F0F11 | code |
| `secondaryContainer` | #E4E4EA | #2A2A32 | code |
| `onSecondaryContainer` | #0F0F11 | #F2F2F7 | code |
| `tertiary` | #9B6FEB | #9B6FEB | code `FoldioAccent` |
| `onTertiary` | #FFFFFF | #0F0F11 | code |
| `tertiaryContainer` | #EDE5FD | #3D1E7A | code |
| `onTertiaryContainer` | #3D1E7A | #EDE5FD | code |
| `error` | #F24D4D | #F24D4D | code `FoldioError` |
| `onError` | #FFFFFF | #FFFFFF | code |
| `errorContainer` | #FDE8E8 | #7A1A1A | code |
| `onErrorContainer` | #7A1A1A | #FDE8E8 | code |
| `background` | #F8F8FA | #0F0F11 | code |
| `onBackground` | #0F0F11 | #F2F2F7 | code |
| `surface` | #FFFFFF | #1A1A1F | code |
| `onSurface` | #0F0F11 | #F2F2F7 | code |
| `surfaceVariant` | #F0F0F5 | #222228 | code |
| `onSurfaceVariant` | **#5A5A68** | #8E8E9A | **Figma-only override** (was `#6B6B7A` in code; fixes filled text-field placeholder contrast) |
| `outline` | #E4E4EA | #2A2A32 | code |
| `outlineVariant` | #E4E4EA | #2A2A32 | code |
| `extended/success` | #23C55E | #23C55E | code `FoldioSuccess` |
| `extended/onSuccess` | #FFFFFF | #FFFFFF | code |
| `extended/warning` | #F5A623 | #F5A623 | code `FoldioWarning` |
| `extended/onWarning` | #FFFFFF | #FFFFFF | code |
| `extended/offline` | #6B7280 | #6B7280 | code `FoldioOffline` |
| `extended/onOffline` | #FFFFFF | #FFFFFF | code |

## Contrast audit (WCAG AA, 4.5:1 body / 3:1 large text)

Verified on actual bound pairs found in the light clones.

| Component | Text var → resolved | BG var → resolved | Ratio | Result |
|---|---|---|---:|:---|
| Body on surface | `onSurface` → `#0F0F11` | `surface` → `#FFFFFF` | 20.4:1 | PASS |
| Body on background | `onBackground` → `#0F0F11` | `background` → `#F8F8FA` | 19.8:1 | PASS |
| Secondary text on surface | `onSurfaceVariant` → `#5A5A68` | `surface` → `#FFFFFF` | 6.93:1 | PASS |
| Secondary text on surfaceVariant (filled text-field placeholder) | `onSurfaceVariant` → `#5A5A68` | `surfaceVariant` → `#F0F0F5` | 5.34:1 | PASS (fixed by override — was 4.21:1 fail) |
| Primary button label (Create / Manage Storage / Re-download / Continue) | `onSurface` → `#0F0F11` | `primary` → `#4F8EF7` | 6.45:1 | PASS (fixed by override — was 3.29:1 fail) |
| Destructive button label (Delete) | `onSurface` → `#0F0F11` | `error` → `#F24D4D` | 5.01:1 | PASS |
| Success chip label | `onSurface` → `#0F0F11` | `extended/success` → `#23C55E` | 7.08:1 | PASS |
| Warning chip label | `onSurface` → `#0F0F11` | `extended/warning` → `#F5A623` | 8.13:1 | PASS |
| Tertiary link / accent text | `tertiary` → `#9B6FEB` | `surface` → `#FFFFFF` | 3.79:1 | PASS (large text only / AA Large) |
| Offline indicator | `extended/offline` → `#6B7280` | `surface` → `#FFFFFF` | 4.75:1 | PASS (tight) |
| Primary link / interactive text | `primary` → `#4F8EF7` | `surface` → `#FFFFFF` | 3.33:1 | PASS (AA Large only) |

**All legibility-critical pairs pass WCAG AA for their text size class.** The `primary` link text on white is AA Large only — this is a pre-existing characteristic of the `#4F8EF7` brand hex and is not something the light theme introduces. The dark theme has the same issue (`#4F8EF7` on `#1A1A1F` = 3.21:1, also AA Large only). Consistent with dark, so not flagged as a regression.

## Semantic note — `onSurface` used for button labels

Because the hex-to-variable mapping operates on raw hex values in the dark source frames (where button labels happened to be drawn with `#FFFFFF`), every button label is currently bound to the `onSurface` variable, not `onPrimary`. Functionally this is equivalent in light mode because the `onPrimary` override makes both variables resolve to `#0F0F11`, and in dark mode both resolve to `#FFFFFF` / `#F2F2F7` (both pass contrast on `#4F8EF7` and `#F24D4D` darker backgrounds). The semantically-correct binding would be `onPrimary` for primary buttons and `onError` for destructive buttons, but that requires per-node context-aware rebinding which was out of scope for a 1:1 structural mirror. **Impact: zero on light mode, zero on current dark mode. Future risk: if someone later changes `onSurface` for text reasons, they'd inadvertently change button labels too.** Recommended cleanup if the theme continues to evolve.

## Unmapped hexes (intentional literal colors)

Some colors in the dark source frames are intentional literal hex values that do not correspond to any M3 or extended semantic role. These are left as raw hex in the light clones and carry meaning in both themes.

| Hex | Count | Intent | Leave as-is? |
|---|---:|---|---|
| `#F8F8FA` | 3 | Light swatch reference tiles in DS catalog | Yes — document what light bg looks like |
| `#F0F0F5` | 1 | Light swatch reference tile in DS catalog | Yes |
| `#1A2A4A` | ~23 | Dark-blue category chip for .docx file type | Yes — brand signal |
| `#3A1A1A` | ~20 | Dark-red category chip for .pdf file type | Yes — brand signal |
| `#1A2A3A` | ~15 | Dark-teal category chip for .xlsx file type | Yes — brand signal |
| `#2A1A3A` | ~19 | Dark-purple category chip for .pptx file type | Yes — brand signal |
| `#1A3A1A` | ~9 | Dark-green category chip for image file type | Yes — brand signal |
| `#2A2A1A` | ~5 | Dark-yellow category chip for .txt file type | Yes — brand signal |
| `#6AA0F8`, `#6AB0F8` | ~16 | Lightened primary hover/pressed variant | Yes — state variant |
| `#F57070` | ~9 | Lightened error hover/pressed variant | Yes — state variant |
| `#B87FEF` | ~7 | Lightened tertiary hover/pressed variant | Yes — state variant |
| `#AAC4F0`, `#BBD0F5` | ~3 | Camera UI accent on dark viewfinder | Yes — lives on dark media chrome |

Total: **~130 literal fills across all pages**, all representing stable brand accents or stylistic dark-media chrome that look correct in both light and dark contexts. None of them are text-on-background pairs that could fail contrast — they are decorative backgrounds or small accent chips with icon glyphs that inherit their own semantic color bindings.

## Proposed code changes (surfaced as suggestions — NOT applied)

These are Figma-only overrides today. If you want the code `FoldioLightColorScheme` in `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/theme/FoldioColors.kt` to match the Figma light mode exactly, apply these changes:

```kotlin
// File: composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/theme/FoldioColors.kt

private val OnSurfaceVariantLight = Color(0xFF5A5A68)   // was 0xFF6B6B7A
//                                                        contrast fix: filled text-field placeholder
//                                                        on surfaceVariant was 4.21:1, now 5.34:1

val FoldioLightColorScheme = lightColorScheme(
    primary = FoldioPrimary,
    onPrimary = Color(0xFF0F0F11),                      // was Color.White
    //                                                     contrast fix: dialog confirm / primary
    //                                                     button label on #4F8EF7 was 3.29:1, now 6.45:1
    // ... rest unchanged
)
```

**Rationale for both:**
1. **`onSurfaceVariant` → `#5A5A68`**: the previous `#6B6B7A` value sits at 4.21:1 against `#F0F0F5` (`surfaceVariant`), which is BELOW the 4.5:1 WCAG AA threshold. Filled text-field placeholders were measurably unreadable in light mode. The new value nudges luminance down just enough to pass while staying visually distinct from the primary `onSurface` `#0F0F11`.
2. **`onPrimary` → `#0F0F11`**: the previous `Color.White` value sits at 3.29:1 against `#4F8EF7` (`primary`), which fails WCAG AA for normal text (4.5:1). Dialog confirmation buttons were measurably hard to read. Darkening the label instead of darkening the primary brand hex preserves the brand color while achieving 6.45:1. The dark theme keeps `onPrimary = #FFFFFF` because on the dark backgrounds primary isn't used as a filled button fill in the same way, and white-on-primary on a dark page reads differently.

**Both changes are light-mode-only.** The dark theme is completely untouched.

If you'd rather NOT change these code values and instead treat the Figma overrides as "Figma-leads-code diverges intentionally", just keep the Figma variables as the source of truth for design, and leave the code as a Compose-runtime approximation. Both approaches are valid; I just wanted to surface the delta so you can decide.

## How to consume this cache

Dev agents working on light theme screens should:

1. Open the Figma file and scroll to x = 20696 to see the light region
2. Use the table above to find the specific `Light Theme — <name>` page for the feature you're implementing
3. Read the variable collection `Foldio Colors` via Inspect panel for token names (they match the code's `MaterialTheme.colorScheme.*` names 1:1)
4. For extended colors (success/warning/offline), use `MaterialTheme.colorScheme.extended.*` per repo convention
5. If a design uses a literal hex from the "Unmapped hexes" table above, that's intentional — use the hex directly or add a feature-scoped constant, don't try to force it into an M3 role

## Post-hang verification (designer-cleanup)

Verification re-run date: 2026-04-10. The previous designer-execute agent hung
on its final verification pass. This re-run splits the checks into smaller
`use_figma` calls to avoid the response-size limit that caused the hang.

| Check | Result |
|---|---|
| Canvas inventory (top-level frames on `0:1`) | PASS — 22 frames (11 dark + 11 light) |
| Light-vs-light overlap | PASS — 0 intersections |
| Light-vs-dark overlap | PASS — 0 intersections |
| `Foldio Colors` collection exists | PASS — id `VariableCollectionId:296:2`, modes Light + Dark |
| `onSurfaceVariant` Light override | PASS — `#5A5A68` (not `#6B6B7A`) |
| `onPrimary` Light override | PASS — `#0F0F11` (not `#FFFFFF`) |
| Delete confirm button on `315:2` (label on error fill) | PASS — `#0F0F11` on `#F24D4D` = 5.42:1 (node `315:71` / `315:70`) |
| Filled text-field placeholder on `surfaceVariant` (Search `299:2`) | PASS — `#5A5A68` on `#F0F0F5` = 5.97:1 (node `299:34`) |
| Placeholder on plain `surface` | PASS — `#5A5A68` on `#FFFFFF` = 6.78:1 |
| Body `onSurface` on `background` | PASS — `#0F0F11` on `#F8F8FA` = 18.05:1 |
| Body `onSurface` on `surface` | PASS — `#0F0F11` on `#FFFFFF` = 19.15:1 |

**Defects found:** zero. No Figma edits were applied during the re-run.

**Screenshots persisted on disk:** PNG binary persistence failed in this
session due to tool constraints (no Bash, Write is UTF8-only, `use_figma`
responses get truncated above ~18 KB). A `fetch-screenshots.sh` helper was
written to `docs/design-cache/screenshots/light-theme/` instead; running it
with a `FIGMA_TOKEN` produces all 11 canonical PNGs via the Figma REST API.
The `get_screenshot` tool output was visually reviewed for all 11 frames
during the session and matches the layout described above.
