# Home — Figma & Design Pending Tasks

Consolidated tracker for Home design work that is **blocked** (Figma edit access for
`juandavidgaines@gmail.com`) or deferred for a controlled follow-up. Created
2026-06-10. Mirrors the format of `auth-figma-pending-tasks.md`.

> **2026-06-11 — Home reconciliation batch shipped.** The following are DONE and
> removed from this tracker: tablet-landscape **2-column Recents grid** (#250);
> `home-figma-responsive.md` correction (#251); the **"Available offline" section**
> + offline-banner copy ("You're offline — showing offline files") + **"See all" →
> Offline Files** routing (closes **#70**) + items⨯downloads Room `@Relation` and
> full `core/database` consolidation (#254); the **8-item Home polish**
> (SSE-debounced auto-refresh, Search removed from top bar, "Can't reach server"
> error banner, full-error CTA grouping, empty-state CTA, first-load shimmer
> skeletons); `QuickActionsRow` + `home_quick_action_*` removal; and
> bare-apostrophe strings (closes **#65**). Only the items below remain.

> **Cross-ref:** cross-feature gaps → `docs/pending/figma-impl-gaps.md`; deeper Home
> recon + per-state specs → `home.md` / `home-recon.md` / `home-figma-responsive.md`.

## Figma edits needed (blocked on Figma edit access)

| # | Task | Blocker | GitHub | Figma node |
|---|------|---------|--------|------------|
| 1 | **Error banner** — confirm the `FoldioInlineCard kind=ERROR` component carries the **X-to-close** glyph; copy is "Can't reach server" (no retry button — pull-to-refresh is the retry). Code shipped; Figma frame pending. | Figma authoring | — | `755:3` |
| 2 | **Offline-banner color** — copy shipped ("You're offline — showing offline files"); the **color is undecided**: code uses `InlineCardKind.WARNING` (amber), recon suggests `kind=Info` (blue `#4f8ef7`). Pick one + align Figma. Tied to #6. | Figma authoring + color decision | #66 | `755:3` |
| 3 | **Empty state** — shipped "No files yet" adds a "Create a file" CTA + elevated card (`extended.surfaceElevated` + `outlineSubtle`, 14dp); Figma shows bare CARD text. Add the CTA + card container to the frame. | Figma authoring | — | `755:3` |
| 4 | **"Available offline" section** — the offline swap (header "Available offline", "See all", pinned-file list in the Home row layout, "No offline files" empty card) shipped in #254 but has **no Figma frames**. Author them under the Home section. | Figma authoring | — | `755:3` |

## Design decisions — open (Figma underspecifies)

| # | Task | Blocker | GitHub | Figma node |
|---|------|---------|--------|------------|
| 5 | **First-launch / empty Home — breakdown card**: collapse `FoldioStorageBreakdownCard` to 0-height, or render it with all-"Empty" rows? Deferred at W4.5, still unresolved (`home.md` §219/§364). | Product/design decision | — | `755:3` |
| 6 | **`extended.offline` token** — `#6B7280` has no Figma backing; remove the orphan token, or remap to Info blue `#4f8ef7` (wide blast radius → its own DSM PR). Tied to #2. | Decision + DSM PR | #66 | — |

## Capture + golden tasks (process — not Figma content)

| # | Task | Blocker |
|---|------|---------|
| 7 | Per-state Home screenshots `01-default` … `07-tablet-landscape` (`home.md`) still **Pending** capture. | Per-frame phone/tablet node IDs under `755:3` (MCP `get_metadata` overview doesn't enumerate them — read off the canvas + drop here). |
| 8 | Skeleton goldens — `@PreviewTest` goldens for the 3 non-portrait skeleton variants (mobile-landscape, tablet-landscape 2-col, single-pane). | None — follow-up test work. |
| 9 | Body goldens (`home.md` §636) — add the **missing `HomeMobileLandscapeDefault`**; re-render `HomeTabletPortraitDefault` + `HomeTabletLandscapeDefault` **with the NavigationRail chrome**. | None — follow-up test work. |
