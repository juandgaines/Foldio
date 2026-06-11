# Home — Pending Figma Tasks

**Created:** 2026-06-10
**Figma section:** `755:3` — https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=755-3

Tracks the Home-section items where the **Figma file** still diverges from the
shipped app. Mirrors the format of `auth-figma-pending-tasks.md`. Items needing
Figma *edits* are blocked on edit access for `juandavidgaines@gmail.com`.

---

## A. Figma edits needed (change Figma to match shipped code)

| # | Component / frame | Required change | Blocker |
|---|---|---|---|
| 1 | **Error banner** (`FoldioInlineCard` kind=ERROR) | Confirm the component carries the **X-to-close** glyph (the app relies on `onDismiss` as the only affordance — pull-to-refresh is the retry, so there is no retry button). Update copy to **"Can't reach server"** (was "Couldn't sync. Tap to retry."). | Figma edit access |
| 2 | **Offline banner** | Copy → **"You're offline - showing cached files"**. **Color decision:** the app renders this as `InlineCardKind.WARNING` (amber); the recon notes Figma intends `kind=Info` (blue `#4f8ef7`). Pick one and make Figma + code agree. | Figma edit access + color decision |
| 3 | **Empty state** ("No files yet") | The shipped empty state adds a **"Create a file" CTA** (routes to Files) and sits on a distinct elevated card surface (`extended.surfaceElevated` + `outlineSubtle`, 14dp). The Figma frame shows bare CARD-density text with neither — add the CTA + card container. | Figma edit access |
| 5 | **"Available offline" section (offline state)** | When offline the Home section swaps "Recent" → **"Available offline"** (header + "See all" → Offline Files), lists the user's pinned files in the Home row layout, and shows a **"No offline files"** empty card when none are pinned. The offline banner copy is now **"You're offline — showing offline files"**. No Figma frames exist yet for this offline-section swap or its empty state — author them under `755:3`. | Figma edit access |

## B. Design decisions resolved

| # | Item | Resolution |
|---|---|---|
| 4 | **Tablet-landscape: 2-column vs 1-column** — Figma `1080:1159` shows a 2-column Recents grid; the body shipped single-column. | **Resolved 2026-06-10 → two columns.** `HomeTabletLandscape` + `TabletLandscapeSkeleton` now render a `LazyVerticalGrid(2)` matching Figma. See PR "feat(home): 2-column Recents grid on tablet-landscape (Item #4)". `home-figma-responsive.md` updated. |

## C. Design-cache capture tasks (process — not Figma content)

| # | Task | Blocker |
|---|---|---|
| 5 | Per-state Home screenshots `01-default` … `07-tablet-landscape` in `home.md` are still "Pending" capture. | Needs the per-frame phone/tablet **node IDs** under section `755:3` (the MCP `get_metadata` overview doesn't enumerate them — must be read off the Figma canvas and dropped here). |
| 6 | Skeleton goldens — add `@PreviewTest` goldens for the 3 non-portrait skeleton variants (mobile-landscape, tablet-landscape 2-col, single-pane). | None — follow-up test work. |

## Already done (not pending)

- `QuickActionsRow` removed from the Home body; `home_quick_action_*` strings removed.
- `home-figma-responsive.md` corrected (QuickActionsRow struck; tablet-landscape re-documented as the 2-column grid) — 2026-06-10.
- Token note: `extended.offline` (`#6B7280`) has no Figma backing — tracked separately as issue **#66** (remove/remap), out of scope here.
