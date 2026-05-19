# Recents — Design Cache

**Date (original):** 2026-05-07
**Date (W7 delta):** 2026-05-19
**Figma file key:** `p3GmbWG5ZFgHFM4BzXHzCw`
**Feature node:** `1279:7381` — `Row 3 — NEW DS-backed Variations (wash)`
**Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1279-7381
**Spec:** `docs/spec-sections/002-file-folder-management-spec.md` (Recents view spec)
**Screenshot directory:** `docs/design-cache/recents-screenshots/`

---

## W7 Promotion Context

**W7 promotes the Recents screen to a standalone bottom-bar destination.**
Prior to W7, Recents lived in two places:
- A *strip* on `HomeScreen` (up to 5 items, no section headers, "See all" button
  navigating to `RecentsRoute`) — implemented in `home/presentation/HomeScreen.kt`.
- A *placeholder full screen* at `RecentsRoute` in
  `filemanagement/presentation/recents/RecentsScreen.kt` with proper section headers
  but not wired to the bottom-bar icon directly (navigation still went through Home strip).

W7 makes `RecentsRoute` the canonical entry point reachable directly from the bottom bar
(tab index 2 in `foldioNavItems`). The Route, ViewModel, and NavGraph composable were all
already created in earlier waves — W7 completes the feature by verifying and polishing
the full-screen implementation per the Figma spec below.

**Data source:** `GET /api/v1/files/recents?limit=20` (dedicated endpoint per
`docs/backend-api/03-items.md:153`). NOT `GET /files?sort=updatedAt&order=desc`.
The replan §W7 mentions `sort=updatedAt` as a fallback; the actual API doc shows a
dedicated `/files/recents` endpoint which is already wired in `FilesApiService.getRecents`.

---

## Mode + DS notices (read first)

> **Dark mode only — light deferred.** Light variants are descoped for this
> iteration. Reuse `ColorScheme.extended.*` tokens as-is.

> **DS source of truth.** All components below are referenced by name + node ID
> from `docs/design-cache/ds-components-inventory.md`. The Figma label on this
> feature says "DS Rebuild · 2026-04" — every row in this row-set is a DS
> instance, no inline drawings.

> **Screenshot materialization status.** Figma MCP `get_screenshot` tool was
> unavailable during this W7 delta pass. The original 2026-05-07 designer pass
> captured screenshot URLs (listed below under Provenance) but did not download
> PNGs. Designer agent must re-run with MCP access to download PNGs to
> `recents-screenshots/`. The design cache text spec below is authoritative
> for implementation; screenshot PNGs are required for the Phase 6 visual audit.

> **Recents reuses Files-browsing chrome.** `app-bar / browse`,
> `list-section-header`, `file-list-item · v2`, and `nav` are all shared with
> `files-browsing.md`. No new DS components are introduced by W7.

---

## Token vocabulary (dark)

Same dark-only palette as Files browsing (see `files-browsing.md`'s token table).

New token role for this feature:
- `list-section-header` text: Inter Medium 12, uppercase, 0.48px tracking,
  color `onSurfaceVariant`.

`nav` variants used here:
- Phone portrait: BottomBar Labeled — ship canonical 78h variant (see Drift note).
- Tablet portrait: Rail (72w)
- Tablet landscape: Drawer (232w)

---

## Cross-spec linkage

- Populated state (Screen 1) and Tablet variants (Screens 3, 4): `002-file-folder-management-spec.md §2.3` — "recently modified files are surfaced".
- Empty state (Screen 2): `002-file-folder-management-spec.md §2.3` — "empty state with no error".
- Loading state (Screen 5): `docs/spec-sections/013-performance-spec.md` — show skeletons during initial load.
- Offline state (Screen 6): `docs/spec-sections/008-offline-access-spec.md` — cached recents remain visible offline; `inline-card` Kind=Info banner appears at top.

---

## Screens

### Screen 1 · Populated · Phone Portrait

- **Figma node:** `1282:7378`
- **Screenshot:** `recents-screenshots/01-populated.png` (pending download)
- **Layout (top → bottom):**
  - Status bar (44h)
  - `app-bar / browse` — node `1123:1636` (56h). Title: "Recents"
  - Body (677h), full-width rows, no horizontal padding:
    - `list-section-header` (40h) — section label "TODAY" (or locale equivalent)
    - 3 × `file-list-item · v2` (72h each)
    - `list-section-header` (40h) — "YESTERDAY"
    - 2 × `file-list-item · v2`
    - `list-section-header` (40h) — "THIS WEEK"
    - 2 × `file-list-item · v2`
    - `list-section-header` (40h) — "EARLIER"
    - 2 × `file-list-item · v2` (list continues past viewport — scrollable)
  - `nav` BottomBar Labeled (67h in artboard; ship 78h canonical — see Drift)
- **Sections confirmed in Figma:** TODAY / YESTERDAY / THIS WEEK / EARLIER
  (4 buckets — matches existing `RecentSection` enum in
  `filemanagement/presentation/util/FileFormatting.kt:71`)
- **Frame note:** "Screen 1 · Populated — all rows are file-list-item · v2"

### Screen 2 · Empty · Phone Portrait

- **Figma node:** `1282:7531`
- **Screenshot:** `recents-screenshots/02-empty.png` (pending download)
- **Layout:**
  - Status bar + `app-bar / browse`
  - Body (677h): `empty-state` component (node `813:324`), 240×160, centered.
    Variant: `Scenario=NoRecent`
  - `nav` (67h artboard / 78h canonical)
- **State:** logged in, zero recents.

### Screen 3 · Tablet Portrait · Populated

- **Figma node:** `1283:7521`
- **Screenshot:** `recents-screenshots/03-tablet-portrait.png` (pending download)
- **Canvas:** 768×600 visible region (full 1024h production height)
- **Layout:**
  - `nav` rail (72w × 600h)
  - Main area (696w): `app-bar / browse` 56h + body (544h) with section headers + rows

### Screen 4 · Tablet Landscape · Populated

- **Figma node:** `1283:7644`
- **Screenshot:** `recents-screenshots/04-tablet-landscape.png` (pending download)
- **Canvas:** 960×580 visible region
- **Layout:**
  - `nav` drawer (232w × 580h)
  - Main area (728w): `app-bar / browse` 56h + body (524h) with section headers + rows

### Screen 5 · Loading · Phone Portrait

- **Figma node:** `1289:7706`
- **Screenshot:** `recents-screenshots/05-loading.png` (pending download)
- **Layout:**
  - Status bar + `app-bar / browse`
  - Body (677h): 6 × `skeleton` (node `1165:3766`, Kind=ListRow), 72h each, no gap
  - `nav`
- **State:** initial load, no data yet.
- **Frame note:** "Screen 5 · Loading — skeleton · Kind=ListRow"

### Screen 6 · Offline · Phone Portrait

- **Figma node:** `1289:7787`
- **Screenshot:** `recents-screenshots/06-offline.png` (pending download)
- **Layout:**
  - Status bar + `app-bar / browse`
  - Body (677h):
    - `inline-card` (node `813:293`, Kind=Info), 64h full-width — offline banner
    - `list-section-header` (40h) — "TODAY"
    - 3 × `file-list-item · v2`
    - `list-section-header` (40h) — "YESTERDAY"
    - 2 × `file-list-item · v2`
    - `list-section-header` (40h) — "EARLIER"
    - 1 × `file-list-item · v2`
  - `nav`
- **Behavior:** cached recents visible; writes are read-only (no upload/move/delete).

---

## DS Components — Reuse Plan

All components below are already implemented in `core/designsystem/`. No new DS
atoms are required for W7.

| DS component | Figma node | Already in codebase? | File |
|---|---|---|---|
| `app-bar / browse` | `1123:1636` | Yes — `CenterAlignedTopAppBar` in `RecentsScreen.kt:39` | `RecentsScreen.kt` |
| `list-section-header` | `1279:7378` | Yes — `SectionHeader` composable in `RecentsScreen.kt:109` | `RecentsScreen.kt` |
| `file-list-item · v2` | `1375:8169` | Yes — `FileItemRow` in `core/designsystem/components/FileItemRow.kt` | `FileItemRow.kt` |
| `empty-state` (NoRecent) | `813:324` | Yes — `FoldioEmptyState` in `RecentsScreen.kt:65` | `FoldioStateComponents.kt` |
| `skeleton` (Kind=ListRow) | `1165:3766` | Partially — `FoldioLoadingIndicator` used today; Figma uses skeleton rows | `FoldioStateComponents.kt` |
| `inline-card` (Kind=Info) | `813:293` | Yes — `FoldioInlineCard` with `InlineCardKind` enum | `FoldioStateComponents.kt` |
| `nav` (BottomBar / Rail / Drawer) | `1052:763` | Yes — `FoldioBottomBar`, `FoldioNavigationRail` | `FoldioBottomBar.kt`, `FoldioNavigationRail.kt` |

**Open design question:** The loading state Figma (Screen 5) uses `skeleton · Kind=ListRow`
(6 skeleton rows), but the current `RecentsScreen.kt:54` renders a centered
`FoldioLoadingIndicator` (spinner). The skeleton approach is higher fidelity and matches
Figma. W7 should upgrade the loading state to render skeleton rows — this requires
verifying `skeleton` DS component availability or using `Modifier.foldioShimmer()` on
placeholder `FileItemRow` instances.

---

## Drift / DSM blockers

| DS component | Drift flag | Screens | Action |
|---|---|---|---|
| `app-bar / browse` (`1123:1636`) | Verify title reads "Recents" | All | Confirm `CenterAlignedTopAppBar` title text |
| `list-section-header` (`1279:7378`) | NEW — confirm DS component vs local `SectionHeader` | 1, 3, 4, 6 | Check if `FoldioListSectionHeader` can be reused instead of the local composable |
| `file-list-item · v2` (`1375:8169`) | 75 variants | 1, 3, 4, 6 | Use standard `FileItemRow` with no selection/drag state |
| `skeleton` (`1165:3766`) | NEW | 5 | Upgrade `FoldioLoadingIndicator` → 6 skeleton rows or shimmer `FileItemRow` |
| `inline-card` Kind=Info | Verified existing | 6 | Wire `isOffline` state to show offline banner |
| BottomBar height | 67h artboard vs 78h canonical | All | Ship 78h — do not branch on artboard measurement |

---

## Provenance — screenshot URLs (captured 2026-05-07; re-fetch if expired)

| Filename | Node ID | Screenshot URL |
|---|---|---|
| 01-populated.png | 1282:7378 | https://www.figma.com/api/mcp/asset/d547edc2-a329-46bd-9df7-73e6e5475b3a |
| 02-empty.png | 1282:7531 | https://www.figma.com/api/mcp/asset/18b3e15e-1c7d-47a1-b9aa-20f06485cc97 |
| 03-tablet-portrait.png | 1283:7521 | https://www.figma.com/api/mcp/asset/7634a531-1727-4a9d-9545-86ee326d6d2e |
| 04-tablet-landscape.png | 1283:7644 | https://www.figma.com/api/mcp/asset/11f9ee46-f493-4d89-91f4-113ef46592b2 |
| 05-loading.png | 1289:7706 | https://www.figma.com/api/mcp/asset/7fb2afaa-930f-4198-baf3-d586852ffd94 |
| 06-offline.png | 1289:7787 | https://www.figma.com/api/mcp/asset/b0fa62aa-5c2c-4948-8a72-db043936a66b |

> URLs are short-lived. Re-fetch via Figma MCP `get_screenshot` using the node IDs above if expired.
> Save to `docs/design-cache/recents-screenshots/<filename>.png`.
