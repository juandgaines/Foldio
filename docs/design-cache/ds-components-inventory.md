# DS Components Inventory — Foldio

**Date:** 2026-05-07
**Figma file key:** `p3GmbWG5ZFgHFM4BzXHzCw`
**Page node ID:** `813:158`
**Page name in Figma:** `__ds-library-source__`
**Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=813-158
**Screenshot directory:** `docs/design-cache/ds-components-screenshots/`

---

## How devs should use this

1. **This file is ground truth.** It supersedes any prior `docs/design-cache/*.md`
   entries about DS components. Treat the previous design system cache (e.g.
   `docs/design-cache/design-system.md`) as stale until it has been re-derived
   from this inventory.
2. **Read this file first** before touching anything in
   `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/`.
   Match component name to file, scan declared variants/states, and check the
   Drift box.
3. **File mismatches as DSM tasks** through the agent team
   (`kmp-improvement-pipeline`), not as ad-hoc fixes inside feature branches.
   Drift in DS components ripples through every screen — coordinate the
   migration via a designated DSM PR.
4. **Feature-screen design caches will be regenerated next.** Auth, Home, Files
   browsing, Search, Recents, Sync, Edge cases, Settings, and Opening files
   each get their own dispatch after this inventory is approved. The features
   reuse the components in this file — do not redesign components when
   implementing screens.
5. **If the Figma frame for a component changes**, update both this file and
   `ds-components-summary.md`. The screenshots are short-lived; re-fetch via
   `mcp__figma__get_screenshot` using the container node IDs documented per
   component below.

### Token vocabulary observed across components

The Figma file does not currently publish variables for the DS page —
`get_variable_defs` returned empty for the page and for representative
components. Tokens below are extracted from the raw fills on each component's
master frame.

| Token role | Hex | Where seen |
|---|---|---|
| Primary brand / CTA | `#4F8EF7` | `button` Kind=Primary fill, `button` Kind=Secondary border + text |
| Surface (dark scheme, screen background equivalent) | `#1A1A1F` | `input-field` container background |
| Surface variant (elevated, dialog/snackbar bg) | `#222228` | `dialog` card background, `snackbar` background |
| Surface outline / divider | `#2A2A32` | `input-field` border |
| On-surface text (primary) | `#F2F2F7` | snackbar text, dialog title, ghost button label |
| On-surface text (secondary / placeholder / label) | `#8E8E9A` | input field placeholder, input label, dialog body |
| Success | `#23C55E` | snackbar Kind=Success icon |
| Warning | (resolves via Material-symbol fill on warning frames) | `inline-card` Kind=Warning, `dialog` Kind=Warning |
| Error / Destructive | `#F24D4D` | destructive button, dialog destructive icon, snackbar Kind=Error |
| Error tint (12% alpha) | `rgba(242,77,77,0.12)` | dialog destructive icon plate |
| Pure white | `#FFFFFF` | primary button text, destructive button text |
| Drop shadow (dialog) | `0px 8px 16px rgba(0,0,0,0.5)` | dialog card |
| Drop shadow (snackbar) | `0px 4px 8px rgba(0,0,0,0.35)` | snackbar |
| Radius — button | `12dp` | all button kinds |
| Radius — input | `12dp` | input-field |
| Radius — dialog card | `24dp` | dialog Kind=Destructive (and others) |
| Radius — destructive icon plate | `16dp` | dialog |
| Typography — button label | Inter Semi Bold 15 / line-height normal | all button kinds |
| Typography — input label | Inter Medium 12 / 0.48px tracking / uppercase | input-field label |
| Typography — input placeholder | Inter Regular 15 | input-field default |
| Typography — snackbar message | Inter Medium 14 | snackbar |
| Typography — dialog title | Inter Bold 17 | dialog title |
| Typography — dialog body | Inter Regular 13 / line-height 20.8px | dialog body |
| Density — button height | 48dp | all button kinds (default size) |
| Density — input field height | 48dp | input container |
| Density — XS button height | 22dp / 64dp wide | XS size variants |

The token names here are **observed** rather than adopted from a published
variable set. When migrating, map them to the existing `FoldioColors.kt` and
Material 3 `ColorScheme` slots — there is good alignment with what already
exists (see Drift box in each entry).

> **Light/dark coverage caveat.** Every component frame on this page is
> rendered in dark mode (background `#1A1A1F`, text `#F2F2F7`). The `toggle`
> component is the only one with explicit `Theme=Light` variants. This means
> the inventory is incomplete on the light-theme rendering of every component
> except `toggle`. Flag this as a **page-level pending designer task** before
> any DSM migration ships — or accept that the existing
> `FoldioLightColorScheme` mappings stay authoritative for light mode.

### Scope note

This inventory covers the DS components page only. Feature-screen regeneration
(Auth, Home, Files browsing, Search, Recents, Sync, Edge cases, Settings,
Opening files) is the **next-step dispatch** and is intentionally out of scope
here. Devs should not start screen-level work against the new Figma until that
dispatch lands.

---

## Inventory

Components are listed in the order they appear vertically on the Figma page
(top → bottom). Screenshot filenames are relative to
`docs/design-cache/ds-components-screenshots/`.

### Categories (TL;DR)

- **Buttons & toggles:** button, toggle, tab-toggle, sort-direction-toggle,
  scope-chips, sort-chips, filter-checkboxes, radio-options
- **Inputs & rows:** input-field, password-rule-row, version-cell, version-row,
  list-section-header, recent-searches
- **Surfaces (cards/sheets/dialogs):** inline-card, dialog, rename-dialog,
  name-collision-dialog, item-actions-sheet, version-actions-sheet,
  sort-filter-sheet, storage-card, grid-card, push-notification
- **Navigation:** nav (drawer/bottom/rail), nav-bar/BottomBar·Labeled,
  app-bar/brand, app-bar/browse, breadcrumb, folder-tree-drawer, folder-picker
- **Feedback / status:** snackbar, empty-state, skeleton, pagination-footer,
  pull-to-refresh, encryption-status, ongoing-operations-pill, connection-pin,
  storage-indicator, sync-badge, progress-bar
- **Lists & list items:** file-list-item · v2, search-list-item, file-icon,
  sort-filter-summary
- **Floating actions:** fab

---

### password-rule-row
- **Figma node:** `813:222` (frame) — variants `813:179`, `813:200`, `813:221`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=813-222
- **Category:** Inputs & rows
- **Variants/states:** `State=Unmet`, `State=Partial`, `State=Met` (3 states)
- **Tokens used:** dark-theme surface; success token for `Met`; muted text for
  `Unmet`; partial likely warning token
- **Structural notes:** single row, leading status icon + label text
- **Screenshot:** `password-rule-row.png`
- **Code mapping:** `composeApp/.../components/FoldioPasswordRulesChecklist.kt`
- **Drift:** unknown — existing component named "Checklist" suggests it
  manages a list of rule rows rather than a single row. Need to confirm whether
  the Compose API exposes per-row state mapping for the three states defined
  here. Flag for verification.

### fab
- **Figma node:** `813:265`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=813-265
- **Category:** Floating actions
- **Variants/states:** `State=Collapsed` (56×56), `State=Expanded` (177×315),
  `State=ExpandedMvp` (177×168) — 3 states
- **Structural notes:** Collapsed = circular FAB. Expanded variants reveal a
  vertical action menu attached to the FAB. `ExpandedMvp` is the smaller,
  shipping-now subset.
- **Screenshot:** `fab.png`
- **Code mapping:** `composeApp/.../components/FoldioFab.kt`
- **Drift:** likely yes — existing `FoldioFab` typically renders the collapsed
  state only. Need to confirm whether the expanded mini-menu is implemented or
  is achieved by a separate ad-hoc component on a screen. **Flag.**

### inline-card
- **Figma node:** `813:293`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=813-293
- **Category:** Surfaces
- **Variants/states:** `Kind=Warning`, `Kind=Info`, `Kind=Error` (3 kinds)
- **Structural notes:** 320×64 each. Leading icon + message + optional CTA.
- **Screenshot:** `inline-card.png`
- **Code mapping:** `composeApp/.../components/FoldioInlineErrorBanner.kt`
- **Drift:** likely yes — existing component is named "ErrorBanner" (singular
  Error semantics). Figma defines three kinds (Warning / Info / Error). Either
  rename to `FoldioInlineCard` with `kind` parameter or add sibling components.
  **Flag.**

### empty-state
- **Figma node:** `813:324`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=813-324
- **Category:** Feedback / status
- **Variants/states:** `Scenario=EmptyFolder`, `Scenario=NoResults`,
  `Scenario=UpToDate`, `Scenario=NoRecent`, `Scenario=NoOffline` (5 scenarios)
- **Structural notes:** 240×160 each. Illustration + title + body + optional
  CTA, scenario-specific copy.
- **Screenshot:** `empty-state.png`
- **Code mapping:** `composeApp/.../components/FoldioStateComponents.kt`
  (likely contains EmptyState builder)
- **Drift:** unknown — confirm five named scenarios are wired through the
  existing API. The previous `design-system.md` cache only catalogued
  EmptyFolder + NoResults. **Flag.**

### toggle
- **Figma node:** `816:190`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=816-190
- **Category:** Buttons & toggles (also used for theme switches)
- **Variants/states:** `State=Off, Theme=Dark`, `State=On, Theme=Dark`,
  `State=Off, Theme=Light`, `State=On, Theme=Light` (4 = 2×2)
- **Structural notes:** 180×44. **This is the only component on the page that
  declares an explicit Theme=Light variant** — confirms intent that all other
  components inherit the light theme via Material 3 mapping rather than
  redesigned mockups.
- **Screenshot:** `toggle.png`
- **Code mapping:** **NEW — needs implementation.** The repo has
  `FoldioSegmentedToggle.kt` (segmented control), not a binary on/off toggle.
  Either a Material 3 `Switch` wrapper has not been added yet, or it lives
  inside settings code rather than DS. **Flag.**

### button
- **Figma node:** `817:198` (container) — 16 symbol variants
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=817-198
- **Category:** Buttons & toggles
- **Variants/states:** declared as `Kind` × `State` × `Size`:
  - **Kind:** `Primary`, `Secondary`, `Ghost`, `Destructive` (4)
  - **State (Default size):** `Default`, `Loading`, `Disabled` (3 each → 12)
  - **Size:** `Default`, `XS` (XS adds 4 more — one Default state per Kind)
  - Total: 16 declared variants
- **Tokens used:**
  - Primary: bg `#4F8EF7`, label white, padding `24/15`, radius `12dp`,
    Inter Semi Bold 15
  - Secondary: 1.5dp border `#4F8EF7`, label `#4F8EF7`, transparent bg
  - Ghost: no bg, no border, label `#F2F2F7`
  - Destructive: bg `#F24D4D`, label white
  - All Default size: 48dp height, 160dp width, 12dp radius
  - XS size: 22dp height, 64dp width
- **Structural notes:** Default and Loading and Disabled each render the same
  base shell — Loading swaps the label for a spinner, Disabled lowers opacity.
- **Screenshot:** `button.png`
- **Code mapping:** `composeApp/.../components/FoldioButtons.kt` —
  `FoldioPrimaryButton`, `FoldioSecondaryButton`, `FoldioDestructiveButton`
- **Drift:** **YES (CRITICAL).**
  - **Missing kind:** Ghost button (`FoldioGhostButton`) is not implemented.
  - **Missing size:** XS size is not implemented for any kind.
  - **Loading state:** existing primary supports `isLoading`. Need to verify
    secondary, ghost, and destructive expose the same.
  - **Disabled colors:** existing `FoldioPrimaryButton` overrides Material's
    default `disabledContainerColor` to `primary @ 0.4`, with code comment
    "See delta cross-cutting #5". Confirm Figma's disabled rendering matches —
    look at the disabled sub-frames of `817:167`, `817:177`, `817:187`,
    `817:197` if a future audit needs ground truth.

### input-field
- **Figma node:** `819:220`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=819-220
- **Category:** Inputs & rows
- **Variants/states:** declared as `State` × `Kind`:
  - **Kind=Text:** `State=Default`, `Focused`, `Filled`, `Error`, `Disabled` (5)
  - **Kind=Password:** `State=Default`, `Focused`, `Error` (3)
  - Total: 8 declared variants
- **Tokens used:** label `#8E8E9A` Inter Medium 12 0.48px tracking uppercase;
  container `#1A1A1F` bg, `#2A2A32` border, 12dp radius, 48dp height; placeholder
  `#8E8E9A` Inter Regular 15
- **Structural notes:** label sits above container (28.5dp gap). Container has
  17dp horizontal padding, 1dp top/bottom. Password kind adds a trailing
  visibility toggle slot (likely; not directly extracted from the master Default
  but present on the dedicated password sub-frames).
- **Screenshot:** `input-field.png`
- **Code mapping:** `composeApp/.../components/FoldioTextFields.kt`
- **Drift:** unknown — verify the existing API exposes all five Text states
  (Default / Focused / Filled / Error / Disabled) and the three Password
  states. The Filled state — visually distinct from Default — is easy to
  collapse into "Default with a value". **Flag if Filled has a different
  border treatment than Default.**

### snackbar
- **Figma node:** `820:192`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=820-192
- **Category:** Feedback / status
- **Variants/states:** `Kind=Success`, `Kind=Reconnect`, `Kind=Error`,
  `Kind=Info`, `Kind=Move`, `Kind=BulkPartial` (6 kinds)
- **Tokens used:** bg `#222228`, drop-shadow `0 4 8 rgba(0,0,0,0.35)`, 12dp
  radius, 360×48, 16dp horizontal padding, 10dp gap; success icon `#23C55E`
  (Material Symbols `check_circle`); message Inter Medium 14 `#F2F2F7`
- **Structural notes:** leading 18dp icon + flex message. Kinds with action
  (Reconnect, Error, Move, BulkPartial) presumably add a trailing CTA slot.
- **Screenshot:** `snackbar.png`
- **Code mapping:** likely uses Material 3 `Snackbar`/`SnackbarHost`. No
  dedicated DS file found by name — `FoldioStateComponents.kt` may host it.
  Otherwise **NEW — needs `FoldioSnackbar`** wrapping with the 6 kinds.
  **Flag.**

### dialog
- **Figma node:** `820:244`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=820-244
- **Category:** Surfaces (modals)
- **Variants/states:** declared as `Kind` × `Layout`:
  - **Kind:** `Destructive`, `Warning`, `Info`, `ResolveEditEdit`,
    `ResolveDeletedElsewhere` (5)
  - **Layout:** `Horizontal` (5 variants), `Stacked` (3 variants —
    Destructive/Warning/Info)
  - Total: 8 declared variants
- **Tokens used:** card bg `#222228`, drop-shadow `0 8 16 rgba(0,0,0,0.5)`,
  24dp radius, 340dp wide; icon plate (Destructive) `rgba(242,77,77,0.12)` 16dp
  radius 52×52; title Inter Bold 17 `#F2F2F7`; body Inter Regular 13 line-height
  20.8 `#8E8E9A`; action row 48dp tall with 10dp gap, dual 141dp buttons in
  Horizontal layout
- **Structural notes:** Horizontal puts both buttons side by side; Stacked
  stacks them vertically. The two **Resolve\*** kinds are conflict-resolution
  modals specific to Wave 5 (versioning/conflict).
- **Screenshot:** `dialog.png`
- **Code mapping:** `composeApp/.../components/FoldioDialog.kt`
- **Drift:** likely yes —
  - Confirm the existing `FoldioDialog` exposes the three primary kinds
    (Destructive / Warning / Info) plus the two **Resolve\*** kinds, and the
    Stacked layout option.
  - The **ResolveEditEdit** and **ResolveDeletedElsewhere** kinds may not yet
    exist in code — Wave 5 hasn't shipped.
  - **Flag** for cross-check before Wave 5 starts.

### tab-toggle
- **Figma node:** `824:259` (single symbol)
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=824-259
- **Category:** Buttons & toggles
- **Variants/states:** single state captured (no further variants on this node)
- **Structural notes:** 240×45 segmented-toggle pill
- **Screenshot:** `tab-toggle.png`
- **Code mapping:** `composeApp/.../components/FoldioSegmentedToggle.kt`
- **Drift:** unknown — likely matches `FoldioSegmentedToggle`. Verify width and
  selected/unselected styling.

### sort-chips
- **Figma node:** `825:251`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=825-251
- **Category:** Buttons & toggles (filter chips)
- **Variants/states:** single symbol; likely a horizontal row of chips
- **Structural notes:** 1992 wide × 31.5 tall — horizontal row of options
- **Screenshot:** `sort-chips.png`
- **Code mapping:** **NEW — needs implementation** in DS. Currently sort/filter
  UI lives inside `feature/file-management/.../presentation/...` ad-hoc.

### sort-direction-toggle
- **Figma node:** `825:257`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=825-257
- **Category:** Buttons & toggles
- **Variants/states:** single symbol
- **Structural notes:** 1992 wide × 31.5 tall
- **Screenshot:** `sort-direction-toggle.png`
- **Code mapping:** **NEW — needs implementation.**

### filter-checkboxes
- **Figma node:** `825:271`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=825-271
- **Category:** Inputs / forms
- **Variants/states:** single symbol; unfolded list of checkbox rows
- **Structural notes:** 1992 wide × 468 tall
- **Screenshot:** `filter-checkboxes.png`
- **Code mapping:** likely Material 3 `Checkbox` rows; **NEW — needs DS
  wrapper** if the project wants a uniform `FoldioCheckboxRow`.

### radio-options
- **Figma node:** `825:281`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=825-281
- **Category:** Inputs / forms
- **Variants/states:** single symbol
- **Structural notes:** 1992 wide × 468 tall
- **Screenshot:** `radio-options.png`
- **Code mapping:** likely Material 3 `RadioButton` rows; **NEW — needs DS
  wrapper** if a uniform component is desired.

### storage-card
- **Figma node:** `828:294`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=828-294
- **Category:** Surfaces
- **Variants/states:** declared as `Layout` × `Sync`:
  - **Layout=Row:** Sync=`Synced`, `Syncing`, `Offline` (3)
  - **Layout=Column:** Sync=`Synced`, `Syncing`, `Offline` (3)
  - Total: 6 declared variants
- **Structural notes:** Row variant 362×105 (compact); Column variant 260×262
  (tall card form factor for empty/dashboard slots).
- **Screenshot:** `storage-card.png`
- **Code mapping:** likely linked to `StorageIndicator.kt` plus a higher-level
  card. **Flag.** Storage UI lives in `feature/file-management` or the planned
  Wave 6 settings/storage step.

### storage-indicator
- **Figma node:** `838:316`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=838-316
- **Category:** Feedback / status
- **Variants/states:** declared as `State` × `Size`:
  - **State:** `Normal`, `Warning`, `Critical`, `Offline` (4)
  - **Size:** `Compact` (40×40), `Full` (200×40)
  - Total: 8 declared variants
- **Screenshot:** `storage-indicator.png`
- **Code mapping:** `composeApp/.../components/StorageIndicator.kt`
- **Drift:** unknown — verify the existing component covers all four states
  (Normal/Warning/Critical/Offline) and both sizes. **Flag.**

### app-bar / brand
- **Figma node:** `925:203` (single symbol)
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=925-203
- **Category:** Navigation
- **Variants/states:** single symbol
- **Structural notes:** 390×56. Brand-only top bar (logo / wordmark).
- **Screenshot:** `app-bar-brand.png`
- **Code mapping:** likely lives in `FoldioScaffold.kt` or a sibling helper;
  **NEW — needs dedicated DS component** if not yet extracted.

### nav-bar / BottomBar · Labeled
- **Figma node:** `971:399` (single symbol)
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=971-399
- **Category:** Navigation
- **Variants/states:** single symbol; full container variants live in `nav`
  (`1052:763`)
- **Structural notes:** 390×78 standalone preview. The `nav` frame below has
  the variant matrix.
- **Screenshot:** `nav-bar-bottom-labeled.png`
- **Code mapping:** Material 3 `NavigationBar`; the project's bottom bar lives
  in `App.kt` (per memory: root layout = Column with `FoldioBottomBar`).
- **Drift:** **YES.** Codebase comment in memory says "FoldioBottomBar" —
  confirm it exists as a DS component with sync-dot variants. The `nav`
  container declares `SyncDot=None/Syncing/Failed` for both BottomBar and
  Drawer/Rail. If the implementation lacks the sync-dot overlay, that's a gap.

### file-icon
- **Figma node:** `995:481`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=995-481
- **Category:** Lists & list items
- **Variants/states:** `FileType=Image, Video, PDF, Document, Archive, Code,
  Audio, Generic, Folder` (9 file types)
- **Structural notes:** 48×48 each
- **Screenshot:** `file-icon.png`
- **Code mapping:** `composeApp/.../components/FileTypeIcon.kt` plus
  `FileTypeStyle.kt`
- **Drift:** unknown — confirm all 9 types map. Audit memory mentioned
  prior coverage. **Flag** if any type is missing.

### sync-badge
- **Figma node:** `1001:472`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1001-472
- **Category:** Feedback / status (badge)
- **Variants/states:** `Sync=Synced, Available, Unavailable, Syncing, Uploading,
  UploadQueued, Error, Conflict, Downloading, DownloadFailed, DownloadQueued,
  PartiallyOffline` (12 states)
- **Structural notes:** 20×20 each
- **Screenshot:** `sync-badge.png`
- **Code mapping:** `composeApp/.../components/SyncStatus.kt` and
  `SyncStatusIndicator.kt`
- **Drift:** **likely YES.** Wave 3 shipped sync UI but the Figma badge defines
  12 states — confirm the existing enum / `SyncStatus.kt` covers all 12. The
  newer `Conflict`, `UploadQueued`, `DownloadQueued`, `DownloadFailed`,
  `PartiallyOffline` states may not yet exist in code. **Flag** as a likely DSM
  task before Wave 4 (uploads) and Wave 5 (versioning/conflict) ship.

### nav
- **Figma node:** `1052:763`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1052-763
- **Category:** Navigation
- **Variants/states:** declared as `Style` × `SyncDot`:
  - **Style:** `Drawer` (232×520), `BottomBar` (390×78), `Rail` (72×354)
  - **SyncDot:** `None`, `Syncing`, `Failed`
  - Total: 9 declared variants
- **Screenshot:** `nav.png`
- **Code mapping:** project currently has only the BottomBar style
  (`FoldioBottomBar`). **Drawer and Rail are NEW — needs implementation.** The
  Rail style would matter for tablet/foldable adaptive layouts (referenced in
  the kmp-design-system skill's adaptive section).
- **Drift:** **YES (MAJOR).** Drawer + Rail not implemented. SyncDot overlay
  not implemented for any style. **Flag.**

### breadcrumb
- **Figma node:** `1110:1606`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1110-1606
- **Category:** Navigation
- **Variants/states:** `State=Default` (240×38), `State=Expanded` (280×218) (2)
- **Structural notes:** Default = collapsed inline path; Expanded = revealed
  intermediate folders (likely a popover).
- **Screenshot:** `breadcrumb.png`
- **Code mapping:** `composeApp/.../components/FoldioBreadcrumb.kt` and
  `BreadcrumbItem.kt`
- **Drift:** unknown — confirm both states exist; if only Default is rendered,
  the Expanded popover is a gap. **Flag.**

### folder-tree-drawer
- **Figma node:** `1114:1579` (single symbol)
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1114-1579
- **Category:** Navigation
- **Variants/states:** single symbol
- **Structural notes:** 280×348 panel; tree of folders
- **Screenshot:** `folder-tree-drawer.png`
- **Code mapping:** **NEW — needs implementation.**

### folder-picker
- **Figma node:** `2019:13338`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=2019-13338
- **Category:** Surfaces
- **Variants/states:** declared as `Mode` × `State`:
  - `Mode=Read, State=Default` (340×556)
  - `Mode=Move, State=Default` (340×556)
  - `Mode=Read, State=Empty` (340×360)
  - `Mode=Move, State=Invalid` (340×610)
  - `Mode=Read, State=Loading` (340×528)
  - Total: 5 declared variants
- **Screenshot:** `folder-picker.png`
- **Code mapping:** `feature/file-management/...` likely owns the move/read
  picker today. If it's not in DS, confirm whether to promote. **Flag.**

### grid-card
- **Figma node:** `1120:1608`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1120-1608
- **Category:** Lists & list items (grid view)
- **Variants/states:** declared as `Kind` × `State`:
  - `Kind=File, State=Default` / `State=Selected`
  - `Kind=Folder, State=Default` / `State=Selected`
  - Total: 4 declared variants
- **Structural notes:** 170×170 tile
- **Screenshot:** `grid-card.png`
- **Evidence (Files browsing states):** state 2 `1139:1727` (Grid View default), state 11 `1141:2512` (Tablet Two-Pane · Grid View), state 21 `1160:3452` (Grid · Selection mode).
- **Code mapping:** **likely NEW — needs implementation.** The repo's
  `FileItemRow.kt` is list-row only. Wave 2 shipped list view; grid view is a
  later wave (likely Wave 6 polish or out of scope).
- **Drift:** **YES.** Grid card not in DS yet. **Flag.**

### app-bar / browse
- **Figma node:** `1123:1636`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1123-1636
- **Category:** Navigation
- **Variants/states:** `Variant=Default·Grid`, `Default·List`, `Selection`,
  `Search` (4 variants)
- **Structural notes:** 390×56 each
- **Screenshot:** `app-bar-browse.png`
- **Code mapping:** likely partially covered by
  `feature/file-management/.../FileBrowserScreen.kt` top bar. If not in DS,
  **NEW — needs DS wrapper** for the four variants. **Flag.**

### item-actions-sheet
- **Figma node:** `1150:2627`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1150-2627
- **Category:** Surfaces (bottom sheet)
- **Variants/states:** `Kind=File` (390×461), `Kind=Folder` (390×357) (2)
- **Screenshot:** `item-actions-sheet.png`
- **Evidence (Files browsing states):** state 3 `1139:1847` (Context Menu, Kind=File), state 12 `1157:2590` (Folder Context Menu, Kind=Folder), state 41 `1173:5028` (Copy · Context menu), state 47 `1180:5554` (Download · Available · Context menu).
- **Code mapping:** `composeApp/.../components/FoldioBottomSheet.kt` (generic)
  — confirm a specific `ItemActionsSheet` builder exists or should. **Flag.**

### rename-dialog
- **Figma node:** `1151:2608`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1151-2608
- **Category:** Surfaces (modals)
- **Variants/states:** `State=Default`, `State=Error`, `State=Saving` (3)
- **Structural notes:** 320×220 each
- **Screenshot:** `rename-dialog.png`
- **Evidence (Files browsing states):** state 7 `1140:2125` (Default), state 13 `1157:2680` (Error), state 14 `1157:2773` (Saving).
- **Code mapping:** likely lives in `feature/file-management/...`.
  If not in DS, **NEW — needs DS promotion** since it's reused across
  files/folders. **Flag.**

### sort-filter-sheet
- **Figma node:** `1152:2587` (single symbol)
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1152-2587
- **Category:** Surfaces (bottom sheet)
- **Variants/states:** single symbol (390×530)
- **Screenshot:** `sort-filter-sheet.png`
- **Evidence (Files browsing states):** state 15 `1157:2867` (Sort & Filter), L1 `1196:6461` (Landscape · Sort/filter). Sort-applied summary at state 24 `1164:4027` and L2 `1196:6581`.
- **Code mapping:** likely composed from sort-chips + filter-checkboxes +
  radio-options + storage-card slots. **NEW — needs DS implementation** unless
  already present in `feature/file-management`. **Flag.**

### pagination-footer
- **Figma node:** `1154:2592`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1154-2592
- **Category:** Feedback / status (pagination)
- **Variants/states:** `State=Idle`, `State=Loading`, `State=End` (3)
- **Structural notes:** 390×64 each
- **Screenshot:** `pagination-footer.png`
- **Evidence (Files browsing states):** state 16 `1157:2977` (Loading), state 18 `1160:3112` (Idle), state 19 `1160:3233` (End).
- **Code mapping:** **likely NEW — needs implementation** as a dedicated DS
  wrapper. Today's Paging 3 footer logic is inlined in screens.
- **Drift:** **YES.** Not in `core/designsystem`. **Flag.**

### pull-to-refresh
- **Figma node:** `1155:2596`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1155-2596
- **Category:** Feedback / status
- **Variants/states:** `State=Pulling`, `State=Refreshing` (2)
- **Structural notes:** 390×48 each
- **Screenshot:** `pull-to-refresh.png`
- **Evidence (Files browsing states):** state 17 `1164:4859` (Refreshing), state 20 `1160:3353` (Pulling).
- **Code mapping:** Material 3 `PullToRefresh`; if a custom DS wrapper is
  intended (to brand the spinner), **NEW.** Otherwise reuse. **Flag.**

### name-collision-dialog
- **Figma node:** `1159:3134` (single symbol)
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1159-3134
- **Category:** Surfaces (modals)
- **Variants/states:** single symbol (340×356)
- **Screenshot:** `name-collision-dialog.png`
- **Evidence (Files browsing states):** state 22 `1160:3546` (standalone Name Collision Dialog), state 33 `1167:4361` (Flow · Collision dialog within upload flow).
- **Code mapping:** likely lives in `feature/file-management` for upload/copy
  collision flows. **Flag** for DS promotion if reused across features.

### skeleton
- **Figma node:** `1165:3766`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1165-3766
- **Category:** Feedback / status
- **Variants/states:** `Kind=ListRow` (390×72), `Kind=GridTile` (170×170) (2)
- **Screenshot:** `skeleton.png`
- **Evidence (Files browsing states):** state 25 `1166:3747` (Skeleton · List), state 26 `1166:3841` (Skeleton · Grid).
- **Code mapping:** **likely NEW — needs implementation.** Repo memory
  mentions screenshot tests rely on first-frame `LoadState.Loading` (no
  populated goldens for paged screens) — strong signal a skeleton DS exists or
  is needed. **Flag.**

### scope-chips
- **Figma node:** `1204:6736`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1204-6736
- **Category:** Buttons & toggles (search scope)
- **Variants/states:** `State=CurrentActive`, `State=EverywhereActive` (2)
- **Structural notes:** 390×44 each
- **Screenshot:** `scope-chips.png`
- **Code mapping:** **NEW — needs implementation.** Search hasn't shipped yet.

### search-list-item
- **Figma node:** `1205:6798`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1205-6798
- **Category:** Lists & list items
- **Variants/states:** `Kind=PDF, Document, Image, Video, Audio, Archive, Code,
  Generic, Folder` (9 kinds)
- **Structural notes:** 390×72 each — mirrors `file-list-item · v2` with
  search-result decorations
- **Screenshot:** `search-list-item.png`
- **Code mapping:** **NEW — needs implementation.** Likely composed via
  `FileItemRow` + a search-specific subtitle slot. **Flag.**

### recent-searches
- **Figma node:** `1206:6756`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1206-6756
- **Category:** Lists & list items (search history)
- **Variants/states:** sub-frames `recent-searches / header` (390×40),
  `recent-searches / row` with `State=Default`, `State=Pressed` (2)
- **Screenshot:** `recent-searches.png`
- **Code mapping:** **NEW — needs implementation.** Search hasn't shipped.

### list-section-header
- **Figma node:** `1279:7378` (single symbol)
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1279-7378
- **Category:** Lists & list items
- **Variants/states:** single symbol (390×40)
- **Screenshot:** `list-section-header.png`
- **Code mapping:** **likely NEW — needs implementation** as a uniform
  `FoldioListSectionHeader`. Currently inline `Text` rendering. **Flag.**

### connection-pin
- **Figma node:** `1353:8081`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1353-8081
- **Category:** Feedback / status (connectivity)
- **Variants/states:** `State=Hidden`, `Reconnecting`, `Offline` (3)
- **Structural notes:** 20×20 dot
- **Screenshot:** `connection-pin.png`
- **Code mapping:** likely lives near the OfflineBanner / SyncStatus pieces.
  **NEW — needs dedicated component** if not already a thing. **Flag.**

### ongoing-operations-pill
- **Figma node:** `1357:8177`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1357-8177
- **Category:** Feedback / status
- **Variants/states:** `State=Active`, `State=HasFailures` (2)
- **Structural notes:** 320×44 pill
- **Screenshot:** `ongoing-operations-pill.png`
- **Code mapping:** Wave 3 sync pill = `composeApp/.../components/FoldioSyncStatusPill.kt`
  exists. **Drift:** confirm whether the existing pill renders both states or
  only the Active state. The HasFailures variant is critical for upload
  failure surface (Wave 4). **Flag.**

### file-list-item · v2
- **Figma node:** `1375:8169`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1375-8169
- **Category:** Lists & list items
- **Variants/states:** declared as `Sync` × `Kind` × `ContextMenu` × `Selection`
  × `Drag`. Total: **75 declared variants** in this single component frame
  (largest by far). Notable axes:
  - **Sync (file):** Synced, Available, Unavailable, Syncing, Uploading,
    UploadQueued, Error, Conflict, Stale, Downloading, DownloadFailed,
    DownloadQueued (12 states)
  - **Sync (folder):** Synced, Available, Unavailable, Syncing, Error,
    Conflict, Stale (7 states — folders don't have upload/download axes)
  - **Kind:** File, Folder
  - **ContextMenu:** Off, On
  - **Selection:** Off, On (file), On / Unchecked (file), On (folder),
    Unchecked (folder)
  - **Drag:** none, pickup, drop-valid, drop-invalid
- **Structural notes:** 390×72 each. The "v2" suffix signals this is the
  redesigned row replacing the original `file-list-item` — there is no v1 on
  this page so v1 is fully retired.
- **Screenshot:** `file-list-item-v2.png`
- **Evidence (Files browsing states):** Drag axis at states 35 `1167:4549`, 36 `1167:4648`, 37 `1167:4740`. Selection axis at states 4 `1139:1954`, 29 `1166:4096`. Sync axis (file) at state 23 `1164:4012` (Error), state 27 `1166:3917` (Available/Downloading), state 32 `1167:4273` (Uploading), state 48 `1180:5663` (Downloading/Queued), state 50 `1180:5864` (DownloadFailed), state L3 `1188:8559` (landscape Downloading). Sync axis (folder) at state 28 `1166:4028`.
- **Code mapping:** `composeApp/.../components/FileItemRow.kt`
- **Drift:** **YES (MAJOR).** Confirm whether `FileItemRow`:
  - Accepts a 12-value sync enum for files, 7-value for folders (memory
    suggests `SyncStatus.kt` may be narrower).
  - Renders the four Drag visual states (none, pickup, drop-valid, drop-invalid).
  - Renders ContextMenu=On affordance separately from Selection=On.
  - Renders the **Stale** state (cache-invalidation cue).
  - Renders **Unchecked** distinctly from Selection=Off (selection mode active
    but item not chosen).
  Selection-mode + drag-and-drop are likely later-wave work; these are
  legitimate gaps to track. **Flag.**

### version-cell
- **Figma node:** `1535:8723`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1535-8723
- **Category:** Lists & list items (version history)
- **Variants/states:** `State=Default`, `State=Selected` (2)
- **Structural notes:** 140×94 cell (compact, possibly used in a horizontal
  picker)
- **Screenshot:** `version-cell.png`
- **Code mapping:** **NEW — needs implementation.** Wave 5 hasn't shipped.

### progress-bar
- **Figma node:** `1546:8774`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1546-8774
- **Category:** Feedback / status
- **Variants/states:** `Kind=Default`, `Kind=Critical` (2)
- **Structural notes:** 200×6 thin bar
- **Screenshot:** `progress-bar.png`
- **Code mapping:** Material 3 `LinearProgressIndicator` + theming; **NEW —
  needs DS wrapper** if `Kind=Critical` (likely red) is wanted as a single API.
  **Flag.**

### push-notification
- **Figma node:** `1556:8825`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1556-8825
- **Category:** Surfaces (system notification preview)
- **Variants/states:** `Kind=Progress, Success, Warning, Error` (4)
- **Structural notes:** 320×varied — these are previews of OS push
  notifications, not in-app surfaces. Unlikely to need a Compose component;
  feed into the platform notification builders instead.
- **Screenshot:** `push-notification.png`
- **Code mapping:** **NOT a Compose component.** Use as a reference spec for
  Android `NotificationCompat.Builder` / iOS `UNNotificationContent`
  formatting in their respective `androidMain` / `iosMain` notification
  modules.

### encryption-status
- **Figma node:** `1625:9988`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1625-9988
- **Category:** Feedback / status
- **Variants/states:** `State=Ok` (358×58), `State=NeedsReencryption` (358×58),
  `State=Reencrypting` (358×68) (3)
- **Screenshot:** `encryption-status.png`
- **Code mapping:** **NEW — needs implementation** for Settings screen.
  Encryption byte-verification work in Wave 2 retrofit lays the groundwork;
  the surface UI hasn't shipped. **Flag.**

### version-row
- **Figma node:** `1819:11221`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1819-11221
- **Category:** Lists & list items (version history)
- **Variants/states:** `State=Default`, `Current`, `Pinned`, `Conflict` (4)
- **Structural notes:** 358×72 row — long-form version row distinct from the
  compact `version-cell`
- **Screenshot:** `version-row.png`
- **Code mapping:** **NEW — needs implementation.** Wave 5.

### version-actions-sheet
- **Figma node:** `1819:11261` (single symbol)
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1819-11261
- **Category:** Surfaces (bottom sheet)
- **Variants/states:** single symbol (390×469)
- **Screenshot:** `version-actions-sheet.png`
- **Code mapping:** **NEW — needs implementation.** Wave 5.

### sort-filter-summary
- **Figma node:** `1988:13021` (single symbol)
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1988-13021
- **Category:** Lists & list items (toolbar)
- **Variants/states:** single symbol (178×36)
- **Screenshot:** `sort-filter-summary.png`
- **Code mapping:** likely "Sort by Name · Asc" pill that opens
  `sort-filter-sheet`. **NEW — needs implementation.** **Flag.**

---

## Phase E stacked-PR sequencing (Files browsing — 2026-05-13)

Sourced from `docs/design-cache/files-browsing.md` Phase C state-matrix analysis. Each PR builds DS atoms in `core/designsystem/` with @PreviewTest goldens; no feature-side wiring lands until atoms exist. Sequence is by dependency-depth + LOC budget (≤~400 LOC each per `feedback_stacked_prs`).

| PR # | DS atoms shipped | Figma nodes | Consumed by Files states | LOC | Goldens |
|---|---|---|---|---|---|
| **B** (in flight) | `FoldioFolderTreeDrawer` (rewrite — by-level model) + `FoldioFolderPickerDialog` (NEW) | `2305:14223/14248/14260/14262`, `2019:13250/13264/13277/13294/13337` | 6, 10, 11, 42, 44, 45, T1, T3, T4 | ~400 | 10 (see `ds-folder-tree.md` "goldens" table) |
| **1** | `FoldioSortFilterSheet`, `FoldioSortChips`, `FoldioSortDirectionToggle`, `FoldioFilterCheckboxRow`, `FoldioRadioOptionRow`, `FoldioItemActionsSheet` (Kind=File + Folder) | `1152:2587`, `825:251`, `825:257`, `825:271`, `825:281`, `1150:2627` | 3, 12, 15, 41, 47, L2, L3 | ~400 | 8 |
| **2** | `FoldioSkeletonRow`, `FoldioSkeletonGridCard`, `FoldioPaginationFooter` (3 states), `FoldioPullToRefresh` (DS wrapper) | `1165:3766`, `1154:2592`, `1155:2596` | 16–20, 25, 26 | ~300 | 6 |
| **3** | `FoldioGridCard` (4 variants), `FoldioFileRow v2` expansion (Sync axis 12+7 states, Drag axis 4 states, Stale, ContextMenu axis, Selection=Unchecked) | `1120:1608`, `1375:8169` | 1, 2, 4, 8, 21–24, 27–28, 32, 34–37, 48–50, L4, T2 | ~400 | ~15 (subset of 75 file-list-item·v2 variants — net-new only) |
| **4** | `FoldioSyncBadge` expansion (full 12-state enum), `FoldioProgressBar` (Kind=Default + Critical DS wrapper) | `1001:472`, `1546:8774` | 27, 28, 32, 48 | ~150 | 14 |
| **5** | `FoldioRenameDialog` (3 states, DS promotion), `FoldioNameCollisionDialog` (DS promotion) | `1151:2608`, `1159:3134` | 7, 22, 33 | ~250 | 4 |
| **6** | `FoldioDragOverlay` (NEW — Figma gap; chip invented per Material drag conventions) | undrawn — flag to design lead | 38 (+ informs 35–37) | ~150 | 3 |
| **7** | `FoldioSnackbar` verification + BulkPartial + Move action-slot if missing | `820:192` | 31, 39, 40, 43, 46 | ~100 | 6 |

**Not in any PR (kept for traceability):**

- `FoldioContextMenuSheet` candidate — folded into `FoldioItemActionsSheet` (PR 1). Same Figma frame (`1150:2627`).
- `FoldioDownloadRowVariant` candidate — folded into `FoldioFileRow v2` Sync axis (PR 3). Not a separate atom.
- `FoldioPartialErrorRow` candidate — folded into `FoldioFileRow v2` Sync=Error + Stale states (PR 3). Not a separate atom.
- `FoldioBulkOutcomeSnackbar` candidate — folded into `FoldioSnackbar` Kind=BulkPartial (PR 7). Same Figma frame (`820:192`).

**Phase E flow integration (separate PR stack, after PRs B+1–7 land):**

- E-flow-1: drag + multi-select + delete (states 4, 14, 29, 30, 31, 35–40) — consumes PR 1, 3, 6, 7
- E-flow-2: upload collision + copy (22, 33, 41–43) — consumes PR 1, 5, 7
- E-flow-3: tablet / landscape adaptive (9–11, T1–T4, L1–L4) — consumes PR 1, 3, B
- E-flow-4: sort/filter + pagination + skeleton + pull-to-refresh (15–20, 25–26) — consumes PR 1, 2
- E-flow-5: sync badges + download flow + partial-error (21, 23, 24, 27, 28, 47–50) — consumes PR 3, 4

Flow-PRs are out of scope here — they live in `~/.claude/plans/happy-doodling-dolphin.md` Phase E.

---

## Cross-cutting drift summary

The most important deltas devs should expect to migrate:

1. **button — Ghost kind missing, XS size missing.** Affects every screen with
   tertiary actions or compact toolbars.
2. **nav — Drawer + Rail styles missing; SyncDot overlay missing.** Affects
   adaptive layouts (tablet/foldable) and the global sync surface.
3. **file-list-item · v2 — Drag, Stale, ContextMenu=On, and full sync enum
   may be incomplete.** Affects Wave 2 list view + future Wave 4/5 features.
4. **sync-badge — 12 states; current code may cover ≤7.** Affects the entire
   sync surface across the app.
5. **dialog — ResolveEditEdit / ResolveDeletedElsewhere missing; Stacked
   layout missing.** Required for Wave 5 conflict resolution.
6. **toggle (binary on/off) — not in DS; only segmented toggle exists.**
   Required for Settings.
7. **Many small components are NEW** (sort-chips, sort-direction-toggle,
   filter-checkboxes, radio-options, scope-chips, search-list-item,
   recent-searches, list-section-header, skeleton, pagination-footer,
   grid-card, version-row, version-cell, version-actions-sheet,
   encryption-status, app-bar/brand, folder-tree-drawer, sort-filter-sheet,
   sort-filter-summary, rename-dialog promotion). Most of these align to
   un-shipped waves (3-6); track them as wave-scoped DSM tickets, not as a
   single big-bang migration.

---

## Provenance — screenshot URLs

The Figma MCP returns short-lived asset URLs (~7 days from 2026-05-07). These
URLs were captured during this audit:

| File | URL |
|---|---|
| `password-rule-row.png` | `https://www.figma.com/api/mcp/asset/50f17753-afc2-4a9c-a717-a180310e548b` |
| `fab.png` | `https://www.figma.com/api/mcp/asset/e351081d-612a-4587-adc6-9cb395c9d417` |
| `inline-card.png` | `https://www.figma.com/api/mcp/asset/85e52833-2bc1-4636-b03b-3d0aa1b8a9b2` |
| `empty-state.png` | `https://www.figma.com/api/mcp/asset/51f88fef-482f-4288-90f9-7d9de9129c5b` |
| `toggle.png` | `https://www.figma.com/api/mcp/asset/7f310726-2ee5-44d1-a2dd-33bb4d50dc3b` |
| `button.png` | `https://www.figma.com/api/mcp/asset/4263caa1-0767-4328-b7c1-d195551d9d2d` |
| `input-field.png` | `https://www.figma.com/api/mcp/asset/0fb4ebf0-6666-432d-b981-303ce5d23589` |
| `snackbar.png` | `https://www.figma.com/api/mcp/asset/36aad304-7fac-4a30-824d-27ff70d67208` |
| `dialog.png` | `https://www.figma.com/api/mcp/asset/52ed6b55-9cbb-4fbb-a841-085a7fb8214a` |
| `tab-toggle.png` | `https://www.figma.com/api/mcp/asset/dd628f64-3ab6-4c1b-a52a-d6bc36f11610` |
| `sort-chips.png` | `https://www.figma.com/api/mcp/asset/12c5d5ef-bb83-4207-b170-957ac01400cb` |
| `sort-direction-toggle.png` | `https://www.figma.com/api/mcp/asset/7cce7797-c46a-4b34-9e55-87d43da10c05` |
| `filter-checkboxes.png` | `https://www.figma.com/api/mcp/asset/e50f31be-5bca-4ac0-b3c9-62467c16b0c0` |
| `radio-options.png` | `https://www.figma.com/api/mcp/asset/45faa88f-e0c6-43ab-aca0-5a2ede849c1b` |
| `storage-card.png` | `https://www.figma.com/api/mcp/asset/a3007ecd-fa5a-4124-b35d-3c222b4a4242` |
| `storage-indicator.png` | `https://www.figma.com/api/mcp/asset/d16ce6a1-b4de-49ff-84f9-e806c7609d4e` |
| `app-bar-brand.png` | `https://www.figma.com/api/mcp/asset/ab278260-dffa-46b9-927b-676645c7f851` |
| `nav-bar-bottom-labeled.png` | `https://www.figma.com/api/mcp/asset/bdd523b8-c044-4c30-9216-74e8bd43d87f` |
| `file-icon.png` | `https://www.figma.com/api/mcp/asset/55e0390a-0611-419a-bbdb-bc77e35c14e8` |
| `sync-badge.png` | `https://www.figma.com/api/mcp/asset/a1827493-1fa9-49c3-926a-3d980f98bef6` |
| `nav.png` | `https://www.figma.com/api/mcp/asset/64effc43-c4a5-4a3c-9757-194e92513167` |
| `breadcrumb.png` | `https://www.figma.com/api/mcp/asset/49978155-0ef5-4a65-bbc1-038cd05a9a7f` |
| `folder-tree-drawer.png` | `https://www.figma.com/api/mcp/asset/0215fb2a-1861-4449-bf9c-3524654f0e5e` |
| `folder-picker.png` | `https://www.figma.com/api/mcp/asset/5f84518c-43a1-461b-8d80-fe27b51cbbc9` |
| `grid-card.png` | `https://www.figma.com/api/mcp/asset/bdc3055e-8445-41e6-b7b1-c9bf334db025` |
| `app-bar-browse.png` | `https://www.figma.com/api/mcp/asset/d0474b4c-e001-499e-9016-1e68472a6a3f` |
| `item-actions-sheet.png` | `https://www.figma.com/api/mcp/asset/d5fffcaf-f7e8-4d82-9338-b75979afe56e` |
| `rename-dialog.png` | `https://www.figma.com/api/mcp/asset/16e3c15c-37e7-4245-a018-ea946a6be1b9` |
| `sort-filter-sheet.png` | `https://www.figma.com/api/mcp/asset/bae131cf-0d91-47e9-a958-a8cfa450f8cf` |
| `pagination-footer.png` | `https://www.figma.com/api/mcp/asset/f8a64214-6279-4b5d-be76-fea636accdba` |
| `pull-to-refresh.png` | `https://www.figma.com/api/mcp/asset/2bce4f3e-eaed-416b-b49e-fd5135a46641` |
| `name-collision-dialog.png` | `https://www.figma.com/api/mcp/asset/e1ac31e4-77e0-4255-81a3-e23272aaf006` |
| `skeleton.png` | `https://www.figma.com/api/mcp/asset/b5ae37cd-0fae-43a9-bb55-25bb4293f271` |
| `scope-chips.png` | `https://www.figma.com/api/mcp/asset/b71f204c-24f2-4b5d-924d-3cde0a1d9f7e` |
| `search-list-item.png` | `https://www.figma.com/api/mcp/asset/4603955b-35aa-4199-9aff-4bbf540ec498` |
| `recent-searches.png` | `https://www.figma.com/api/mcp/asset/305447a5-bdfd-49ab-bdf2-bfcbfedf86a6` |
| `list-section-header.png` | `https://www.figma.com/api/mcp/asset/32ea93a9-1bcc-44d6-b385-c5336db7cc9f` |
| `connection-pin.png` | `https://www.figma.com/api/mcp/asset/fceff515-ca0e-4baa-8e19-3513cdfa855f` |
| `ongoing-operations-pill.png` | `https://www.figma.com/api/mcp/asset/6cace6f1-bad8-4394-9e49-e16dcbdc4ecd` |
| `file-list-item-v2.png` | `https://www.figma.com/api/mcp/asset/dc4795d9-02a0-41d7-bc5e-c35b09d3cdc7` |
| `version-cell.png` | `https://www.figma.com/api/mcp/asset/ba7d9666-78af-48da-86c1-c0e11526aa4f` |
| `progress-bar.png` | `https://www.figma.com/api/mcp/asset/142fc8ee-c665-4ae0-90cb-45be1153612a` |
| `push-notification.png` | `https://www.figma.com/api/mcp/asset/e21ce051-0a52-4016-a714-41f53ee0bac6` |
| `encryption-status.png` | `https://www.figma.com/api/mcp/asset/8c7cf467-cc16-4ebe-83eb-9e7701ed0a7c` |
| `version-row.png` | `https://www.figma.com/api/mcp/asset/bd3f5ec1-c90a-456e-b84a-8e05f614f4e2` |
| `version-actions-sheet.png` | `https://www.figma.com/api/mcp/asset/9105df6b-a155-4500-91c8-342bf8b754cc` |
| `sort-filter-summary.png` | `https://www.figma.com/api/mcp/asset/6bd74f19-48e5-4b77-853e-3426182eb6a0` |

A ready-to-run download script is at `/tmp/download_ds_screenshots.sh`. After
the URLs expire, re-fetch with `mcp__figma__get_screenshot` using the container
node IDs documented per component.
