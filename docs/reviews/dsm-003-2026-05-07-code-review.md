# Code Review: DSM-003 — 2026-05-07 Components Rework
**Reviewer:** code-reviewer
**Phase:** 6 (DSM Track)
**Branch:** feature/ds-migration-2026-05-07-rework
**Verdict:** PASS WITH ISSUES

## Summary
- Files reviewed: 30 DS components + 3 navigation/app files (App.kt, FoldioBottomBar.kt, FileBrowserScreen.kt)
- Findings: 0 CRITICAL / 2 HIGH / 4 MEDIUM / 1 LOW
- Verdict rationale: The architecture and most pattern compliance is solid. Two HIGH findings block merge: (1) the SyncDot `filesSyncDot` param was added to `FoldioBottomBar` but `App.kt` never wires it (always `None`), rendering the delta item incomplete; (2) `FoldioRenameDialog` holds internal `rememberSaveable` mutable state in a DS component, violating the project's stateless-DS rule. Four MEDIUM findings (hardcoded user-facing strings across 3 components, `rememberModalBottomSheetState()` default in new DS sheet) should be fixed before merge. No architecture boundary leaks were introduced by this iteration.

---

## Findings

### HIGH

**[HIGH-001]** `App.kt:154` — `FoldioBottomBar` called without wiring `filesSyncDot`. The delta (`nav` entry, STATE_DRIFT) requires the dot to be driven from `SyncRepository.status` read in `App.kt`. `SyncDot.None` is the permanent default, so the feature ships but is permanently non-functional.

**Fix:** Inject or obtain `SyncRepository` in `App.kt` (or a dedicated `AppViewModel`), collect `status`, and map:
- `SyncStatus.CONNECTING / SYNCED` → `SyncDot.Syncing`
- `SyncStatus.ERROR` → `SyncDot.Failed`
- `SyncStatus.OFFLINE / PAUSED` → `SyncDot.None`

Then pass `filesSyncDot = derivedSyncDot` to `FoldioBottomBar`.

---

**[HIGH-002]** `FoldioRenameDialog.kt:38` — `rememberSaveable { mutableStateOf(currentName) }` holds mutable UI state inside a DS component. Per project rule (`feedback_no_remember_in_ds_components.md`), DS components must be stateless; all state must be hoisted to the caller/ViewModel. The in-source justification ("dialog-local text-edit buffer") is explicitly the pattern the rule prohibits.

**Fix:** Remove `rememberSaveable` and the `var name` local state. Add `name: String` and `onNameChange: (String) -> Unit` parameters to the signature. Callers (currently `FileBrowserScreen.kt:629-655`) own the edit buffer via `rememberSaveable` in the screen composable.

---

### MEDIUM

**[MED-001]** `FoldioSortFilterSheet.kt:35` — `sheetState: SheetState = rememberModalBottomSheetState()` creates modal-sheet animation state inside a DS component. This repeats the Wave-2 `FoldioBottomSheet` violation flagged in project memory. New DS components must not introduce this pattern.

**Fix:** Remove the default value; callers must pass an explicitly created `rememberModalBottomSheetState()` at the screen level. Add `@OptIn` at the call site, not in the DS component.

---

**[MED-002]** `FoldioPaginationFooter.kt:58,72,76` — Three user-facing strings are hardcoded: `"No more items"`, `"Couldn't load more"`, `"Retry"`. Project rule (`feedback_presentation_patterns.md`): all user-facing copy via `stringResource`.

**Fix:** Add string resources `pagination_no_more_items`, `pagination_error_message`, `pagination_retry_action` to `commonMain/resources` and reference via `stringResource(...)`.

---

**[MED-003]** `FoldioStorageCard.kt:67,70,75` — Three sync-state labels are hardcoded: `"Synced"`, `"Syncing"`, `"Offline"`. Same rule as MED-002.

**Fix:** Add `storage_sync_synced`, `storage_sync_syncing`, `storage_sync_offline` string resources and use `stringResource(...)`.

---

**[MED-004]** `FoldioRecentSearchesList.kt:37,39` / `FoldioScopeChips.kt:35,40` — Multiple hardcoded user-facing labels: `"Recent searches"`, `"Clear all"` (RecentSearchesList), `"Current"`, `"Everywhere"` (ScopeChips). Same rule.

**Fix:** Expose these as parameters with sensible defaults (e.g. `headerLabel: String`, `clearAllLabel: String`) so callers can localize, OR add string resources. The parameter approach is preferred for DS components since it avoids string-resource coupling inside `core/designsystem`.

---

### LOW

**[LOW-001]** `FoldioFilterChips.kt:33` / `FoldioBreadcrumb.kt:63` — Both new/modified components call `rememberScrollState()` internally instead of hoisting scroll state. For horizontal-scroll primitives this is standard practice (parallels `LazyRow`), but it is technically non-hoisted state in a DS component. No behavioral consequence; note for future consistency if scroll position ever needs to be externally observed.

---

## Hard-rule checks

- **Rule 9 (no new deviations):** PASS — `docs/deviations/` contains no new entries; `README.md` still shows "(none yet)". The `PaginationFooterState.ERROR` pragma-extension is documented in `FoldioPaginationFooter.kt`'s KDoc as a deliberate addition with rationale. No formal deviation record was introduced, which is acceptable for a DS-internal pragmatic addition.
- **Rule 11 (locked test baseline):** PASS — No screenshot or unit test files were modified. No existing tests exist in the DS layer; all tests in `commonTest` are domain/auth/presentation unit tests which are unaffected.
- **Dark-only iteration:** PASS — No `lightColorScheme` references in any new DS component. `FoldioTheme.kt` already contained both schemes pre-DSM-003; no new light-only code was introduced. New components use only `MaterialTheme.colorScheme.*` and `colorScheme.extended.*` tokens.
- **DS layer scope:** PASS — No new feature/domain imports in new components. Pre-existing violations (`FoldioSyncStatusPill` → `sync.domain.SyncStatus`, `FoldioPasswordRulesChecklist` → `auth.domain.*`) are unchanged from prior commits and are outside this iteration's scope.

---

## Delta coverage

| Delta item | Implemented | Evidence |
|---|---|---|
| `button` — FoldioGhostButton, XS size, Loading on secondary/destructive, disabled colors, 1.5dp primary border | YES | `FoldioButtons.kt:26-195` |
| `file-list-item v2` — selectionMode, isContextMenuOpen params | YES | `FileItemRow.kt:42-127` |
| `sync-badge` — SyncStatus→ItemSyncStatus rename (3→12 values), SyncStatusIndicator expanded | YES | `ItemSyncStatus.kt`, `SyncStatusIndicator.kt` |
| `app-bar/browse` — FoldioBrowseTopBar 4 variants | YES | `FoldioBrowseTopBar.kt:44-92` |
| `dialog` — FoldioDialogKind + FoldioDialogLayout enums, icon plate, isDestructive alias | YES | `FoldioDialog.kt:36-214` |
| `inline-card` — FoldioInlineCard 3 kinds, FoldioInlineErrorBanner alias | YES | `FoldioInlineCard.kt`, `FoldioInlineErrorBanner.kt` |
| `snackbar` — FoldioSnackbar 6 kinds | YES | `FoldioSnackbar.kt:41-116` |
| `pagination-footer` — FoldioPaginationFooter IDLE/LOADING/END/ERROR | YES | `FoldioPaginationFooter.kt:24-83` |
| `skeleton` — FoldioSkeletonRow + FoldioSkeletonTile (shimmer + static variant) | YES | `FoldioSkeleton.kt:57-148` |
| `fab` — FoldioExpandableFab (ExpandedMvp state, FabAction list) | YES | `FoldioExpandableFab.kt:40-123` |
| `breadcrumb` — overflow expand/collapse popover | YES | `FoldioBreadcrumb.kt:37-137` |
| `storage-indicator` — Critical/Offline states, Compact size | YES | `StorageIndicator.kt:33-179` |
| `nav SyncDot` — SyncDot enum + FoldioBottomBar param | PARTIAL | `FoldioBottomBar.kt:36-40,70` — param added but not wired in App.kt (HIGH-001) |
| `input-field` — enabled param, disabled state styling | YES | `FoldioTextFields.kt:75,82-87` |
| `rename-dialog` — FoldioRenameDialog DS promotion | PARTIAL | `FoldioRenameDialog.kt` — component exists but holds internal `rememberSaveable` state (HIGH-002) |
| `sort-filter-summary` — FoldioSortFilterSummary | YES | `FoldioSortFilterSummary.kt` |
| `sort-chips` — FoldioSortChipsRow | YES | `FoldioFilterChips.kt:24-52` |
| `sort-direction-toggle` — FoldioSortDirectionToggle | YES | `FoldioSortDirectionToggle.kt:33-93` |
| `filter-checkboxes` — FoldioCheckboxRow | YES | `FoldioSelectionRows.kt:22-53` |
| `radio-options` — FoldioRadioRow | YES | `FoldioSelectionRows.kt:60-91` |
| `sort-filter-sheet` — FoldioSortFilterSheet | YES (with MED-001) | `FoldioSortFilterSheet.kt:29-75` |
| `scope-chips` — FoldioScopeChips | YES (with MED-004) | `FoldioScopeChips.kt:24-59` |
| `search-list-item` — FoldioSearchListItem | YES | `FoldioSearchListItem.kt` |
| `recent-searches` — FoldioRecentSearchesList | YES (with MED-004) | `FoldioRecentSearchesList.kt:27-72` |
| `list-section-header` — FoldioListSectionHeader | YES | `FoldioListSectionHeader.kt:22-46` |
| `toggle` — FoldioSwitch | YES | `FoldioSwitch.kt:16-36` |
| `app-bar/brand` — FoldioBrandTopBar | YES | `FoldioBrandTopBar.kt` |
| `progress-bar` — FoldioProgressBar + FoldioProgressBarFullWidth | YES | `FoldioProgressBar.kt:26-63` |
| `folder-tree-drawer` — FoldioFolderTreeDrawer (deferred) | YES | `FoldioFolderTreeDrawer.kt` |
| `grid-card` — FoldioGridCard (deferred) | YES | `FoldioGridCard.kt:34-97` |
| `name-collision-dialog` — FoldioNameCollisionDialog (deferred Wave 4) | YES | `FoldioNameCollisionDialog.kt` |
| `connection-pin` — FoldioConnectionPin | YES | `FoldioConnectionPin.kt:34-74` |
| `ongoing-operations-pill` — FoldioOperationsPill | YES | `FoldioOperationsPill.kt:42-77` |
| `encryption-status` — FoldioEncryptionStatusCard (deferred Wave 6) | YES | `FoldioEncryptionStatusCard.kt` |
| `storage-card` — FoldioStorageCard | YES (with MED-003) | `FoldioStorageCard.kt:54-228` |
| `version-cell/row/actions-sheet` — deferred Wave 5 | YES | `FoldioVersionComponents.kt` / `FoldioVersionActionsSheet.kt` |
| `isDestructive` alias preserved in FoldioDialog | YES | `FoldioDialog.kt:70,72` — existing call sites compile |
| Consumer call-sites updated: FileBrowserScreen isDestructive (deprecated alias, compiles) | YES | `FileBrowserScreen.kt:681` |
| `SyncStatus` domain enum untouched; DS uses `ItemSyncStatus` everywhere | YES | No `SyncStatus` in DS except pre-existing `FoldioSyncStatusPill` |
| `when` exhaustiveness on `ItemSyncStatus` (no missing `else`) | YES | All `when(syncStatus)` in `SyncStatusIndicator.kt` cover all 12 values exhaustively |
| `when` exhaustiveness on `FoldioDialogKind` | YES | `DialogActions`/`kindIconAndTint` cover all 3 values exhaustively |
| Open question #2 (Warning confirm = FoldioPrimaryButton) | YES | `FoldioDialog.kt:176-183` — WARNING maps to FoldioPrimaryButton |
| Open question #3 (PaginationFooter ERROR state) | YES | `PaginationFooterState.ERROR` implemented |
| Open question #4 (SyncStatus rename → ItemSyncStatus) | YES | Done in same commit as 12-value expansion |
