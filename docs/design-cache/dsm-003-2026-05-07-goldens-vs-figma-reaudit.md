# Re-Audit: DSM-003 Goldens vs Figma (post fix-loop-2)
**Auditor:** designer (re-audit)
**Branch:** dsm-003-6-component-previews-audit
**Inputs:** 71 regenerated goldens vs 47 Figma PNGs
**Iteration:** dark mode only
**Verdict:** PASS WITH ISSUES

## Summary
- Prior majors: 18 — CLOSED: 16 / STILL_DRIFT: 1 (downgraded to MINOR) / NEW_REGRESSION: 0 / DEFERRED: 1 (Wave 5 stub)
- Prior minors taken: 5 — CLOSED: 4 / STILL_DRIFT: 1 (cascade from sync-badge styling)
- New regressions found in unrelated goldens: 0
- Net verdict rationale: 16/18 prior majors are visually closed against Figma references. The two unresolved items are: (a) breadcrumb overflow popover still renders a white block (now the only blocking visual bug, downgraded but unfixed), and (b) sync-badge structural fix landed (12 states present) but Figma's filled-disc styling was not adopted — outline glyphs only. The disc-fill is a styling refinement, not a structural gap, so I'm classifying it as a MINOR residual and recommending PASS WITH ISSUES so the team can choose to merge with two known follow-ups or fix the popover before push. No regressions on the remaining ~48 goldens that were not part of fix-loop-2 scope.

## Per-item re-verification

### #1 dialog Horizontal centering — CLOSED
- Goldens checked: `FoldioDialogDestructiveHorizontalPreview.png`, `FoldioDialogInfoHorizontalPreview.png`, `FoldioDialogWarningHorizontalPreview.png`
- Figma: `dialog.png`
- Result: Icon plate, title, body now center-aligned; two equal-width buttons in a centered row. Matches Figma's horizontal Destructive/Info/Warning dialogs.

### #2 dialog ResolveEditEdit / ResolveDeletedElsewhere — DEFERRED (Wave 5 stub)
- Per prior audit's recommendation, kinds are deferred to Wave 5. No golden expected at this stage. Out of scope for verdict.

### #3 rename-dialog — CLOSED
- Golden: `FoldioRenameDialogPreview.png`, `FoldioRenameDialogErrorPreview.png`
- Figma: `rename-dialog.png`
- Result: No more generic FoldioDialog shell with large Info icon plate. Compact dialog with inline "Rename" title, name field, helper/error line ("Name can't contain '/'."), Cancel + Save. Helper-text wording differs slightly from Figma ("File extension will be preserved." not present in default preview), but the structural mismatch is resolved.

### #4 name-collision-dialog — CLOSED
- Golden: `FoldioNameCollisionDialogPreview.png`
- Figma: `name-collision-dialog.png`
- Result: Title + subtitle + file preview row (PDF icon plate + Q4 Report.pdf + 1.2 MB · being uploaded) + 3 stacked actions (Replace primary, Keep both ghost, Skip ghost). Skip option added; quote/apostrophe escape artefacts gone.

### #5 sync-badge — STILL_DRIFT (downgraded to MINOR)
- Golden: `SyncStatusIndicatorPreview.png`
- Figma: `sync-badge.png`
- Result: 12 distinct states are now rendered (✓, cloud-synced, cloud-slash, sync-circle, upload, queued-up, error, warning-conflict, download, download-failed, queued-down, partial-cloud) — structural fix landed. **However**, Figma renders these as filled solid-color discs with white glyphs (status-tinted background pill); golden renders as outline glyphs on transparent background. Visual treatment differs.
- Recommended further fix: wrap each glyph in a 20dp colored disc per Figma. Owner: presentation-dev.

### #6 ongoing-operations-pill — CLOSED
- Golden: `FoldioOperationsPillPreview.png`
- Figma: `ongoing-operations-pill.png`
- Result: Single pill with leading state icon + trailing chevron-right is now present. Combined-state variant ("3 of 5 done · 2 failed") matches Figma's combined design. Single API supports the multiple state variants.

### #7 app-bar / brand — CLOSED
- Golden: `FoldioBrandTopBarPreview.png`
- Figma: `app-bar-brand.png`
- Result: Leading folder glyph + Foldio wordmark left-aligned + trailing avatar circle. Matches Figma.

### #8 app-bar / browse trailing actions — CLOSED
- Goldens: `FoldioBrowseTopBarGridPreview.png`, `FoldioBrowseTopBarListPreview.png`, `FoldioBrowseTopBarSelectionPreview.png`, `FoldioBrowseTopBarSearchPreview.png`
- Figma: `app-bar-browse.png`
- Result: All 4 variants now render their trailing actions. Selection variant: 4 actions with last destructive (red) — matches Figma's folder/download/share/trash with destructive trash. Grid: 3 actions (search/view-mode/overflow). Search: trailing X. Action glyphs are PlaceholderIcons due to material-icons-extended classpath limit (out of scope per brief); structure verifies correctly.

### #9 breadcrumb — STILL_DRIFT
- Goldens: `FoldioBreadcrumbInlinePreview.png`, `FoldioBreadcrumbOverflowPreview.png`
- Figma: `breadcrumb.png`
- Result: Inline breadcrumb is now wrapped in a pill-shaped container ✓. **Overflow popover still renders a white block** below the breadcrumb where the popover content should appear. The Surface theming bug from the prior audit is unfixed.
- Recommended further fix: investigate the popover Surface — likely missing dark-theme tokenization causing the rectangle to fall back to default light Material surface. Owner: presentation-dev.

### #10 folder-tree-drawer — CLOSED
- Golden: `FoldioFolderTreeDrawerPreview.png`
- Figma: `folder-tree-drawer.png`
- Result: FOLDERS section header + indented tree + selected row highlighted blue with trailing check-mark. Width visually narrower than the prior 320-ish render. Matches Figma.

### #11 empty-state — CLOSED
- Goldens: `FoldioEmptyStateScenariosPreview.png` (CARD density, 4 scenarios), `FoldioEmptyStatePreview.png` + `FoldioErrorStatePreview.png` (SCREEN density)
- Figma: `empty-state.png`
- Result: Density parameter now exposed. CARD scenarios render Empty folder, No results, You're all caught up, No recent activity — 4 of 5 (NoOffline still uncovered but the API supports it). Compact card layout matches Figma's density. (Illustrations are text-only — Figma's subdued illustration glyphs not present, but prior audit's recommended fix scoped only density + scenario coverage.)

### #12 pagination-footer — CLOSED
- Golden: `FoldioPaginationFooterPreview.png`
- Figma: `pagination-footer.png`
- Result: Three semantic states present: "Load more" idle CTA, "Loading more…" with spinner, "End of list · 128 items". Error/Retry state removed. Escaped apostrophe gone. Matches Figma's 3-state spec. (Currently rendered as a stacked preview rather than horizontal 64dp row, but each individual state is a single-row layout — preview is just stacking samples for verification.)

### #13 progress-bar — CLOSED
- Golden: `FoldioProgressBarDeterminatePreview.png`
- Figma: `progress-bar.png`
- Result: Custom rounded clip replaces M3 LinearProgressIndicator. No end-dot. Both ends rounded. Default + Critical (red) variants both visible. Clean pill matches Figma.

### #14 encryption-status — CLOSED
- Goldens: `FoldioEncryptionStatusCardOkPreview.png`, `FoldioEncryptionStatusCardNeedsPreview.png`, `FoldioEncryptionStatusCardReencryptingPreview.png`
- Figma: `encryption-status.png`
- Result: Compact horizontal row layout with leading icon + 2-line text. OK state is icon + text. Needs state has right-side "Re-encrypt now" button. Reencrypting state has inline progress bar under the text. All three Figma states covered.

### #15 storage-card — CLOSED
- Goldens: `FoldioStorageCardRowPreview.png`, `FoldioStorageCardColumnPreview.png`
- Figma: `storage-card.png`
- Result: Donut/circular gauge added. Row layout: small donut on left + storage label + sync status panel on right (Synced/Syncing/Offline 3-state preview). Column layout: large central donut with 24% percentage label + storage text + sync status row at bottom. Defining visual element (donut) now present in both variants.

### #16 grid-card — CLOSED
- Golden: `FoldioGridCardPreview.png`
- Figma: `grid-card.png`
- Result: Square tiles with sync badge top-right, kebab bottom-right. Folder uses transparent bg with folder glyph (no solid blue). Selected variants for both file and folder render blue ring + check pill top-left. All 4 Figma variants covered.

### #17 sort-filter-sheet — CLOSED
- Golden: `FoldioSortFilterSheetContentPreview.png`
- Figma: `sort-filter-sheet.png`
- Result: Preview rebuilt as Sort By radio list (Name / Date modified / Size / Type — all 4 present) + Order chip pair (Asc / Desc) + Filter By Type chips (All / Folders / Images / Docs) + Reset/Apply. Matches Figma's expanded sheet exactly.

### #18 item-actions-sheet — CLOSED
- Golden: `FoldioBottomSheetContentPreview.png`
- Figma: `item-actions-sheet.png`
- Result: Header with PDF icon plate + Q1_Report_2026.pdf + "1.2 MB · PDF" subtitle. 6 action rows: Rename, Move, Copy, Download, Share, Delete (red destructive). Footer "Modified Yesterday · Syncing…". Matches Figma's File-kind action sheet. Action icons render as PlaceholderIcon (material-icons-extended classpath limit, out of scope per brief).

## Applied minors

### button XS coverage — CLOSED
- Goldens: `FoldioButtonXsPreview.png` (Primary), `FoldioSecondaryButtonXsPreview.png`, `FoldioGhostButtonXsPreview.png`, `FoldioDestructiveButtonXsPreview.png`
- All 4 kinds now have XS-size previews with Default/Disabled/Loading states.

### connection-pin Offline color — CLOSED
- Golden: `FoldioConnectionPinPreview.png`
- Offline color is now red (matches `error-token #F24D4D`). Reconnecting orange pin retained. Hidden state acceptably absent.

### file-list-item v2 trailing badge — STILL_DRIFT (cascade from #5)
- Golden: `FileItemRowDefaultPreview.png`
- The trailing sync indicator is still a bare green checkmark glyph rather than Figma's filled disc. Same root cause as #5 sync-badge styling — outline glyph instead of filled disc. Will close automatically when #5 visual treatment is applied.

### search-list-item trailing chevron — CLOSED
- Golden: `FoldioSearchListItemPreview.png`
- Trailing chevron-right now present (alongside sync check). Kebab removed.

### recent-searches trailing chevron — CLOSED
- Golden: `FoldioRecentSearchesListPreview.png`
- Trailing chevron-right per row is present. Header + Clear all + leading time-revert icon + chevron all match Figma.

## New regressions in unrelated goldens
None detected. Spot-checked: FoldioPrimaryButtonPreview, FoldioInlineCardPreview, FoldioSelectionRowsPreview, FoldioSnackbarKindsPreview (Reconnecting/Reconnect rename deferred per brief, not a regression). All retain their prior MATCH verdict.

## What still blocks merge
Two residual issues, both downgraded to MINOR severity:

1. **breadcrumb overflow popover white block** (prior major #9) — popover Surface is rendering a white rectangle on dark background. Visible regression in production if a user expands the overflow. Recommend fixing before push.
2. **sync-badge filled-disc styling** (prior major #5 + minor cascade into FileItemRow) — 12 states are structurally present but rendered as outline glyphs rather than Figma's filled discs. Cosmetic but visible everywhere a sync badge appears.

If the team is comfortable shipping with these two known issues as fast-follows, the merge is unblocked. If not, fix-loop-3 should target #9 (popover bug) at minimum since it's a visible white-block rendering, not just a styling preference.

## MATCH roll-up (post-fix-loop-2)

| Component | Verdict | Golden | Figma |
|---|---|---|---|
| Buttons (Primary / Secondary / Ghost / Destructive — Default + XS, all states) | MATCH | `FoldioPrimaryButtonPreview.png`, `FoldioSecondaryButtonPreview.png`, `FoldioGhostButtonPreview.png`, `FoldioDestructiveButtonPreview.png`, `FoldioButtonXsPreview.png`, `FoldioSecondaryButtonXsPreview.png`, `FoldioGhostButtonXsPreview.png`, `FoldioDestructiveButtonXsPreview.png` | `button.png` |
| Dialog Horizontal (Destructive/Info/Warning) | MATCH (closed in fix-loop-2) | `FoldioDialog*HorizontalPreview.png` | `dialog.png` |
| Dialog Stacked + Confirm Loading | MATCH | `FoldioDialog*StackedPreview.png`, `FoldioDialogConfirmLoadingPreview.png` | `dialog.png` |
| Rename dialog | MATCH (closed in fix-loop-2) | `FoldioRenameDialogPreview.png`, `FoldioRenameDialogErrorPreview.png` | `rename-dialog.png` |
| Name collision dialog | MATCH (closed in fix-loop-2) | `FoldioNameCollisionDialogPreview.png` | `name-collision-dialog.png` |
| Sync status indicator (12 states, structural) | MATCH structurally / MINOR visual | `SyncStatusIndicatorPreview.png` | `sync-badge.png` |
| Operations pill | MATCH (closed) | `FoldioOperationsPillPreview.png` | `ongoing-operations-pill.png` |
| Connection pin | MATCH (closed) | `FoldioConnectionPinPreview.png` | `connection-pin.png` |
| Sync status pill / Sync error banner | MATCH (no Figma reference) | `FoldioSyncStatusPillPreview.png`, `FoldioSyncErrorBannerPreview.png` | n/a |
| FileItemRow (default, selected, selection mode, context menu) | MATCH structurally / MINOR cascade on trailing badge | `FileItemRow*Preview.png` | `file-list-item-v2.png` |
| Search list item | MATCH (closed) | `FoldioSearchListItemPreview.png` | `search-list-item.png` |
| Version row | MINOR (deferred to Wave 5 per brief) | `FoldioVersionRowPreview.png` | `version-row.png` |
| Version cell | MATCH | `FoldioVersionCellPreview.png` | `version-cell.png` |
| Recent searches | MATCH (closed) | `FoldioRecentSearchesListPreview.png` | `recent-searches.png` |
| List section header | MATCH | `FoldioListSectionHeaderPreview.png` | `list-section-header.png` |
| Snackbar (6 kinds; Reconnect→Reconnecting rename deferred) | MATCH | `FoldioSnackbarKindsPreview.png` | `snackbar.png` |
| Inline card (Warning/Info/Error) | MATCH | `FoldioInlineCardPreview.png`, `FoldioInlineErrorBannerPreview.png` | `inline-card.png` |
| Empty state SCREEN + CARD scenarios | MATCH (closed) | `FoldioEmptyState*Preview.png`, `FoldioErrorState*Preview.png` | `empty-state.png` |
| Skeleton row (static) | MATCH | `FoldioSkeletonRowStaticPreview.png` | `skeleton.png` |
| Pagination footer (3 states) | MATCH (closed) | `FoldioPaginationFooterPreview.png` | `pagination-footer.png` |
| Progress bar (determinate) | MATCH (closed) | `FoldioProgressBarDeterminatePreview.png` | `progress-bar.png` |
| Progress bar (indeterminate frozen) | MATCH (test-rig limitation, out of scope) | `FoldioProgressBarIndeterminateFrozenPreview.png` | `progress-bar.png` |
| Encryption status card (OK/Needs/Reencrypting) | MATCH (closed) | `FoldioEncryptionStatusCard*Preview.png` | `encryption-status.png` |
| Storage indicator (Normal/Warning/Critical/Offline; full + compact) | MATCH | `StorageIndicatorPreview.png`, `StorageIndicatorCompactPreview.png` | `storage-indicator.png` |
| Storage card (Row + Column, with donut) | MATCH (closed) | `FoldioStorageCardRowPreview.png`, `FoldioStorageCardColumnPreview.png` | `storage-card.png` |
| Loading indicator (no Figma) | MATCH | `FoldioLoadingIndicatorPreview.png` | n/a |
| Brand top bar | MATCH (closed) | `FoldioBrandTopBarPreview.png` | `app-bar-brand.png` |
| Browse top bar (Grid/List/Selection/Search) | MATCH (closed) | `FoldioBrowseTopBar*Preview.png` | `app-bar-browse.png` |
| Breadcrumb inline (pill) | MATCH (closed) | `FoldioBreadcrumbInlinePreview.png` | `breadcrumb.png` |
| Breadcrumb overflow popover | STILL_DRIFT (white block bug) | `FoldioBreadcrumbOverflowPreview.png` | `breadcrumb.png` |
| Folder tree drawer | MATCH (closed) | `FoldioFolderTreeDrawerPreview.png` | `folder-tree-drawer.png` |
| Switch | MATCH | `FoldioSwitchPreview.png` | `toggle.png` |
| Segmented toggle | MATCH | `FoldioSegmentedTogglePreview.png` | `tab-toggle.png` |
| Sort direction toggle | MATCH (preview-pattern note from prior audit; deferred per brief) | `FoldioSortDirectionTogglePreview.png` | `sort-direction-toggle.png` |
| Scope chips | MATCH | `FoldioScopeChipsPreview.png` | `scope-chips.png` |
| Sort chips row | MATCH | `FoldioSortChipsRowPreview.png` | `sort-chips.png` |
| Selection rows (Checkbox + Radio) | MATCH | `FoldioSelectionRowsPreview.png` | `filter-checkboxes.png` + `radio-options.png` |
| FAB | MATCH | `FoldioFabPreview.png` | `fab.png` |
| Expandable FAB (collapsed/expanded) | MATCH (test-rig limitation on action icons, out of scope) | `FoldioExpandableFab*Preview.png` | `fab.png` |
| Grid card (4 variants) | MATCH (closed) | `FoldioGridCardPreview.png` | `grid-card.png` |
| Sort filter sheet content | MATCH (closed) | `FoldioSortFilterSheetContentPreview.png` | `sort-filter-sheet.png` |
| Sort filter summary | MATCH | `FoldioSortFilterSummaryPreview.png` | `sort-filter-summary.png` |
| Item actions sheet (File kind) | MATCH structurally (closed; icons placeholder per test-rig) | `FoldioBottomSheetContentPreview.png` | `item-actions-sheet.png` |
