# W5a-4 — Phase 6 Visual Audit (Conflicts row + Tablet two-column)

> Branch: `feature/w5a-4-conflicts-tablet` (commits aca5ea9 + e9fffa7)
> Auditor: designer | Date: 2026-05-26
> Design cache: `docs/design-cache/w5a-4-conflicts-tablet.md`
> Method: golden-vs-cache + golden-vs-Figma-PNG comparison + source-token verification

## VERDICT: PASS (no blocking findings)

All three new W5a-4 goldens render the design intent. The two tokens I corrected the
brief on in Phase 2 (amber-not-red conflict badge; the two-column section mapping) both
landed correctly in code. No CRITICAL or MAJOR findings. Two MINOR notes below, neither
blocking, one of them pre-existing and out of W5a-4 scope.

## Figma MCP fetch: NO (still unreachable)
`.mcp.json` configures only the `github` channel this session — the Figma MCP server is
not wired, so `get_metadata` / `get_screenshot` on `1444:8111` could not run. As in
Phase 2, this audit compares the **rendered goldens** (which ARE the implementation
output) against (a) my design cache, (b) the on-disk 2026-05-07 post-revision Figma PNGs
in `sync-screenshots/`, and (c) the source tokens in `SyncScreen.kt` / `FoldioColors.kt`.
The tablet column proportions / pill-dock remain MEDIUM-confidence vs a live Figma
re-fetch, but the rendered golden visibly satisfies every rule the cache spec'd, so I am
comfortable passing. Recommend a one-off live Figma re-fetch of Row 4 whenever the MCP
server is restored, to close the residual confidence gap — non-blocking.

## Per-golden result

### 1. `SyncConflictsPopulatedDarkPreview` (phone, Conflicts populated) — PASS
Golden: `…/SyncScreenshotsKt/SyncConflictsPopulatedDarkPreview_…_54ade336_0.png`
| Check | Result |
|---|---|
| Conflict badge AMBER (not red) | PASS — circular amber `#F5A623` badge with `!`/ErrorOutline glyph. Source: `extended.warning` at SyncScreen.kt:621. |
| Supporting copy "2 versions · tap to resolve" | PASS — exact string, amber-tinted. `strings.xml:311` (bare `·`, no aapt2 escape). |
| Conflict section header | PASS — "CONFLICTS" + "2 items" count. |
| Conflicts chip selected + amber attention dot | PASS — blue selected chip, amber dot. |
| Row reads tappable, tap is no-op stub | PASS — whole card `clickable` → `OnConflictClick` (VM no-op, SyncViewModel.kt:178). |
| No Resolve pill / no Retry / no × clear / no progress bar | PASS — matches read-only conflict spec. |

### 2. `SyncTabletTwoColumnDarkPreview` (tablet, two-column) — PASS
Golden: `…/SyncScreenshotsKt/SyncTabletTwoColumnDarkPreview_…_90be7ca4_0.png` (1280×800dp)
| Check | Result |
|---|---|
| LEFT pane = Transferring + Queued | PASS — banner_final.png (49%, blue badge + progress bar) + tax_documents.pdf (Queued, cloud badge). Matches ruling. |
| RIGHT pane = Conflicts + Failed | PASS — proposal_v2.docx + budget_2026.xlsx (amber badges, "2 versions · tap to resolve") then Failed (quarterly_report.pdf, red badge, Retry chip, Retry all / Clear all). Matches ruling. |
| 1dp outlineVariant divider between panes | PASS — vertical divider, full body height; testTag `sync-pane-divider`. |
| Banner + chips full-width above both panes | PASS — top bar + the All/Transferring/Queued/Conflicts/Failed chip row span the full width. |
| Pill docked bottom-RIGHT, ≤360dp, not full-width | PASS — "Syncing 1 of 3 · 1 failed" at BottomEnd, `widthIn(max=360dp)`, 16dp inset (SyncScreen.kt:302-309). |
| Amber-conflict vs red-failed contrast in right column | PASS — clearly distinct. |
| testTags present | PASS — `sync-two-pane-container` / `sync-left-pane` / `sync-right-pane` / `sync-pane-divider`. |

### 3. `SyncTabletAllSyncedDarkPreview` (tablet, both panes empty) — PASS
Golden: `…/SyncScreenshotsKt/SyncTabletAllSyncedDarkPreview_…_df753c8f_0.png` (1280×800dp)
| Check | Result |
|---|---|
| Both-empty → single centred empty state, full content width | PASS — "Everything is up to date" / "Your files are synced across all your devices." centred; full-width top bar + chips above. Matches Row 4.2 ruling + SyncTwoPaneBody leftEmpty&&rightEmpty fallback (SyncScreen.kt:411-418). |

## MINOR findings (non-blocking)

### MINOR-1 (pre-existing, OUT of W5a-4 scope) — all-synced check is gray, not green
The all-synced empty state renders a **neutral gray** check (both phone
`SyncSyncedEmptyDarkPreview` and tablet `SyncTabletAllSyncedDarkPreview`), whereas the
original Figma `empty-state` Success variant (phone-E `phone-E-idle-up-to-date.png`)
shows a **green** check-cloud. Root cause: `SyncEmptyBody` uses the generic
`FoldioEmptyState` with `Icons.Default.CheckCircle`, which tints neutral. This is the
SAME rendering W5a-2/3 already shipped — NOT a W5a-4 regression (W5a-4 only reuses the
existing empty body in the both-panes-empty fallback). Flagging for a future polish pass:
the all-synced success state should tint the icon `extended.success` green to match
Figma. Owner if pursued: presentation-dev. Scope: separate from W5a-4.

### MINOR-2 (accepted deviation, documented in cache) — section header style
The Conflicts header renders as `FoldioListSectionHeader` ("Conflicts" + "2 items"
count), not the exact Figma §8b inline-link header ("Conflicts (N)" + "Resolve all"
link). This is the SAME deviation the Failed section already ships, and I documented it
as acceptable in the design cache (the "Resolve all" link is a no-op stub this wave, so
omitting it is fine). No "Resolve all" link is rendered — correct for a read-only wave.
Reconciling to the exact §8b layout is DS-header work, deferred. Non-blocking.

## Responsive-variant gate
SATISFIED. The two wide-screen goldens (`SyncTabletTwoColumnDarkPreview`,
`SyncTabletAllSyncedDarkPreview`) at 1280×800dp cover the `isWideScreen` two-column body
+ the both-empty fallback. presentation-dev recorded + validated all three. The phone
Conflicts golden covers the single-column path. No undrawn responsive variant.

## Cache update
`docs/design-cache/w5a-4-conflicts-tablet.md` Cache Status remains accurate; the
implementation matches the cache. No cache edits required beyond this audit record.
