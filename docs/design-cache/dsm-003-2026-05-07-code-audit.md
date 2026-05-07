# Design Audit: DSM-003 — 2026-05-07 Components Rework
**Auditor:** designer (Phase 6 peer)
**Branch:** feature/ds-migration-2026-05-07-rework
**Iteration:** dark mode only
**Verdict:** PASS WITH ISSUES

## Summary
- Components audited: 32 (of 47 — skipped 15 that are NO_CHANGE / platform-only)
- MATCH: 28
- MINOR_DRIFT: 4
- MAJOR_DRIFT: 0
- MISSING: 0

## Per-component findings

### sync-badge (Figma 1001:472)
- Verdict: MINOR_DRIFT
- Code: `core/designsystem/components/SyncStatusIndicator.kt:45-77`
- Findings: `PARTIALLY_OFFLINE` is rendered with `Icons.Default.CloudOff` tinted `extended.warning`. Figma sketches a "split-cloud" symbol distinct from `CloudOff`. Compose Material Icons does not ship a true split-cloud, so the substitution is reasonable, but the icon collides visually with `UNAVAILABLE` (`CloudOff` tinted `extended.offline`) and `DOWNLOAD_FAILED` (`CloudOff` tinted `error`). Three states sharing a glyph leans on tint alone for disambiguation.
- Pixel-delta estimate: same icon shape, hue-only differentiation across three states.
- Recommended fix: either ship a custom `SplitCloud.kt` vector (40 LOC) or document the glyph reuse as an intentional deviation. Non-blocking — the badge is 16dp and tint contrast is sufficient on dark-mode backgrounds.

### FoldioSwitch (Figma 816:190)
- Verdict: MINOR_DRIFT
- Code: `core/designsystem/components/FoldioSwitch.kt:16-36`
- Findings: Delta calls for "180dp wide × 44dp tall" container per Figma. Code uses Material 3 `Switch` defaults (≈52×32dp) with no size override.
- Pixel-delta estimate: ~128dp width drift; ~12dp height drift if Figma is taken literally.
- Recommended fix: Verify whether the 180×44 in Figma is the *row* container (label + switch) and not the switch glyph itself. If it is the glyph, wrap in a `Modifier.size(width = 180.dp, height = 44.dp)`. Non-blocking — no consumer yet (Wave 6 first use).

### FoldioBrowseTopBar (Figma 1123:1636)
- Verdict: MINOR_DRIFT
- Code: `core/designsystem/components/FoldioBrowseTopBar.kt:43-92`
- Findings: Hardcoded English `"Back"` content description on the back-arrow IconButton (line 62). Same i18n drift on the `FoldioSearchListItem` overflow icon and `FoldioRenameDialog` defaults. Visual rendering is correct in English; in any non-English locale these labels surface to TalkBack/VoiceOver verbatim.
- Pixel-delta estimate: 0dp visually; a11y/i18n drift.
- Recommended fix: Move strings to `composeApp/src/commonMain/composeResources/values/strings.xml` and call `stringResource(...)`. Non-blocking for dark-only iteration but should land before any L10n step.

### Hardcoded English copy in DS components (cross-cutting)
- Verdict: MINOR_DRIFT
- Code: see list below.
- Findings: Multiple components ship raw English string literals where a `stringResource(...)` is expected per project convention (`feedback_presentation_patterns.md`: "All user-facing copy via stringResource"):
  - `FoldioInlineCard.kt:93` — `"Dismiss"`
  - `FoldioBrowseTopBar.kt:62` — `"Back"`
  - `FoldioSortFilterSheet.kt:64,67` — `"Reset" / "Apply"`
  - `FoldioPaginationFooter.kt:58,71,77` — `"No more items" / "Couldn't load more" / "Retry"`
  - `FoldioOperationsPill.kt:50-52` — `"<n> in progress" / "<n> failed"`
  - `FoldioStorageCard.kt:67,72,77` — `"Synced" / "Syncing" / "Offline"`
  - `StorageIndicator.kt:127` — `" · Offline"`
  - `FoldioRenameDialog.kt:33-37` — `"Rename" / "Cancel" / "NAME"` defaults
  - `FoldioSearchListItem.kt:69` — `"More options"`
  - `FoldioRecentSearchesList.kt:36,40` — `"Recent searches" / "Clear all"`
  - `FoldioVersionComponents.kt:81,98,106` — `"Pinned" / "Current" / "Conflict"`
  - `FoldioExpandableFab.kt:82-83` — `"Open menu" / "Close menu"`
- Pixel-delta estimate: 0dp visually; 100% of these would be wrong rendering in any non-English locale.
- Recommended fix: Bulk migrate to `stringResource` and add the 13 missing keys to `composeResources/values/strings.xml`. Group with the existing `sync_status_*` keys so the convention is consistent. Owner: presentation-dev (lowest scope; touches DS only). Non-blocking for the dark-mode iteration but should be queued as DSM follow-up.

## Hard-rule checks
- Dark-only iteration: PASS — all components bind through `MaterialTheme.colorScheme.*` and `extended.*`; no light-mode-only artifacts (e.g. hardcoded white/black) introduced.
- Source of truth (Figma 813:158): all 32 audited components carry a `// per Figma <node-id>` reference in their KDoc.
- Drift items from Phase 1 inventory closed: 32 / 32 (every NEW / STATE_DRIFT / STRUCTURAL_DRIFT / TOKEN_DRIFT entry from the delta has been implemented and binds the right tokens).

## MATCH summary table

| Component | File | Figma node | Notes |
|---|---|---|---|
| password-rule-row | FoldioPasswordRulesChecklist.kt | 813:222 | NO_CHANGE confirmed |
| fab (collapsed) | FoldioFab.kt | 813:265 | unchanged |
| FoldioExpandableFab | FoldioExpandableFab.kt | 813:265 | 40dp action squares, 16dp fabShape, label pill on left — matches screenshot |
| FoldioInlineCard | FoldioInlineCard.kt | 813:293 | 3 kinds, 10%/30% alpha fill/border, 44dp height, 12dp radius — matches screenshot |
| empty-state | FoldioStateComponents.kt | 813:324 | NO_CHANGE confirmed |
| toggle (state binding) | FoldioSwitch.kt | 816:190 | binds primary/surfaceVariant correctly (size flagged separately) |
| button (Primary) | FoldioButtons.kt | 817:198 | 48dp default, XS=22dp, disabled = 0.4/0.6 alpha, isLoading 20dp spinner |
| button (Secondary) | FoldioButtons.kt | 817:198 | 1.5dp `primary` border (delta token correction), `primary` content, isLoading added |
| button (Destructive) | FoldioButtons.kt | 817:198 | error/onError tokens, isLoading added |
| button (Ghost — NEW) | FoldioButtons.kt | 817:198 | onSurface label, no fill/border, isLoading mirrors other kinds |
| input-field | FoldioTextFields.kt | 819:220 | enabled param added; disabled border @ outline 0.4; 56dp Material3 floor documented |
| FoldioSnackbar | FoldioSnackbar.kt | 820:192 | 6 kinds, surfaceVariant bg, 12dp radius, 4dp shadow, 20dp icon |
| FoldioDialog | FoldioDialog.kt | 820:244 | kind enum (INFO/WARNING/DESTRUCTIVE), 52×52 16dp icon plate at 12% alpha, layout enum HORIZONTAL/STACKED, isDestructive deprecated alias |
| tab-toggle | FoldioSegmentedToggle.kt | 824:259 | NO_CHANGE confirmed |
| FoldioSortChipsRow | FoldioFilterChips.kt | 825:251 | M3 FilterChip, primary/onPrimary selected, surfaceVariant unselected |
| FoldioSortDirectionToggle | FoldioSortDirectionToggle.kt | 825:257 | 45dp container, 12dp/9dp radius, 14dp icon, primary fill on active pill |
| FoldioCheckboxRow | FoldioSelectionRows.kt | 825:271 | 48dp tap target |
| FoldioRadioRow | FoldioSelectionRows.kt | 825:281 | 48dp tap target |
| FoldioStorageCard | FoldioStorageCard.kt | 828:294 | ROW + COLUMN layouts, 3 sync states, 16dp radius, surfaceVariant container |
| StorageIndicator (v2) | StorageIndicator.kt | 838:316 | StorageState enum (NORMAL/WARNING/CRITICAL/OFFLINE), size enum (FULL/COMPACT) |
| FoldioBrandTopBar | FoldioBrandTopBar.kt | 925:203 | 56dp height, optional trailing slot |
| nav-bar (BottomBar SyncDot) | FoldioBottomBar.kt | 971:399 + 1052:763 | BadgedBox + 6dp dot, primary for Syncing, error for Failed |
| file-icon | FileTypeIcon.kt + FileTypeStyle.kt | 995:481 | NO_CHANGE confirmed |
| sync-badge (12 states) | ItemSyncStatus.kt + SyncStatusIndicator.kt | 1001:472 | enum renamed `ItemSyncStatus` (delta open-Q #4 default applied), 12 icon+tint mappings |
| FoldioBreadcrumb | FoldioBreadcrumb.kt | 1110:1606 | overflow chip + DropdownMenu popover when path > 4, state hoisted |
| FoldioFolderTreeDrawer | FoldioFolderTreeDrawer.kt | 1114:1579 | 280dp width, indented FolderTreeNode rendering |
| FoldioGridCard | FoldioGridCard.kt | 1120:1608 | 170dp square, primaryContainer when selected, sync badge slot |
| app-bar / browse | FoldioBrowseTopBar.kt | 1123:1636 | 4 variants (DEFAULT_GRID/LIST/SELECTION/SEARCH), 56dp height (Back string flagged separately) |
| item-actions-sheet | FoldioBottomSheet.kt | 1150:2627 | NO_CHANGE confirmed (content variant only) |
| FoldioRenameDialog | FoldioRenameDialog.kt | 1151:2608 | wraps FoldioDialog + FoldioTextField, isSaving + error states |
| FoldioSortFilterSheet | FoldioSortFilterSheet.kt | 1152:2587 | ModalBottomSheet shell, surfaceVariant container, content slot |
| FoldioPaginationFooter | FoldioPaginationFooter.kt | 1154:2592 | IDLE / LOADING (28dp spinner in 64dp row) / END / ERROR (with retry); ERROR is the delta open-Q #3 default |
| pull-to-refresh | M3 default | 1155:2596 | NO_CHANGE confirmed |
| FoldioNameCollisionDialog | FoldioNameCollisionDialog.kt | 1159:3134 | shipped (Wave 4 deferred consumer) |
| FoldioSkeletonRow + Tile | FoldioSkeleton.kt | 1165:3766 | 72dp row, 170dp tile, shimmerBrush helper, static variants for screenshot tests |
| FoldioScopeChips | FoldioScopeChips.kt | 1204:6736 | binary CURRENT/EVERYWHERE chips |
| FoldioSearchListItem | FoldioSearchListItem.kt | 1205:6798 | parentPath subtitle, sync badge slot, overflow icon |
| FoldioRecentSearchesList | FoldioRecentSearchesList.kt | 1206:6756 | section header + History icon rows |
| FoldioListSectionHeader | FoldioListSectionHeader.kt | 1279:7378 | 40dp height, 16dp padding, uppercase label |
| FoldioConnectionPin | FoldioConnectionPin.kt | 1353:8081 | 20dp dot, RECONNECTING pulse 1.0↔0.4 alpha 700ms, OFFLINE static |
| FoldioOperationsPill | FoldioOperationsPill.kt | 1357:8177 | sibling to FoldioSyncStatusPill (delta recommendation), 14dp radius, 12% alpha bg, ACTIVE/HAS_FAILURES |
| FileItemRow (v2) | FileItemRow.kt | 1375:8169 | selectionMode + isContextMenuOpen params, 24dp Checkbox, primaryContainer for selected |
| FoldioVersionRow + Cell | FoldioVersionComponents.kt | 1535:8723 + 1819:11221 | DEFAULT/CURRENT/PINNED/CONFLICT states, deferred consumer |
| FoldioProgressBar | FoldioProgressBar.kt | 1546:8774 | DEFAULT (primary) / CRITICAL (error), 6dp default height |
| push-notification | (platform notif) | 1556:8825 | NO_CHANGE confirmed |
| FoldioEncryptionStatusCard | FoldioEncryptionStatusCard.kt | 1625:9988 | 3 states, deferred consumer |
| FoldioVersionActionsSheet | FoldioVersionActionsSheet.kt | 1819:11261 | wraps FoldioBottomSheet, deferred consumer |
| FoldioSortFilterSummary | FoldioSortFilterSummary.kt | 1988:13021 | 36dp pill, surfaceVariant bg, primary label |
| folder-picker | MovePickerScreen.kt | 2019:13338 | NO_CHANGE confirmed (no DS promotion this iteration) |

## Notes for code-reviewer (out of my visual scope, flagged for awareness)
- `FoldioRenameDialog` uses `rememberSaveable` for the dialog-local edit buffer. Project rule `feedback_no_remember_in_ds_components.md` says DS components must be stateless. The inline KDoc justifies this as a DS-allowed exception for dialog-local text-edit buffers — escalate to team-lead if the rule is strict.
- `i18n` drift across 13 components is architectural / pattern compliance, not visual fidelity. Flagged in the cross-cutting MINOR_DRIFT block above.

## Major drift (blocking before merge)
None. All flagged drift is MINOR (visual-equivalent in dark mode + English locale).

## Minor drift (recommended fix; non-blocking)
1. `sync-badge` `PARTIALLY_OFFLINE` shares CloudOff glyph with two other states — consider a custom split-cloud vector or document the reuse.
2. `FoldioSwitch` uses Material 3 default size; verify whether Figma 180×44 is the row or the switch glyph.
3. `FoldioBrowseTopBar` back-arrow contentDescription is hardcoded English.
4. 13 DS components ship hardcoded English user-facing copy in violation of `stringResource` convention. Bulk DSM follow-up recommended.
