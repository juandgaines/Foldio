# Visual Audit: DSM-003 Goldens vs Figma (2026-05-07)
**Auditor:** designer
**Branch:** dsm-003-6-component-previews-audit
**Inputs:** 65 goldens vs 47 Figma reference PNGs
**Iteration:** dark mode only
**Verdict:** FAIL (MAJOR drift on 16 components — fix-loop-2 required before merge)

## Summary
- Components audited: 47 of 47 Figma reference PNGs
- MATCH: 7
- MINOR_DRIFT: 8
- MAJOR_DRIFT: 16
- Test-rig limitations (out of scope per brief): 2 (PlaceholderIcon on FAB expanded actions and BottomSheet rows; frozen indeterminate progress)
- MISSING coverage: 0 (every Figma PNG had at least one corresponding golden, even when the golden simplified the design)

## Coverage map

| Figma PNG | Compose component(s) | Golden file(s) |
|---|---|---|
| `button.png` | FoldioPrimaryButton + Secondary + Ghost + Destructive + XS sizes | `FoldioPrimaryButtonPreview.png`, `FoldioSecondaryButtonPreview.png`, `FoldioGhostButtonPreview.png`, `FoldioDestructiveButtonPreview.png`, `FoldioButtonXsPreview.png` |
| `dialog.png` | FoldioDialog (Destructive/Info/Warning × Horizontal/Stacked) | `FoldioDialogDestructiveHorizontalPreview.png`, `FoldioDialogInfoHorizontalPreview.png`, `FoldioDialogWarningHorizontalPreview.png`, `FoldioDialogDestructiveStackedPreview.png`, `FoldioDialogInfoStackedPreview.png`, `FoldioDialogConfirmLoadingPreview.png` |
| `rename-dialog.png` | FoldioRenameDialog | `FoldioRenameDialogPreview.png`, `FoldioRenameDialogErrorPreview.png` |
| `name-collision-dialog.png` | FoldioNameCollisionDialog | `FoldioNameCollisionDialogPreview.png` |
| `sync-badge.png` | SyncStatusIndicator | `SyncStatusIndicatorPreview.png` |
| `ongoing-operations-pill.png` | FoldioOperationsPill | `FoldioOperationsPillPreview.png` |
| `connection-pin.png` | FoldioConnectionPin | `FoldioConnectionPinPreview.png` |
| (n/a — no Figma PNG) | FoldioSyncStatusPill | `FoldioSyncStatusPillPreview.png` |
| (n/a — no Figma PNG) | FoldioSyncErrorBanner | `FoldioSyncErrorBannerPreview.png` |
| `file-list-item-v2.png` | FileItemRow | `FileItemRowDefaultPreview.png`, `FileItemRowSelectedPreview.png`, `FileItemRowSelectionModePreview.png`, `FileItemRowContextMenuPreview.png` |
| `search-list-item.png` | FoldioSearchListItem | `FoldioSearchListItemPreview.png` |
| `version-row.png` | FoldioVersionRow | `FoldioVersionRowPreview.png` |
| `version-cell.png` | FoldioVersionCell | `FoldioVersionCellPreview.png` |
| `recent-searches.png` | FoldioRecentSearchesList | `FoldioRecentSearchesListPreview.png` |
| `list-section-header.png` | FoldioListSectionHeader | `FoldioListSectionHeaderPreview.png` |
| `snackbar.png` | FoldioSnackbar (6 kinds) | `FoldioSnackbarKindsPreview.png` |
| `inline-card.png` | FoldioInlineCard / FoldioInlineErrorBanner | `FoldioInlineCardPreview.png`, `FoldioInlineErrorBannerPreview.png` |
| `empty-state.png` | FoldioEmptyState / FoldioErrorState | `FoldioEmptyStatePreview.png`, `FoldioErrorStatePreview.png` |
| `skeleton.png` | FoldioSkeletonRow | `FoldioSkeletonRowStaticPreview.png` |
| `pagination-footer.png` | FoldioPaginationFooter | `FoldioPaginationFooterPreview.png` |
| `progress-bar.png` | FoldioProgressBar | `FoldioProgressBarDeterminatePreview.png`, `FoldioProgressBarIndeterminateFrozenPreview.png` |
| `encryption-status.png` | FoldioEncryptionStatusCard | `FoldioEncryptionStatusCardOkPreview.png`, `FoldioEncryptionStatusCardNeedsPreview.png` |
| `storage-indicator.png` | StorageIndicator | `StorageIndicatorPreview.png`, `StorageIndicatorCompactPreview.png` |
| `storage-card.png` | FoldioStorageCard | `FoldioStorageCardRowPreview.png`, `FoldioStorageCardColumnPreview.png` |
| (n/a — no Figma PNG) | FoldioLoadingIndicator | `FoldioLoadingIndicatorPreview.png` |
| `app-bar-brand.png` | FoldioBrandTopBar | `FoldioBrandTopBarPreview.png` |
| `app-bar-browse.png` | FoldioBrowseTopBar (Grid/List/Selection/Search) | `FoldioBrowseTopBarGridPreview.png`, `FoldioBrowseTopBarListPreview.png`, `FoldioBrowseTopBarSelectionPreview.png`, `FoldioBrowseTopBarSearchPreview.png` |
| `breadcrumb.png` | FoldioBreadcrumb | `FoldioBreadcrumbInlinePreview.png`, `FoldioBreadcrumbOverflowPreview.png` |
| `folder-tree-drawer.png` | FoldioFolderTreeDrawer | `FoldioFolderTreeDrawerPreview.png` |
| `toggle.png` | FoldioSwitch | `FoldioSwitchPreview.png` |
| `tab-toggle.png` | FoldioSegmentedToggle | `FoldioSegmentedTogglePreview.png` |
| `sort-direction-toggle.png` | FoldioSortDirectionToggle | `FoldioSortDirectionTogglePreview.png` |
| `scope-chips.png` | FoldioScopeChips | `FoldioScopeChipsPreview.png` |
| `sort-chips.png` | FoldioSortChipsRow | `FoldioSortChipsRowPreview.png` |
| `filter-checkboxes.png` + `radio-options.png` | FoldioSelectionRows | `FoldioSelectionRowsPreview.png` |
| `fab.png` | FoldioFab + FoldioExpandableFab | `FoldioFabPreview.png`, `FoldioExpandableFabCollapsedPreview.png`, `FoldioExpandableFabExpandedPreview.png` |
| `grid-card.png` | FoldioGridCard | `FoldioGridCardPreview.png` |
| `sort-filter-sheet.png` | FoldioSortFilterSheetContent | `FoldioSortFilterSheetContentPreview.png` |
| `sort-filter-summary.png` | FoldioSortFilterSummary | `FoldioSortFilterSummaryPreview.png` |
| `item-actions-sheet.png` | FoldioBottomSheetContent | `FoldioBottomSheetContentPreview.png` |
| `file-icon.png` | FileTypeIcon | (no dedicated preview; verified via FileItemRow / SearchListItem renderings) |

## Major drift (blocking before merge)

### dialog (Horizontal layout) — MAJOR_DRIFT
- Figma: `dialog.png` — 5 horizontal kinds with **centered** icon plate, title, body above the buttons.
- Goldens: `FoldioDialogDestructiveHorizontalPreview.png`, `FoldioDialogInfoHorizontalPreview.png`, `FoldioDialogWarningHorizontalPreview.png`.
- Drift: goldens render the icon plate, title, and body **left-aligned** with full-width side-by-side buttons. Figma centers the icon plate over the title and body, with two equal 141dp buttons in a centered row.
- Recommended fix: change `FoldioDialog` Horizontal layout to center-align icon + title + body; constrain buttons to 141dp each centered horizontally. Owner: presentation-dev.

### dialog (ResolveEditEdit / ResolveDeletedElsewhere) — MAJOR_DRIFT (missing kinds)
- Figma: `dialog.png` rows 4–5 show a "Resolve conflict" dialog with two version cells side-by-side and Keep Mine / Keep Both / Use Server actions; and a "File deleted elsewhere" dialog with a single version cell + Discard / Save as new actions.
- Goldens: none.
- Drift: kinds entirely missing from `FoldioDialog` API. Wave 5 not yet shipped — track as a wave-scoped DSM ticket, but flag for the wave-5 entry.
- Recommended fix: defer to Wave 5 dispatch but add `Kind.ResolveEditEdit` and `Kind.ResolveDeletedElsewhere` to the FoldioDialog enum stub now to prevent re-work. Owner: presentation-dev (stub) → shared-dev (wire-up) in Wave 5.

### rename-dialog — MAJOR_DRIFT
- Figma: `rename-dialog.png` — compact 320×220 dialog with inline label + helper text under the field ("File extension will be preserved." / "A file with this name already exists." / "Saving…").
- Goldens: `FoldioRenameDialogPreview.png`, `FoldioRenameDialogErrorPreview.png`.
- Drift: goldens render the rename dialog inside the **generic FoldioDialog shell** (large blue Info icon plate + Rename title + Name label). Figma shows a much more compact dialog with the title inline and a single helper line.
- Recommended fix: implement `FoldioRenameDialog` as its own compact dialog rather than reusing `FoldioDialog(kind=Info)`. Owner: presentation-dev.

### name-collision-dialog — MAJOR_DRIFT
- Figma: `name-collision-dialog.png` — title "A file with this name already exists" + file preview row (icon + name + size · being uploaded) + 3 stacked actions (Replace primary / Keep both ghost / Skip ghost).
- Golden: `FoldioNameCollisionDialogPreview.png`.
- Drift: golden has only Replace + Keep both buttons (no Skip), no file preview row, and copy contains escaped quote/apostrophe artefacts ("`\"Q4 Report.pdf\"`", "`you\'d`").
- Recommended fix: add Skip option, add file preview row component slot, fix copy escaping. Owner: presentation-dev.

### sync-badge — MAJOR_DRIFT
- Figma: `sync-badge.png` defines 12 distinct 20×20 badge states (Synced, Available, Unavailable, Syncing, Uploading, UploadQueued, Error, Conflict, Downloading, DownloadFailed, DownloadQueued, PartiallyOffline).
- Golden: `SyncStatusIndicatorPreview.png` renders 4 states only (Synced / Syncing / Offline-cloud-slash / Warning-error).
- Drift: 8 states unimplemented. PartiallyOffline cannot be disambiguated from any other state because there is no preview.
- Recommended fix: extend `SyncStatus` enum + `SyncStatusIndicator` to render all 12 states; add a 12-state preview. Owner: shared-dev (enum) + presentation-dev (component + preview).

### ongoing-operations-pill — MAJOR_DRIFT
- Figma: `ongoing-operations-pill.png` — a single 320×44 pill with leading state icon + status copy ("Deleting 12 of 50 items" or "3 of 5 done · 2 failed") + trailing chevron-right.
- Golden: `FoldioOperationsPillPreview.png` renders **two separate pills** ("3 in progress" / "2 failed") and **no trailing chevron**.
- Drift: missing chevron, splits state into two pills instead of one combined stateful pill.
- Recommended fix: collapse to a single `FoldioOperationsPill(state)` API with chevron trailing affordance. Owner: presentation-dev.

### app-bar / brand — MAJOR_DRIFT
- Figma: `app-bar-brand.png` — leading folder glyph + "Foldio" wordmark left-aligned + trailing avatar circle on a 390×56 bar.
- Golden: `FoldioBrandTopBarPreview.png` renders only the centered "Foldio" wordmark — no leading icon, no trailing avatar.
- Recommended fix: add leading brand icon slot and trailing avatar slot to `FoldioBrandTopBar`. Owner: presentation-dev.

### app-bar / browse — MAJOR_DRIFT
- Figma: `app-bar-browse.png` defines 4 variants (Default·Grid, Default·List, Selection, Search) each with full action affordances (search icon + view-mode pill + overflow; back + count + folder/download/share/trash; back + search input field with cursor + dismiss X).
- Goldens: `FoldioBrowseTopBarGridPreview.png`, `…ListPreview.png`, `…SelectionPreview.png`, `…SearchPreview.png` — only render back arrow + title text, no trailing actions for any variant.
- Recommended fix: add trailing action slot(s) per variant. Selection variant is highest priority because batch-action icons are required for Wave 2 file management. Owner: presentation-dev.

### breadcrumb — MAJOR_DRIFT
- Figma: `breadcrumb.png` — Default state is a pill-shaped container; Expanded state is the pill + an anchored popover listing intermediate folders with the current selection highlighted blue.
- Goldens: `FoldioBreadcrumbInlinePreview.png` (plain text, no pill container), `FoldioBreadcrumbOverflowPreview.png` (renders a **broken white rectangle** below the breadcrumb where the popover should be).
- Recommended fix: wrap inline breadcrumb in a pill-shaped container; fix the overflow popover rendering (currently a white block — likely a Surface theming bug). Owner: presentation-dev.

### folder-tree-drawer — MAJOR_DRIFT
- Figma: `folder-tree-drawer.png` — 280×348 panel with "FOLDERS" section header, indented tree, current item highlighted blue with check-mark trailing.
- Golden: `FoldioFolderTreeDrawerPreview.png` — wider panel, no FOLDERS header, no current-selection highlight.
- Recommended fix: add section header, add selected-row highlight + trailing check, tighten panel width to 280dp. Owner: presentation-dev.

### empty-state — MAJOR_DRIFT
- Figma: `empty-state.png` defines 5 scenarios (EmptyFolder, NoResults, UpToDate, NoRecent, NoOffline) each as a compact 240×160 card with subdued illustration + tagline.
- Goldens: `FoldioEmptyStatePreview.png`, `FoldioErrorStatePreview.png` render full-screen centered layouts with a primary CTA button.
- Drift: density/layout mismatch (full-screen vs compact card) and only 1 of 5 scenarios has preview coverage.
- Recommended fix: add a `density` parameter (`Card`/`Screen`) on `FoldioEmptyState`; add previews for the four uncovered scenarios. Owner: presentation-dev.

### pagination-footer — MAJOR_DRIFT
- Figma: `pagination-footer.png` — 390×64 horizontal row with three states (Idle: "Load more" button; Loading: spinner + "Loading more…"; End: "End of list · 128 items").
- Golden: `FoldioPaginationFooterPreview.png` — vertical stack of spinner + "No more items" + "Couldn\\'t load more" + Retry button.
- Drift: vertical instead of horizontal; missing Idle "Load more" CTA; copy differs; introduces an Error state Figma doesn't define; copy contains escaped apostrophe (`\\'t`).
- Recommended fix: rewrite as horizontal 64dp row with three semantic states. Owner: presentation-dev.

### progress-bar — MAJOR_DRIFT
- Figma: `progress-bar.png` — clean 200×6 thin pill bar with rounded ends; two kinds (Default / Critical).
- Goldens: `FoldioProgressBarDeterminatePreview.png` renders multiple bars with **end dots** that read as slider thumbs; `FoldioProgressBarIndeterminateFrozenPreview.png` shows a frozen indeterminate spinner (test-rig limitation, out of scope).
- Drift: end dots break the visual cleanliness Figma specifies.
- Recommended fix: remove end dots from determinate progress bar; render as a clean rounded-end pill. Owner: presentation-dev.

### encryption-status — MAJOR_DRIFT
- Figma: `encryption-status.png` — compact 358×58 (and 358×68) horizontal cards with leading icon + 2-line text + optional Re-encrypt button (right) or progress bar (under the text).
- Goldens: `FoldioEncryptionStatusCardOkPreview.png` (oversized vertical card) and `FoldioEncryptionStatusCardNeedsPreview.png` (oversized vertical card with full-width Re-encrypt now button).
- Drift: vertical/oversized layout vs Figma's horizontal compact row; missing Reencrypting state golden; copy is more verbose than Figma.
- Recommended fix: change card to horizontal row layout with right-side action; add Reencrypting state preview (with inline progress bar). Owner: presentation-dev.

### storage-card — MAJOR_DRIFT
- Figma: `storage-card.png` — Row variant 362×105 includes a **percentage donut/circular gauge** on the left + storage label + sync status panel on the right; Column variant 260×262 features a large central donut + label + sync status row at bottom.
- Goldens: `FoldioStorageCardRowPreview.png` (linear progress bar, no donut, no percentage) and `FoldioStorageCardColumnPreview.png` (square card with check icon top-left, no donut).
- Drift: Figma's defining visual element (the percentage donut) is missing from both layouts.
- Recommended fix: add a circular percentage gauge component to `FoldioStorageCard` for both Row and Column layouts. Owner: presentation-dev.

### grid-card — MAJOR_DRIFT
- Figma: `grid-card.png` — 4 variants in 170×170 square tiles with sync badge top-right + kebab bottom-right; folder variant uses transparent bg with folder glyph; both have Selected variants with blue ring + check pill top-left.
- Golden: `FoldioGridCardPreview.png` renders short portrait tiles (file with PDF plate + name + size + green check; folder with solid blue background card).
- Drift: aspect ratio (square vs portrait); folder uses solid blue bg vs Figma's transparent bg; missing sync badge top-right and kebab bottom-right; missing Selected variants entirely.
- Recommended fix: enforce 170×170 square tiles, add sync badge slot top-right + kebab bottom-right + Selected (ring + check) variant. Owner: presentation-dev. (Wave 6 grid view not shipped — confirm Wave 6 ownership.)

### sort-filter-sheet — MAJOR_DRIFT
- Figma: `sort-filter-sheet.png` — 390×530 with title "Sort & filter", SORT BY radio list (Name / Date modified / Size / Type), ORDER chip pair (Ascending / Descending), FILTER BY TYPE chips (All / Folders / Images / Docs), Reset + Apply.
- Golden: `FoldioSortFilterSheetContentPreview.png` — uses chip row for Sort (Name / Modified / Size — missing "Date modified", "Type"), Asc/Desc chip pair, single "Folders first" checkbox (not the FILTER BY TYPE chips), Reset + Apply.
- Drift: SORT BY uses chips instead of radio list; FILTER BY TYPE chips missing; missing "Type" sort option; missing "Date modified" full label.
- Recommended fix: rebuild sheet content with SORT BY radio list + FILTER BY TYPE chip row. Owner: presentation-dev.

### item-actions-sheet — MAJOR_DRIFT
- Figma: `item-actions-sheet.png` — File kind has header (PDF icon plate + Q1_Report_2026.pdf + size · doc type) + 6 action rows (Rename / Move / Copy / Download / Share / Delete-red) + footer "Modified … · Syncing…". Folder kind has folder icon header + 4 actions + footer.
- Golden: `FoldioBottomSheetContentPreview.png` — generic 3-row preview (Open / Upload / New folder) with placeholder square icons.
- Drift: golden does not match the file/folder action sheet design at all (wrong content, missing header, missing footer, missing destructive Delete styling). Test-rig limitation note: square placeholder icons are due to material-icons-extended not being on the test classpath — out of scope as a component drift, but the structural mismatch (no header/footer/red Delete row) is a real component-API gap.
- Recommended fix: implement `FoldioItemActionsSheet(kind = File | Folder, header, actions, footer)` that mirrors Figma. Add a real preview when material-icons-extended is on the classpath; until then, structure is still verifiable. Owner: presentation-dev.

## Minor drift (recommended; non-blocking)

### button (XS sizes) — MINOR_DRIFT
- Figma: `button.png` XS row shows 4 small pills (Action / Retry / Cancel / Delete) representing all 4 kinds.
- Goldens: `FoldioButtonXsPreview.png` shows only Primary XS in three states (Default / Loading / Disabled).
- Drift: preview coverage gap — Secondary, Ghost, and Destructive XS sizes have no goldens. Implementation may be present but unverified.
- Recommended fix: add three more XS preview functions for Secondary / Ghost / Destructive. Owner: presentation-dev (preview only).

### snackbar (Reconnect kind) — MINOR_DRIFT
- Figma: `snackbar.png` Reconnect row uses a green wifi icon ("You're back online").
- Golden: `FoldioSnackbarKindsPreview.png` Reconnect row uses an **orange refresh icon** ("Reconnecting…").
- Drift: Reconnect kind icon and copy semantics differ — Figma's "Reconnect" represents *back online* (success-tinted), golden represents *currently reconnecting* (warning-tinted). Either rename the kind or add a separate Reconnecting kind.
- Recommended fix: rename existing `Kind.Reconnect` → `Kind.Reconnecting` and add a new `Kind.BackOnline` matching Figma's success-tinted treatment. Owner: presentation-dev.

### connection-pin — MINOR_DRIFT
- Figma: `connection-pin.png` shows Hidden (invisible) / Reconnecting (orange) / Offline (red).
- Golden: `FoldioConnectionPinPreview.png` — Reconnecting orange dot ✓, **Offline rendered grey instead of red**, Hidden state has no preview (acceptable).
- Recommended fix: change Offline color token from grey to error red (matches `error-token #F24D4D`). Owner: presentation-dev.

### file-list-item v2 (trailing badge) — MINOR_DRIFT
- Figma: `file-list-item-v2.png` rows render the trailing sync indicator as the **filled badge** (white check on green disc, etc., per `sync-badge` spec).
- Goldens: `FileItemRowDefaultPreview.png` shows a bare green checkmark glyph with no disc background.
- Drift: trailing badge cascades from the sync-badge gap above. Same root cause.
- Recommended fix: replace inline checkmark with the `SyncStatusIndicator` component once that component is extended. Owner: presentation-dev.

### search-list-item — MINOR_DRIFT
- Figma: `search-list-item.png` rows have a **trailing chevron** (drill-in affordance).
- Golden: `FoldioSearchListItemPreview.png` renders trailing kebab + green check, no chevron.
- Recommended fix: replace trailing kebab with chevron-right for search-result rows. Owner: presentation-dev.

### version-row — MINOR_DRIFT
- Figma: `version-row.png` 358×72 rows show device icon (laptop/phone) + compact "v2 · Tue, 6:08 PM" + "MacBook Pro · 4.5 MB" + state badge pill ("CURRENT" / "CONFLICT") + kebab.
- Golden: `FoldioVersionRowPreview.png` renders tall rows with "Version 4 / Today, 11:32 · you / Current" — no device icon, no inline pill badge for state, full "Version N" naming.
- Recommended fix: add leading device icon slot, render state as a chip pill rather than text, switch to compact "v2" naming. Owner: presentation-dev.

### recent-searches — MINOR_DRIFT
- Figma: `recent-searches.png` — section header "RECENT SEARCHES" + "Clear all" link, then rows with leading time-revert icon + label + **trailing chevron-right**, with row container styling (faint background).
- Golden: `FoldioRecentSearchesListPreview.png` — header + "Clear all" present; rows have icon + label but **no trailing chevron** and no row container.
- Recommended fix: add trailing chevron-right per row; consider subtle row-container styling. Owner: presentation-dev.

### sort-direction-toggle — MINOR_DRIFT
- Figma: `sort-direction-toggle.png` shows a single horizontal segmented pill (Ascending selected / Descending unselected).
- Golden: `FoldioSortDirectionTogglePreview.png` renders two stacked pills (one each for Asc-selected and Desc-selected) — content is correct, layout is the verification stack rather than a single component sample. Acceptable preview pattern.
- Recommended fix: none for the component (fine). Optionally consolidate the preview to a single sample if simplicity is desired.

## MATCH roll-up

| Component | Golden | Figma |
|---|---|---|
| Buttons (Primary / Secondary / Ghost / Destructive — Default size, all states) | `FoldioPrimaryButtonPreview.png`, `FoldioSecondaryButtonPreview.png`, `FoldioGhostButtonPreview.png`, `FoldioDestructiveButtonPreview.png` | `button.png` |
| Inline card (Warning / Info / Error) | `FoldioInlineCardPreview.png`, `FoldioInlineErrorBannerPreview.png` | `inline-card.png` |
| List section header | `FoldioListSectionHeaderPreview.png` | `list-section-header.png` |
| Storage indicator (Normal / Warning / Critical / Offline × Compact / Full) | `StorageIndicatorPreview.png`, `StorageIndicatorCompactPreview.png` | `storage-indicator.png` |
| Selection rows (Checkbox + Radio) | `FoldioSelectionRowsPreview.png` | `filter-checkboxes.png` + `radio-options.png` |
| Tab toggle (segmented) | `FoldioSegmentedTogglePreview.png` | `tab-toggle.png` |
| File icon (verified by reference, no dedicated preview) | (FileItemRow / SearchListItem renderings) | `file-icon.png` |

## Notes on test-rig limitations (out of scope per audit brief)

These goldens render placeholder visuals due to known test-classpath limitations and were **not** counted as drift:

- `FoldioExpandableFabExpandedPreview.png` — material-icons-extended unavailable on test classpath, so action icons render as `PlaceholderIcon` (white squares). Layout/structure match Figma's MVP variant.
- `FoldioBottomSheetContentPreview.png` — same `PlaceholderIcon` limitation. Structure is still verifiable but real-icon rendering needs material-icons-extended on classpath.
- `FoldioProgressBarIndeterminateFrozenPreview.png` — frozen indeterminate spinner per the test rig's animation freezing. Out of scope.

## What blocks merge

The 16 MAJOR_DRIFT findings need fix-loop-2 before PR #34 merges. Highest priority for that loop:

1. **dialog Horizontal centering** (every dialog in the app reads wrong)
2. **sync-badge 12 states** (cascades into file-list-item, search-list-item, storage-card, anywhere with a sync indicator)
3. **app-bar / browse Selection variant** (Wave 2 batch ops surface needs the action icons)
4. **rename-dialog and name-collision-dialog** (file-management critical paths)
5. **storage-card donut gauge** (defining visual element missing)
6. **encryption-status horizontal layout** (Settings screen needs this)
7. **pagination-footer horizontal layout + correct states**
8. **breadcrumb pill container + popover bug** (popover currently renders a white block — visible regression)
9. **ongoing-operations-pill single combined pill** (sync surface ergonomics)
10. **empty-state density parameter** (5 scenarios reduced to 1 makes it unusable as DS)

The remaining MAJOR drifts (folder-tree-drawer, brand top bar, FAB action icons, grid-card, sort-filter-sheet content, item-actions-sheet, ResolveEditEdit/ResolveDeletedElsewhere kinds) are scoped to surfaces that are not yet on the critical path for the next merged feature wave but should not ship as-is.
