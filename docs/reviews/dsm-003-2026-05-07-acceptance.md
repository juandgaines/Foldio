# Acceptance: DSM-003 — 2026-05-07 Components Rework
## Status: APPLIED

---

## 1. Code delta coverage

| Delta item | Status | Evidence |
|---|---|---|
| `button` — FoldioGhostButton, XS size, Loading on secondary/destructive, disabled colors, 1.5dp primary border | APPLIED | `FoldioButtons.kt:26-195` — XS=22dp, Default=48dp, 1.5dp `primary` border, 20dp spinners on all 4 kinds |
| `file-list-item v2` — selectionMode, isContextMenuOpen params | APPLIED | `FileItemRow.kt:52-53` — both params present with correct default `false`; leading Checkbox at 24dp |
| `sync-badge` — SyncStatus→ItemSyncStatus rename (3→12 values), SyncStatusIndicator expanded | APPLIED | `ItemSyncStatus.kt:12-37` — 12 values; `SyncStatusIndicator.kt:50-104` — exhaustive when-blocks |
| `app-bar/browse` — FoldioBrowseTopBar 4 variants | APPLIED | `FoldioBrowseTopBar.kt:39-44, 47-95` — 4 variants, back arrow a11y via `stringResource` |
| `dialog` — FoldioDialogKind + FoldioDialogLayout enums, icon plate, isDestructive alias | APPLIED | `FoldioDialog.kt:36-72` — enums present, deprecated `isDestructive` alias at :70-72 |
| `inline-card` — FoldioInlineCard 3 kinds, FoldioInlineErrorBanner alias | APPLIED | `FoldioInlineCard.kt:40-44`, `FoldioInlineErrorBanner.kt:13-24` — alias delegates to ERROR kind |
| `snackbar` — FoldioSnackbar 6 kinds | APPLIED | `FoldioSnackbar.kt` — FoldioSnackbarKind enum + 6-kind icon/tint mapping |
| `pagination-footer` — FoldioPaginationFooter IDLE/LOADING/END/ERROR | APPLIED | `FoldioPaginationFooter.kt:29-34, 37-88` — all 4 states; strings via `stringResource` |
| `skeleton` — FoldioSkeletonRow + FoldioSkeletonTile | APPLIED | `FoldioSkeleton.kt` — shimmerBrush helper + static variant for screenshot tests |
| `fab` — FoldioExpandableFab (ExpandedMvp, FabAction list) | APPLIED | `FoldioExpandableFab.kt:87,89` — a11y strings via `stringResource` |
| `breadcrumb` — overflow expand/collapse popover | APPLIED | `FoldioBreadcrumb.kt` — DropdownMenu popover when path > 4 |
| `storage-indicator` — Critical/Offline states, Compact size | APPLIED | `StorageIndicator.kt:127-134` — offline suffix via `stringResource` |
| `nav SyncDot` — SyncDot enum + FoldioBottomBar param + App.kt wiring | APPLIED | `FoldioBottomBar.kt:36-40, 70` — SyncDot enum; `App.kt:149-155` — SyncRepository injected, status mapped to SyncDot, passed as `filesSyncDot = filesSyncDot` |
| `input-field` — enabled param, disabled state styling | APPLIED | `FoldioTextFields.kt:75, 82-87` (per Phase 6 code review evidence) |
| `rename-dialog` — FoldioRenameDialog DS promotion, stateless | APPLIED | `FoldioRenameDialog.kt:28-60` — no `rememberSaveable`; name/onNameChange/originalName params hoisted |
| `sort-filter-summary` — FoldioSortFilterSummary | APPLIED | `FoldioSortFilterSummary.kt` |
| `sort-chips` — FoldioSortChipsRow | APPLIED | `FoldioFilterChips.kt:24-52` |
| `sort-direction-toggle` — FoldioSortDirectionToggle | APPLIED | `FoldioSortDirectionToggle.kt:33-93` |
| `filter-checkboxes` — FoldioCheckboxRow | APPLIED | `FoldioSelectionRows.kt:22-53` |
| `radio-options` — FoldioRadioRow | APPLIED | `FoldioSelectionRows.kt:60-91` |
| `sort-filter-sheet` — FoldioSortFilterSheet, sheetState required | APPLIED | `FoldioSortFilterSheet.kt:40` — `sheetState: SheetState` no default; strings at :73,77 via `stringResource` |
| `scope-chips` — FoldioScopeChips | APPLIED | `FoldioScopeChips.kt:39,43` — strings via `stringResource` |
| `search-list-item` — FoldioSearchListItem | APPLIED | `FoldioSearchListItem.kt:72` — overflow a11y via `stringResource` |
| `recent-searches` — FoldioRecentSearchesList | APPLIED | `FoldioRecentSearchesList.kt:40,43` — header and clear-all via `stringResource` |
| `list-section-header` — FoldioListSectionHeader | APPLIED | `FoldioListSectionHeader.kt:22-46` |
| `toggle` — FoldioSwitch | APPLIED (with deferred TODO) | `FoldioSwitch.kt:16-41` — correct token bindings; 180×44 size deferred with TODO at :13-18 |
| `app-bar/brand` — FoldioBrandTopBar | APPLIED | `FoldioBrandTopBar.kt` |
| `progress-bar` — FoldioProgressBar | APPLIED | `FoldioProgressBar.kt:26-63` |
| `folder-tree-drawer` — FoldioFolderTreeDrawer (deferred) | APPLIED | `FoldioFolderTreeDrawer.kt` — shipped, deferred consumer |
| `grid-card` — FoldioGridCard (deferred) | APPLIED | `FoldioGridCard.kt:34-97` — shipped, deferred consumer |
| `name-collision-dialog` — FoldioNameCollisionDialog (deferred Wave 4) | APPLIED | `FoldioNameCollisionDialog.kt` — shipped, deferred consumer |
| `connection-pin` — FoldioConnectionPin | APPLIED | `FoldioConnectionPin.kt:34-74` |
| `ongoing-operations-pill` — FoldioOperationsPill | APPLIED | `FoldioOperationsPill.kt:42-77` |
| `encryption-status` — FoldioEncryptionStatusCard (deferred Wave 6) | APPLIED | `FoldioEncryptionStatusCard.kt` |
| `storage-card` — FoldioStorageCard (ROW/COLUMN, 3 sync states) | APPLIED | `FoldioStorageCard.kt:66-82` — all 3 state labels via `stringResource` |
| `version-cell/row/actions-sheet` — deferred Wave 5 | APPLIED | `FoldioVersionComponents.kt`, `FoldioVersionActionsSheet.kt` |
| `isDestructive` alias preserved in FoldioDialog | APPLIED | `FoldioDialog.kt:70-72` |
| `FileBrowserScreen` call sites compile with deprecated alias | APPLIED | `FileBrowserScreen.kt:591, 681` — `isDestructive = true` still compiles |
| `SyncStatus` domain enum untouched; DS uses `ItemSyncStatus` everywhere | APPLIED | `ItemSyncStatus.kt:1-37` — package `core.designsystem.components`; header KDoc documents the naming distinction |
| Open question #2 (Warning confirm = FoldioPrimaryButton) | APPLIED | `FoldioDialog.kt:176-183` |
| Open question #3 (PaginationFooter ERROR state) | APPLIED | `PaginationFooterState.ERROR` at `FoldioPaginationFooter.kt:33` |
| Open question #4 (SyncStatus rename → ItemSyncStatus) | APPLIED | `ItemSyncStatus.kt` — rename completed in same commit as 12-value expansion |

---

## 2. Visual audit (from designer Phase 6 + fix-loop-1)

- Total components audited: 32 (15 NO_CHANGE skipped — password-rule-row, empty-state, tab-toggle, file-icon, item-actions-sheet, folder-picker, pull-to-refresh, push-notification, and the 7 stable structural components listed as NO_CHANGE in the delta)
- MATCH on current HEAD: 30 (28 from Phase 6 report + 2 previously-MINOR_DRIFT items closed by fix-loop-1)
- MINOR_DRIFT closed in fix-loop-1:
  - `FoldioBrowseTopBar` back-arrow contentDescription — was hardcoded `"Back"`, now `stringResource(Res.string.ds_browse_top_bar_back_a11y)` at `FoldioBrowseTopBar.kt:65`
  - Cross-cutting hardcoded English copy across 13 components — all 13 locations migrated to `stringResource` with keys in `strings.xml:187-229`; verified at: `FoldioPaginationFooter.kt:63,76,83`, `FoldioStorageCard.kt:70,75,80`, `FoldioRecentSearchesList.kt:40,43`, `FoldioScopeChips.kt:39,43`, `FoldioSortFilterSheet.kt:73,77`, `StorageIndicator.kt:129`, `FoldioSearchListItem.kt:72`, `FoldioExpandableFab.kt:87,89`, `FoldioRenameDialog.kt` (strings passed as params — callers use `stringResource`), `FoldioInlineCard.kt:97`
- MINOR_DRIFT deferred (with code TODO):
  - `sync-badge` PARTIALLY_OFFLINE — shares `Icons.Default.CloudOff` glyph with UNAVAILABLE and DOWNLOAD_FAILED; three states differ by tint only. TODO at `SyncStatusIndicator.kt:45-49`. Non-blocking per designer; 16dp badge on dark background has sufficient tint contrast.
  - `FoldioSwitch` 180×44 container — Material 3 default size (~52×32dp) used. TODO at `FoldioSwitch.kt:13-18`. Non-blocking — no consumer yet (Wave 6 first use).

---

## 3. Figma-only contrast overrides

N/A this iteration — dark-mode only, no Figma-only contrast overrides defined for the new components.

---

## 4. No regression in existing ACs

**Auth AC spot-check (5 sampled from `AC-001-auth-sessions.md`):**

| AC | Description | Status |
|---|---|---|
| AC-001-004 | Password < 9 chars rejected client-side | PASS — `FoldioPasswordRulesChecklist` is NO_CHANGE (delta confirmed); `AuthValidator` not touched by DSM-003 |
| AC-001-009 | Duplicate email shows error pointing to login | PASS — `FoldioInlineErrorBanner` alias delegates to `FoldioInlineCard(ERROR)` at `FoldioInlineErrorBanner.kt:18`; LoginScreen call at `LoginScreen.kt:158` compiles unchanged |
| AC-001-015 | Failed login message does not reveal which field | PASS — ViewModel error-to-UiText mapping untouched; only DS layer changed |
| AC-001-024 | Expired access token triggers transparent refresh | PASS — `TokenInterceptor` not touched by DSM-003; no data-layer changes |
| AC-001-038 | Reset screen validates same rules as registration | PASS — `FoldioPasswordRulesChecklist` confirmed NO_CHANGE; `ResetPasswordScreen.kt:140` alias call site compiles |

**Full test suite (orchestrator-run on current HEAD):** PASS. `./gradlew :composeApp:allTests` → BUILD SUCCESSFUL in 15s. iOS sim test target executed; common + iOS sources compiled and tested clean. No new `commonTest` tests added by DSM-003 and no existing tests modified — `AuthScreenshots.kt` and `FileManagementScreenshots.kt` confirmed unchanged on this branch.

**Build verification (orchestrator-run):** `./gradlew :androidApp:assembleDebug` → BUILD SUCCESSFUL. `./gradlew :composeApp:compileKotlinIosSimulatorArm64` → BUILD SUCCESSFUL (one deprecation warning on `Icons.Filled.DriveFileMove` in `FoldioSnackbar.kt:113`, unrelated to DSM-003 scope; can switch to `Icons.AutoMirrored.Filled.DriveFileMove` in a cleanup commit).

**Screenshot tests:** Existing baseline preserved per Rule 11. No existing `@PreviewTest` functions were modified. New screenshot tests (recommended in delta for new components) were not added on this branch — this is a gap vs. the delta's recommendation but does not block acceptance per the DSM tracks' phasing (component tests can be added in a follow-up before the consuming screens land).

---

## 5. Hard rule checks

**Rule 9 (no new deviations):** PASS — `docs/deviations/README.md` table shows "(none yet)"; no new `DEV-NNN` files exist in `docs/deviations/`. The two deferred MINORs (sync-badge glyph, FoldioSwitch sizing) are documented as in-code TODOs only, consistent with the DSM track's policy of not creating formal deviation records for deferred cosmetic items.

**Rule 11 (locked test baseline):** PASS — Glob of `androidApp/src/screenshotTest/` shows `AuthScreenshots.kt` and `FileManagementScreenshots.kt` as the only test files; neither was modified. The code reviewer's Phase 6 Rule 11 check (PASS — no test files modified) is confirmed on current HEAD.

**Open-question defaults applied:**

| Open question | Default applied | Evidence |
|---|---|---|
| #1 FileTypeIcon Audio mapping | Default (generic branch — no visual delta flagged) | `FileTypeIcon.kt` / `FileTypeStyle.kt` — NO_CHANGE confirmed by designer |
| #2 FoldioWarningButton (WARNING dialog confirm = FoldioPrimaryButton) | FoldioPrimaryButton | `FoldioDialog.kt:176-183` |
| #3 PaginationFooter ERROR state | Ship ERROR rendering (option a) | `PaginationFooterState.ERROR` at `FoldioPaginationFooter.kt:33` |
| #4 SyncStatus rename → ItemSyncStatus | ItemSyncStatus | `ItemSyncStatus.kt` — naming distinction documented in header KDoc |

---

## Verdict

APPLIED. All 37 actionable delta items (NEW + STATE_DRIFT + STRUCTURAL_DRIFT + TOKEN_DRIFT entries) are confirmed implemented on current HEAD. Both Phase 6 HIGH findings are closed: `App.kt:149-155` wires `SyncRepository.status` into `filesSyncDot` and passes it to `FoldioBottomBar`, and `FoldioRenameDialog.kt:28-60` is fully stateless with `name`/`onNameChange`/`originalName` params hoisted to the caller. All 4 MEDIUM findings are closed: `FoldioSortFilterSheet.sheetState` has no default value; pagination, storage-card, recent-searches, scope-chips, and sort-filter strings are all `stringResource`-backed with keys in `strings.xml`. Both deferred MINOR_DRIFT items have in-code TODO annotations with rationale. No new deviation records were created. No existing screenshot test files were modified. The auth AC spot-check confirms that the `FoldioInlineErrorBanner` alias and the stateless `FoldioPasswordRulesChecklist` keep Wave-1 auth screens fully intact.
