# Recents — Design Cache

**Date:** 2026-05-07
**Figma file key:** `p3GmbWG5ZFgHFM4BzXHzCw`
**Feature node:** `1279:7381` — `Row 3 — NEW DS-backed Variations (wash)`
**Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1279-7381
**Spec:** `docs/spec-sections/002-file-folder-management-spec.md` (Recents view spec)
**Screenshot directory:** `docs/design-cache/recents-screenshots/`

---

## Mode + DS notices (read first)

> **Dark mode only — light deferred.** Light variants are descoped for this
> iteration. Reuse `ColorScheme.extended.*` tokens as-is.

> **DS source of truth.** All components below are referenced by name + node ID
> from `docs/design-cache/ds-components-inventory.md`. The Figma label on this
> feature says "DS Rebuild · 2026-04" — every row in this row-set is a DS
> instance, no inline drawings. The text annotations on each frame
> explicitly call out the DS bindings (e.g. "Screen 1 · Populated — all rows
> are file-list-item · v2", "Screen 6 · Offline — inline-card · Kind=Info
> banner at top").

> **Screenshot capture caveat.** Same as `files-browsing.md` — the agent had
> no shell to download `get_screenshot` URLs. Re-fetch via MCP using the
> listed node IDs and save to `recents-screenshots/<name>.png`.

> **Recents reuses Files-browsing chrome.** `app-bar / browse`,
> `list-section-header`, `file-list-item · v2`, and `nav` are all shared with
> `files-browsing.md`. The Recents-specific signal is `list-section-header`
> usage to bucket items by date ("Today", "Yesterday", "Last week", "Earlier"
> per typical Recents semantics — actual labels live inside the component
> instances).

---

## Token vocabulary (dark)

Same dark-only palette as Files browsing (see `files-browsing.md`'s token
table). New token role for this feature: `list-section-header` text (Inter
Medium 12, uppercase, 0.48px tracking — observed style on
`onSurfaceVariant`).

`nav` variants used here:
- Phone portrait: BottomBar Labeled (78h tall — note: Recents uses the
  **67h** variant per the actual node bounds. See drift note below.)
- Tablet portrait: Rail (72w)
- Tablet landscape: Drawer (232w)

---

## Cross-spec linkage

- Populated state (Screen 1) and Tablet variants (Screens 3, 4): AC-002.9 — Recents view shows recently-opened items grouped by date.
- Empty state (Screen 2): AC-002.7 — empty-state UX. Uses the `empty-state` DS component with `Scenario=NoRecent` (per Figma frame note `1279:7578`).
- Loading state (Screen 5): cross-cutting performance requirement — show skeletons during initial load.
- Offline state (Screen 6): cross-cutting offline requirement — see `docs/spec-sections/008-offline-access-spec.md`. Recents are cached and remain visible offline; an `inline-card` Kind=Info banner appears at top.

---

## Screens

### Screen 1 · Populated · Phone Portrait

- **Figma node:** `1282:7378` (frame parent `1282:7575`)
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1282-7378
- **Screenshot:** `recents-screenshots/01-populated.png`
- **Layout (top → bottom, dp):**
  - status bar (44h)
  - `app-bar / browse` — node ref `1123:1636` (56h). Title here is presumed
    "Recents" — Recents reuses the same browse app-bar variant as Files.
  - `body` 677h, no horizontal padding (rows are full-width):
    - `list-section-header` (40h) — node ref `1279:7378`
    - 3 × `file-list-item · v2` (each 72h)
    - `list-section-header` (40h)
    - 2 × `file-list-item · v2`
    - `list-section-header` (40h)
    - 2 × `file-list-item · v2`
    - `list-section-header` (40h)
    - 2 × `file-list-item · v2` (last visible — list extends past viewport;
      this is the scroll content, not a fixed band)
  - `nav` — node ref `1052:763`, **67h** at y=777
- **State drawn:** populated with date-bucket section headers.
- **Frame note from Figma:** "Screen 1 · Populated — all rows are
  file-list-item · v2"

### Screen 2 · Empty · Phone Portrait

- **Figma node:** `1282:7531` (frame parent `1282:7577`)
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1282-7531
- **Screenshot:** `recents-screenshots/02-empty.png`
- **Layout:**
  - status bar + `app-bar / browse`
  - `body` 677h:
    - `empty-state` (node ref `813:324`), 240×160, centered at (75, 258).
      Variant=`Scenario=NoRecent` per Figma frame note `1279:7578`.
  - `nav` (67h)
- **State drawn:** logged in, no recently-opened items.

### Screen 3 · Tablet Portrait · Populated

- **Figma node:** `1283:7521` (frame parent `1283:7766`)
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1283-7521
- **Canvas size:** 768×600 (truncated artboard — full tablet portrait extends
  to 1024h, this canvas is just the visible region in Figma)
- **Screenshot:** `recents-screenshots/03-tablet-portrait.png`
- **Layout:**
  - `nav` rail (72w × 600h)
  - `main` 696w × 600h:
    - `app-bar / browse` 56h
    - `body` 544h: 3 × `list-section-header` interleaved with 7 ×
      `file-list-item · v2`
- **Frame note:** "Screen 3 · Tablet portrait — rail + app-bar + rows, all DS"

### Screen 4 · Tablet Landscape · Populated

- **Figma node:** `1283:7644` (frame parent `1283:7768`)
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1283-7644
- **Canvas size:** 960×580 (Figma artboard truncated; production is 1024×768)
- **Screenshot:** `recents-screenshots/04-tablet-landscape.png`
- **Layout:**
  - `nav` drawer (232w × 580h)
  - `main` 728w × 580h:
    - `app-bar / browse` 56h
    - `body` 524h: 3 × `list-section-header` + 7 × `file-list-item · v2`
- **Frame note:** "Screen 4 · Tablet landscape — drawer (232dp) + app-bar +
  rows, all DS"

### Screen 5 · Loading · Phone Portrait

- **Figma node:** `1289:7706` (frame parent `1289:7910`)
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1289-7706
- **Screenshot:** `recents-screenshots/05-loading.png`
- **Layout:**
  - status bar + `app-bar / browse`
  - `body` 677h: 6 × `skeleton` (node ref `1165:3766`, Kind=ListRow per
    inventory and frame note), each 72h, no inter-row gap
  - `nav` (67h)
- **State drawn:** initial load, no data yet.
- **Frame note:** "Screen 5 · Loading — skeleton · Kind=ListRow"

### Screen 6 · Offline · Phone Portrait

- **Figma node:** `1289:7787` (frame parent `1289:7912`)
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1289-7787
- **Screenshot:** `recents-screenshots/06-offline.png`
- **Layout:**
  - status bar + `app-bar / browse`
  - `body` 677h:
    - `inline-card` (node ref `813:293`, Kind=Info per frame note), 64h, full
      width — banner at top of body
    - `list-section-header` (40h)
    - 3 × `file-list-item · v2`
    - `list-section-header` (40h)
    - 2 × `file-list-item · v2`
    - `list-section-header` (40h)
    - 1 × `file-list-item · v2`
  - `nav` (67h)
- **State drawn:** offline, recents cached, inline-card explains the offline
  state.
- **Frame note:** "Screen 6 · Offline — inline-card · Kind=Info banner at top"
- **Cross-link:** Wave 3 sync feature — see `docs/design-cache/wave-3-sync.md`
  for the canonical "you're offline" treatment. The inline-card here is the
  same component but presented inline above the list rather than fixed below
  the app-bar.

---

## Drift / DSM blockers

| DS component | Drift flag (per inventory) | Used by screens |
|---|---|---|
| `app-bar / browse` (`1123:1636`) | `?` | All |
| `list-section-header` (`1279:7378`) | `yes (NEW)` | 1, 3, 4, 6 |
| `file-list-item · v2` (`1375:8169`) | `yes` (75 variants) | 1, 3, 4, 6 |
| `empty-state` (`813:324`) | `?` (5 scenarios; `NoRecent` is one) | 2 |
| `skeleton` (`1165:3766`) | `yes (NEW)` | 5 |
| `inline-card` (`813:293`) | `yes` | 6 |
| `nav` (`1052:763`) BottomBar / Rail / Drawer | `yes` (9 variants) | All |

**Bottom-bar height drift to verify.** The Recents Screen 1 frame places
`nav` at y=777 with 67h, leaving 0px between the last visible row and the
nav. Other features in this dispatch place the same `nav` instance at 78h.
Treat the 67h as a Figma artboard rendering — the inventory says
`nav-bar / BottomBar Labeled` is a single defined variant. Do not branch
implementation on this; ship the canonical 78h variant per the inventory.
File the discrepancy as a Figma cleanup task on the Recents frames if needed.

---

## Provenance — screenshot + tree URLs (captured 2026-05-07)

> **PNG materialization dead end.** This designer pass had no shell / Bash /
> WebFetch tool, so the `get_screenshot` URLs below were captured but **not
> downloaded to disk**. Re-run with shell access:
> `curl -fsSL -o docs/design-cache/recents-screenshots/<filename>.png <url>`.
> URLs are short-lived; refresh via `mcp__figma__get_screenshot` if expired.
> Tree JSONs **were** written to `recents-trees/` (raw `get_metadata` XML).

| Filename | Node ID | Screenshot URL | Tree JSON |
|---|---|---|---|
| 01-populated.png | 1282:7378 | https://www.figma.com/api/mcp/asset/d547edc2-a329-46bd-9df7-73e6e5475b3a | recents-trees/01-populated.json |
| 02-empty.png | 1282:7531 | https://www.figma.com/api/mcp/asset/18b3e15e-1c7d-47a1-b9aa-20f06485cc97 | recents-trees/02-empty.json |
| 03-tablet-portrait.png | 1283:7521 | https://www.figma.com/api/mcp/asset/7634a531-1727-4a9d-9545-86ee326d6d2e | recents-trees/03-tablet-portrait.json |
| 04-tablet-landscape.png | 1283:7644 | https://www.figma.com/api/mcp/asset/11f9ee46-f493-4d89-91f4-113ef46592b2 | recents-trees/04-tablet-landscape.json |
| 05-loading.png | 1289:7706 | https://www.figma.com/api/mcp/asset/7fb2afaa-930f-4198-baf3-d586852ffd94 | recents-trees/05-loading.json |
| 06-offline.png | 1289:7787 | https://www.figma.com/api/mcp/asset/b0fa62aa-5c2c-4948-8a72-db043936a66b | recents-trees/06-offline.json |
