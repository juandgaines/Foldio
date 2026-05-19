# Search — Design Cache

**Date:** 2026-05-19 (W6 refresh — supersedes 2026-05-07 entry)
**Figma file key:** `p3GmbWG5ZFgHFM4BzXHzCw`
**Feature node:** `1211:6744` — `Row 2 — NEW Variations (2026-04) · Phone portrait · Search`
**Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1211-6744
**Spec:** `docs/spec-sections/002-file-folder-management-spec.md` + `docs/backend-api/07-search.md`
**Acceptance criteria:** `docs/specs/W6-search-acceptance.md`
**Screenshot directory:** `docs/design-cache/search-screenshots/`

> **W6 refresh notes (2026-05-19):** This cache was re-analyzed against the current
> codebase for W6. The Figma structure is unchanged from 2026-05-07 (8 phone-portrait
> variants + 3 adaptive). New sections added below: Component Reuse Plan, Drift/DSM
> Blockers, and Open Design Question. Screenshot URLs remain as captured 2026-05-07
> (short-lived — re-fetch if expired). The `scope=everywhere` note in §Cross-spec
> linkage is incorrect: `GET /search` has no scope parameter; see Open Design Question.

---

## Mode + DS notices (read first)

> **Dark mode only — light deferred.** Light variants are descoped for this
> iteration. Reuse `ColorScheme.extended.*` tokens as-is.

> **DS source of truth.** Component definitions live in
> `docs/design-cache/ds-components-inventory.md`. This file references them by
> name + node ID and does not redefine.

> **Search is derived from file browsing.** The `app-bar / browse` and
> `nav` (BottomBar / Rail / Drawer) components are reused identically. The
> Search-specific additions are `scope-chips`, `search-list-item`, and
> `recent-searches` — all flagged as **NEW** in the inventory. See
> `files-browsing.md` for the surrounding chrome reference.

> **Screenshot capture caveat.** Same as `files-browsing.md` — the agent had no
> shell to download `get_screenshot` URLs. Re-fetch via MCP using the listed
> node IDs and save to `search-screenshots/<name>.png`.

---

## Token vocabulary (dark)

Same dark-only palette as Files browsing — `#0F0F11` background, `#1A1A1F`
surface, `#2A2A32` outline, `#F2F2F7` onSurface, `#8E8E9A` onSurfaceVariant,
`#4F8EF7` primary, `#F24D4D` error. Density: list rows are 72dp tall (vs
file-list-item's 72dp — match), recent-searches rows are 48dp.

`scope-chips` strip: 44dp tall band beneath the `app-bar / browse`.
`recent-searches / header`: 40dp band with secondary-text label.

---

## Cross-spec linkage

- Variants A (recent searches) & D (no results): `docs/backend-api/07-search.md` — query response shape; recent-searches storage spec is in the file-management spec.
- Variant E (search everywhere) — toggled by the `scope-chips` second variant; corresponds to a search-API call against the global scope, see `docs/backend-api/07-search.md` `scope=everywhere`.
- Variant F (loading skeleton): cross-cutting performance requirement (no blank screen for previously-loaded data).
- Variant G (server unreachable): cross-cutting reliability requirement — `inline-card` warning + retry CTA.
- Variant H (offline, scope=everywhere disabled): cross-cutting offline requirement — see `docs/spec-sections/008-offline-access-spec.md`. The "Search everywhere" scope chip becomes disabled and an inline info banner explains why.

---

## Screens

The feature node lays out six phone-portrait variants on Row 1, two more
phone-portrait variants on Row 2, then phone-landscape, tablet-portrait, and
tablet-landscape on subsequent strips.

### Variant A · Focused, recents · Phone Portrait

- **Figma node:** `1211:6747` (frame label `1211:6815`)
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1211-6747
- **Screenshot:** `search-screenshots/A-focused-recents.png`
- **Layout (top → bottom, dp):**
  - status bar (44h)
  - `app-bar / browse` — node ref `1123:1636`, 56h. **In Search this app-bar is in
    the search-input variant** — text caret active, scope = "this folder".
  - `scope-chips` — node ref `1204:6736`, 44h band immediately below app-bar.
    Variant=2 declared in inventory; this is the default scope chip set.
  - `body` 622h:
    - `recent-searches list` — node ref `1206:6756`, 280h
      - 1 × `recent-searches / header` (40h)
      - 5 × `recent-searches / row` (48h each)
  - `nav` — node ref `1052:763`, 78h, BottomBar variant
- **State drawn:** field has focus, recents present (5 entries).

### Variant B · Empty, no recents · Phone Portrait

- **Figma node:** `1211:6816` (frame label `1211:6865`)
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1211-6816
- **Screenshot:** `search-screenshots/B-empty-no-recents.png`
- **Layout:**
  - status bar + `app-bar / browse` (search variant, focus, empty input)
  - `scope-chips`
  - `body` 622h:
    - `empty-state` (inline-drawn here, **not** the DS component — drift flag below)
      - 72×72 glyph at (159, 246) using Material symbol `search`
      - Title "Start typing to search" Inter 14 / 18 line-height
      - Body "Find files and folders by name" Inter 13 / 16 line-height
  - `nav`
- **State drawn:** field focused, no recents stored, no input typed.

### Variant C · Typing, results · Phone Portrait

- **Figma node:** `1211:6866` (frame label `1211:6959`)
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1211-6866
- **Screenshot:** `search-screenshots/C-typing-results.png`
- **Layout:**
  - status bar + `app-bar / browse` (search variant, with typed query)
  - `scope-chips`
  - `body`:
    - `search-results` 488h
      - 6 × `search-list-item` (node ref `1205:6798`), each 72h, 8dp top inset
        on the first row
  - `nav`
- **State drawn:** active query, scope=current folder, full result list.

### Variant D · No results · Phone Portrait

- **Figma node:** `1211:6960` (frame label `1211:7009`)
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1211-6960
- **Screenshot:** `search-screenshots/D-no-results.png`
- **Layout:**
  - status bar + `app-bar / browse` (search variant, query="xyznotfound")
  - `scope-chips`
  - `body`: inline-drawn empty state (same drift note as Variant B)
    - 72×72 glyph using Material symbol `search_off`
    - Title `No results for "xyznotfound"` (text quotes preserved)
    - Body "Try a different spelling or search everywhere"
  - `nav`
- **State drawn:** query returned 0 hits in current scope.

### Variant E · Search everywhere · Phone Portrait

- **Figma node:** `1219:7452` (frame label `1219:7451`)
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1219-7452
- **Screenshot:** `search-screenshots/E-search-everywhere.png`
- **Layout:**
  - Identical to Variant C structure: app-bar + scope-chips + 6×`search-list-item`
    + `nav`.
  - Difference is in the **scope chip selection** — the second chip ("everywhere")
    is selected; rows show items from outside the current folder.
- **State drawn:** scope=everywhere, results populated.

### Variant F · Loading skeleton · Phone Portrait

- **Figma node:** `1219:7472` (frame label `1219:7471`)
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1219-7472
- **Screenshot:** `search-screenshots/F-loading-skeleton.png`
- **Layout:**
  - status bar + `app-bar / browse` (search variant) + `scope-chips`
  - `body`: `skeleton-list` 408h with 5 × `skeleton` (node ref `1165:3766`,
    Kind=ListRow per inventory), each 72h
  - `nav`
- **State drawn:** in-flight search request, no results yet.

### Variant G · Server-unreachable error · Phone Portrait

- **Figma node:** `1219:7491` (frame label `1219:7490`)
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1219-7491
- **Screenshot:** `search-screenshots/G-server-unreachable.png`
- **Layout:**
  - status bar + `app-bar / browse` + `scope-chips`
  - `body` `error-state` 622h:
    - 72×72 glyph at (159, 216) using Material symbol `cloud_off`
    - Title "Can't reach search" (Inter Medium 14 / 18 line-height)
    - Body "Check your connection and try again."
    - `button` (node ref `817:198`), 160×48 at (115, 358) — Retry CTA. Variant
      from inventory: Kind=Primary, Size=Default.
  - `nav`
- **State drawn:** search API returned network/server error.

### Variant H · Offline · Search-everywhere disabled · Phone Portrait

- **Figma node:** `1219:7510` (frame label `1219:7509`)
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1219-7510
- **Screenshot:** `search-screenshots/H-offline-disabled.png`
- **Layout (note the extra banner row):**
  - status bar + `app-bar / browse`
  - **inline banner** at y=100, 44h — labelled in Figma as `banner / info
    (inline — swap to Banner primitive)`. This is **a placeholder, not a final
    DS instance** — the Figma label says to swap it to the Banner primitive;
    use `inline-card` (node ref `813:293`, Kind=Info per inventory) when
    implementing.
    - icon "info" 20×20 at (16, 12)
    - text "You're offline — Search everywhere is unavailable." at (48, 14)
  - `scope-chips` shifted down to y=144 (44h band)
  - `body` 578h:
    - `recent-searches list` 184h with 1 header + 3 rows
  - `nav`
- **State drawn:** offline, scope=everywhere chip is disabled, recents
  available because they're cached.

---

### Adaptive variants

#### Phone Landscape · Typing (Variant C adapted)

- **Figma node:** `1212:7008` (parent `1212:7076` "NEW — Phone landscape · typing")
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1212-7008
- **Canvas size:** 844×390 (rotated phone)
- **Layout:**
  - `nav` rail variant (72w × 390h, full height)
  - `main` 772w × 390h:
    - `app-bar / browse` 56h
    - `scope-chips` 44h
    - `results / 1-col` 328h with 4 × `search-list-item` (each 772w × 72h)
- **State drawn:** typing with results.
- **Screenshot:** `search-screenshots/landscape-typing.png`

#### Tablet Portrait · Typing (Variant C adapted)

- **Figma node:** `1212:7077` (parent `1212:7176`)
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1212-7077
- **Canvas size:** 768×1024
- **Layout:**
  - `nav` drawer variant (232w × 1024h)
  - `main` 536w × 1024h:
    - `app-bar / browse` 56h
    - `scope-chips` 44h
    - `results / 1-col` 648h with 8 × `search-list-item` (each 536w × 72h)
- **Screenshot:** `search-screenshots/tablet-portrait-typing.png`

#### Tablet Landscape · Search everywhere (Variant E adapted)

- **Figma node:** `1212:7177` (parent `1212:7276`)
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1212-7177
- **Canvas size:** 1024×768
- **Layout:**
  - `nav` drawer 232w
  - `main` 764w × 768h: app-bar 56 / scope-chips 44 / results 648h with 8 ×
    `search-list-item` (each 764w × 72h)
- **Screenshot:** `search-screenshots/tablet-landscape-everywhere.png`

---

## Drift / DSM blockers

| DS component | Drift flag | Used by variants |
|---|---|---|
| `app-bar / browse` (`1123:1636`) | `?` | All |
| `scope-chips` (`1204:6736`) | `yes (NEW)` | All except F is rendered the same |
| `search-list-item` (`1205:6798`) | `yes (NEW)` | C, E + adaptive |
| `recent-searches` (`1206:6756`) | `yes (NEW)` | A, H |
| `skeleton` (`1165:3766`) | `yes (NEW)` | F |
| `inline-card` (`813:293`) | `yes` | H — currently placeholder banner; swap to inline-card on implementation |
| `button` (`817:198`) Retry CTA | `yes` | G |
| `nav` rail/drawer (`1052:763`) | `yes` | Adaptive variants |

**Inline empty-state drift (Variants B and D).** The empty-state regions in
B and D are inline-drawn (raw glyph + 2 text labels) instead of using the DS
`empty-state` component (`813:324`). Per "DS source of truth" the DS component
wins — implement these states as `empty-state` instances with appropriate
`Scenario` variants once a `Scenario=NoRecentSearches` and
`Scenario=NoSearchResults` are added to the inventory. **Blocked on adding
those variants to `empty-state` (5 declared scenarios per inventory).**

**Inline banner drift (Variant H).** The Figma frame's own label says "swap
to Banner primitive". Use `inline-card` Kind=Info on implementation —
do not re-create the inline banner.

---

---

## Component Reuse Plan (W6)

### Reusable as-is — no W6 work needed

| Component | Source file | Notes |
|---|---|---|
| `SearchPagingSource` | `filemanagement/data/SearchPagingSource.kt:20` | Remote-only, opaque cursors, blank-query guard — correct |
| `FilesApiService.search()` | `filemanagement/data/FilesApiService.kt:89` | Hits `GET /search` with q/cursor/limit — correct |
| `FileRepository.searchPaged()` | `filemanagement/data/FileRepositoryImpl.kt:108` | Wraps SearchPagingSource in Pager — correct |
| `SearchViewModel` (debounce + paging) | `filemanagement/presentation/search/SearchViewModel.kt:24` | 300ms debounce, `flatMapLatest`, `cachedIn` — correct |
| `SearchRoute` | `navigation/Routes.kt:94` | Declared and wired in NavGraph |
| `FoldioScopeChips` | `core/designsystem/components/FoldioScopeChips.kt:28` | Matches Figma node `1204:6736` — correct shape |
| Files top-bar to Search nav | `navigation/HomeNavGraph.kt:127` | `FileBrowserEvent.NavigateToSearch -> navigate(SearchRoute)` already wired |

### Needs rework in W6

| Component | Source file | Gap |
|---|---|---|
| `SearchResultRow` (inline) | `filemanagement/presentation/search/SearchScreen.kt:253` | Must be replaced by `FoldioSearchListItem`; currently shows `formatFileMetadata()` as subtitle instead of `parentPath` breadcrumb per Figma |
| `FoldioSearchListItem.parentPath` | `core/designsystem/components/FoldioSearchListItem.kt:34` | Shape correct but `parentPath` requires a path-resolver helper — `Item` has no `parentPath` field; domain layer work needed |
| `SearchViewModel.ToggleSearchEverywhere` | `filemanagement/presentation/search/SearchViewModel.kt:73` | Toggles flag but explicitly not wired into API (comment: "Wave 2 scope limitation") — must wire or formally defer |
| Offline disabled chip state | `filemanagement/presentation/search/SearchScreen.kt` | No offline detection; "Everywhere" chip never disabled (Variant H missing) |
| Error state retry button | `filemanagement/presentation/search/SearchScreen.kt` | No Retry CTA on network error (Variant G missing) |
| Home to Search entry point | `navigation/HomeNavGraph.kt` | No `HomeEvent.NavigateToSearch` exists — replan W6 requires it |
| Empty-state scenarios | `filemanagement/presentation/search/SearchScreen.kt:141,151` | Hardcoded `FoldioEmptyState`; Figma needs distinct Scenario=NoInput and Scenario=NoResults |

### Consumer-wired in this iteration

| Component | Wiring |
|---|---|
| `FoldioRecentSearchesList` (`core/designsystem/components/FoldioRecentSearchesList.kt:32`) | Wired by `SearchScreen` when `state.query.isBlank()` AND `state.recentSearches.isNotEmpty()`. Backed by `RecentSearchesRepository.observeRecent(limit=10)`. Picking a row → `SearchAction.PickRecent`; Clear all → `SearchAction.ClearAllRecents`. Queries persist on `SearchAction.SubmitQuery` (IME Search action). |

---

## Drift / DSM Blockers

| DS component | Drift | Blocks W6 ship |
|---|---|---|
| `search-list-item` (`1205:6798`) | `SearchScreen` uses inline `SearchResultRow` instead of `FoldioSearchListItem` | Yes — must migrate |
| `scope-chips` disabled state (`1204:6736`) | No `everywhereScopeEnabled` param on `FoldioScopeChips` | Yes — add param for Variant H |
| Empty-state Scenario=NoInput / NoResults | Inline-drawn in Figma; DS `empty-state` lacks these scenarios | Partial — implement inline; file DS follow-up |
| `inline-card` Kind=Info (`813:293`) | Variant H uses placeholder banner; must swap to `inline-card` | Yes |
| `recent-searches` (`1206:6756`) | DS atom + consumer wired (Room-backed) | Cleared — Variant A renders populated recents from `state.recentSearches` |

---

## Open Design Question

**Scope chip "Current folder" vs API contract.**

`GET /search` (`docs/backend-api/07-search.md`) accepts only `q`, `cursor`, and `limit`.
There is no `scope`, `parentId`, or folder-filter parameter. The "Search in current folder"
vs "Search everywhere" scope chips cannot be differentiated server-side against the
documented API. The prior cache's Cross-spec linkage section incorrectly references a
`scope=everywhere` query param — that parameter does not exist.

Options:
1. Client-side parentId post-filter on `PagingData` via `.filter {}` — breaks accurate
   counts and pagination semantics.
2. Always query globally; "Current" chip disabled or hidden for W6; document as limitation.
3. Backend adds `parentId` to `GET /search` (requires backend change).

**Recommended for W6:** Option 2 — remove the current-folder scope limitation. Display
both chips but treat "Current" as a UI stub that defers to global search. See AC-W6-030.

---

## Provenance — screenshot + tree URLs (captured 2026-05-07)

> **PNG materialization dead end.** This designer pass had no shell / Bash /
> WebFetch tool, so the `get_screenshot` URLs below were captured but **not
> downloaded to disk**. Re-run with shell access:
> `curl -fsSL -o docs/design-cache/search-screenshots/<filename>.png <url>`.
> URLs are short-lived; refresh via `mcp__figma__get_screenshot` if expired.
> Tree JSONs **were** written to `search-trees/` (raw `get_metadata` XML).

| Filename | Node ID | Screenshot URL | Tree JSON |
|---|---|---|---|
| A-focused-recents.png | 1211:6747 | https://www.figma.com/api/mcp/asset/fca78fa3-4213-4d63-972e-6e29be6a93ec | search-trees/A-focused-recents.json |
| B-empty-no-recents.png | 1211:6816 | https://www.figma.com/api/mcp/asset/31749f9c-02a8-4d4d-a005-24c7ddc4ce7c | search-trees/B-empty-no-recents.json |
| C-typing-results.png | 1211:6866 | https://www.figma.com/api/mcp/asset/3fca2091-562e-4e56-943d-0d86fa8adad9 | search-trees/C-typing-results.json |
| D-no-results.png | 1211:6960 | https://www.figma.com/api/mcp/asset/b007d026-5364-4770-8fab-f0603d1bb804 | search-trees/D-no-results.json |
| E-search-everywhere.png | 1219:7452 | https://www.figma.com/api/mcp/asset/5a1c301f-d8c2-4a94-86b8-f34cb613d8ba | search-trees/E-search-everywhere.json |
| F-loading-skeleton.png | 1219:7472 | https://www.figma.com/api/mcp/asset/a62379f2-321c-4adf-b342-b35f4c2901fc | search-trees/F-loading-skeleton.json |
| G-server-unreachable.png | 1219:7491 | https://www.figma.com/api/mcp/asset/cf7dc13f-200a-4577-b149-9aebc9145eec | search-trees/G-server-unreachable.json |
| H-offline-disabled.png | 1219:7510 | https://www.figma.com/api/mcp/asset/41bb3fe3-f400-4c23-9403-17aa490a87cf | search-trees/H-offline-disabled.json |
| landscape-typing.png | 1212:7008 | https://www.figma.com/api/mcp/asset/96474e6c-631d-4b32-8164-0a01f27cfe5d | search-trees/landscape-typing.json |
| tablet-portrait-typing.png | 1212:7077 | https://www.figma.com/api/mcp/asset/dd580567-ff3e-47e4-840b-62083a915bd6 | search-trees/tablet-portrait-typing.json |
| tablet-landscape-everywhere.png | 1212:7177 | https://www.figma.com/api/mcp/asset/bd524d5f-6655-40d8-beeb-e26bce28bd09 | search-trees/tablet-landscape-everywhere.json |
