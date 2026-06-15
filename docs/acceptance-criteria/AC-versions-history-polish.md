# Feature: Version History Screen — 8-Fix Polish
## Primary Spec: docs/implementation-plan/replan-2026-05-07.md (W5' / versioning track)
## Related Specs: docs/spec-sections/005-file-versioning-spec.md, 014-reliability-spec.md, 008-offline-access-spec.md, 015-security-spec.md

---

## Fix 1 — First-load shimmer skeleton shows until data or error settles

Root cause (current): `observeVersions().onEach` unconditionally sets `isLoading = false` on
every Room emission. The DAO emits `[]` immediately (empty cache) → skeleton skips → blank
list while the background refresh is still in flight. `VersionRepositoryImpl.observeVersions`
fires a fire-and-forget `refreshVersions` in `applicationScope`; errors are swallowed, so a
first-fetch failure with no cache silently leaves an infinite blank screen.

Fix: VM calls `refresh()` from `onStart`; skeleton clears only on a non-empty emission OR when
`refresh()` completes (success or failure). On failure-with-no-rows, `errorFullScreen` is set.
`VersionRepositoryImpl.observeVersions`'s own `onStart` fire-and-forget is removed to eliminate
the double-GET race.

### Acceptance Criteria

- [ ] **AC-VHP-1-001** GIVEN the file has no locally cached versions WHEN the screen opens THEN the shimmer skeleton (`TAG_LOADING`) is visible immediately and the version list (`TAG_VERSIONS_LIST`) is not. — **VM-testable**: emit `[]` from DAO flow, assert `isLoading = true` and `rows.isEmpty()`
- [ ] **AC-VHP-1-002** GIVEN the first network fetch is still in flight WHEN the DAO emits an empty list THEN `isLoading` stays `true`. — **VM-testable**: hold the refresh call suspended, emit `[]`, assert `isLoading = true`
- [ ] **AC-VHP-1-003** GIVEN the first network fetch succeeds WHEN the DAO emits at least one version THEN `isLoading` flips `false` and the skeleton is replaced by the list. — **VM-testable**: emit non-empty list, assert `isLoading = false` and `rows.isNotEmpty()`
- [ ] **AC-VHP-1-004** GIVEN no cached versions exist WHEN the first network fetch returns an error THEN `errorFullScreen` is set, `isLoading` is `false`, and the full-screen error (`TAG_ERROR_FULL`) is visible instead of the skeleton. — **VM-testable**: stub `refreshVersions` to return `Result.Failure`, emit `[]`, assert `errorFullScreen != null` and `isLoading = false`
- [ ] **AC-VHP-1-005** GIVEN the screen opens with a non-empty Room cache WHEN the background refresh fails THEN the cached rows remain visible, `errorBanner` is set, and `isLoading` stays `false` (no skeleton). — **VM-testable**: pre-populate DAO, stub refresh failure, assert `rows.isNotEmpty()` and `errorBanner != null`
- [ ] **AC-VHP-1-006** GIVEN the repository's `onStart` fire-and-forget refresh has been removed WHEN `observeVersions` is called THEN only ONE `GET /versions` request is issued on subscribe (not two concurrent requests racing `replaceFor`). — **VM-testable** via MockEngine: assert exactly one HTTP call on subscribe
- [ ] **AC-VHP-1-007** GIVEN cached rows exist WHEN `observeVersions` emits a revalidation update THEN `isLoading` is NOT flipped (no second skeleton). — **VM-testable**: emit rows, then emit updated rows, assert `isLoading` never becomes `true` after first emission

---

## Fix 2 — "Restore as current" confirmation dialog

Root cause (current): `onRestoreVersion` (VM line 433) calls `versionRepository.restoreVersion`
immediately with no user confirmation step. Figma node `1870:12669` requires a dialog.

Fix: `OnRestoreVersion` sets `restoreConfirmVersion` in state (no network). New `ConfirmRestore`
action executes the network call. `DismissRestoreConfirm` clears without network call.

### Acceptance Criteria

- [ ] **AC-VHP-2-001** GIVEN the actions sheet is open WHEN the user taps "Restore" THEN the actions sheet closes and a confirmation dialog appears WITHOUT any network call to `restoreVersion`. — **VM-testable**: dispatch `OnRestoreVersion`, assert `restoreConfirmVersion != null`, assert `restoreVersion` NOT called
- [ ] **AC-VHP-2-002** GIVEN the restore confirm dialog is open WHEN the user taps "Restore as vN" (confirm) THEN `versionRepository.restoreVersion` is called for the correct version. — **VM-testable**: dispatch `ConfirmRestore`, verify `restoreVersion` invoked
- [ ] **AC-VHP-2-003** GIVEN the restore confirm dialog is open WHEN the user taps "Cancel" THEN `versionRepository.restoreVersion` is NOT called and `restoreConfirmVersion` is cleared. — **VM-testable**: dispatch `DismissRestoreConfirm`, assert `restoreVersion` not called and `restoreConfirmVersion == null`
- [ ] **AC-VHP-2-004** GIVEN the restore confirm dialog is showing WHEN rendered THEN the title reads "Restore {vN} as current?" (e.g. "Restore v2 as current?"). — **Device/visual**: verify against Figma node `1870:12669`
- [ ] **AC-VHP-2-005** GIVEN the restore confirm dialog is showing WHEN rendered THEN the confirm button label reads "Restore as {next vN}" (e.g. "Restore as v5" when current max is v4). — **Device/visual**: check `nextVersionNumber(rows)` is used for the confirm arg
- [ ] **AC-VHP-2-006** GIVEN the restore confirm dialog is showing WHEN rendered THEN the body text reads "{vN} is created from {selectedVN}'s contents. Your existing versions stay in history — nothing is overwritten." — **Device/visual**: verify string `versions_restore_dialog_body` interpolation
- [ ] **AC-VHP-2-007** GIVEN a restore is in-flight WHEN `ConfirmRestore` is dispatched a second time THEN the second dispatch is a no-op (idempotency guard via `pendingRestoreIds` must be active before the dialog confirms). — **VM-testable**: suspend restore, dispatch `ConfirmRestore` twice, assert one call
- [ ] **AC-VHP-2-008** GIVEN the screen is offline WHEN `OnRestoreVersion` is dispatched THEN the dialog does NOT open (offline guard runs before showing the dialog). — **VM-testable**: set `isOffline = true`, dispatch `OnRestoreVersion`, assert `restoreConfirmVersion == null`

---

## Fix 3 — "View this version" opens edit mode; row-body tap opens actions sheet

Root cause (current): `onViewVersion` delegates to `onRowClick` (line 283) which calls
`externalEditor.view` (read-only). The current version early-returns. Row body tap also
invokes `onRowClick` which opened the viewer — it should open the actions sheet instead.

Fix: `onViewVersion` calls new `launchExternalEdit` (using `externalEditor.edit`). Row-body
tap (`OnRowClick`) now sets `selectedVersion` to open the actions sheet. The current-version
early-return in `onRowClick` is removed.

### Acceptance Criteria

- [ ] **AC-VHP-3-001** GIVEN any version row body is tapped WHEN `OnRowClick` is dispatched THEN `state.selectedVersion` is set to that version (actions sheet opens), not the viewer. — **VM-testable**: dispatch `OnRowClick(version)`, assert `selectedVersion == version`
- [ ] **AC-VHP-3-002** GIVEN the current version row body is tapped WHEN `OnRowClick` is dispatched THEN the actions sheet opens (no longer a no-op early return). — **VM-testable**: dispatch `OnRowClick(currentVersion)`, assert `selectedVersion == currentVersion`
- [ ] **AC-VHP-3-003** GIVEN the actions sheet is open WHEN "View this version" is tapped THEN `externalEditor.edit` is called (not `externalEditor.view`). — **VM-testable**: stub `ExternalEditor`, dispatch `OnViewVersion`, assert `edit()` called, `view()` NOT called
- [ ] **AC-VHP-3-004** GIVEN "View this version" is tapped for the CURRENT version THEN `externalEditor.edit` is still called (no early return for current). — **VM-testable**: dispatch `OnViewVersion(currentVersion)`, assert `edit()` called
- [ ] **AC-VHP-3-005** GIVEN the edit launch returns `EditLaunchResult.LAUNCHED` WHEN `OnViewVersion` completes THEN no snackbar is shown. — **VM-testable**: stub `edit` → LAUNCHED, assert no `ShowSnackbar` event
- [ ] **AC-VHP-3-006** GIVEN the edit launch returns `EditLaunchResult.NO_APP` THEN the `external_view_no_app` snackbar is shown. — **VM-testable**: stub `edit` → NO_APP, assert `ShowSnackbar(external_view_no_app)`
- [ ] **AC-VHP-3-007** GIVEN the edit launch returns `EditLaunchResult.FAILED` THEN the `external_view_failed` snackbar is shown parameterised with the file name. — **VM-testable**: stub `edit` → FAILED, assert `ShowSnackbar(external_view_failed, fileName)`
- [ ] **AC-VHP-3-008** GIVEN the screen is offline WHEN `OnViewVersion` is dispatched THEN `externalEditor.edit` is NOT called and the `external_view_offline_unavailable` snackbar is shown. — **VM-testable**: set `isOffline = true`, dispatch `OnViewVersion`, assert no `edit()` call
- [ ] **AC-VHP-3-009** GIVEN `OnViewVersion` is dispatched THEN `chooserActivityCoordinator.onChooserLaunched()` is called before `externalEditor.edit`. — **VM-testable**: verify call ordering with stub

---

## Fix 4 — Screen title is static "Version history"

Root cause (current): `FileVersionsTopBar` passes `state.fileName` as a format arg to
`versions_screen_title = "%1$s · Versions"` (line 212). Should render a static string.

### Acceptance Criteria

- [ ] **AC-VHP-4-001** GIVEN the Version History screen is open WHEN the top bar renders THEN the title text is "Version history" (no file name, no `· Versions` suffix). — **Device/visual**
- [ ] **AC-VHP-4-002** GIVEN `versions_screen_title` is updated to the static string "Version history" WHEN the `FileVersionsTopBar` composable calls `stringResource(Res.string.versions_screen_title)` THEN no format argument is passed. — **Unit-testable (compile-time)**: confirm the `fileName` arg is dropped from the call site
- [ ] **AC-VHP-4-003** GIVEN `state.fileName` is still present in `FileVersionsState` WHEN the VM uses it for view/download `displayName` fallback THEN removing the title arg does NOT break the download display-name logic. — **VM-testable**: dispatch `OnDownloadVersion`, assert `displayName` still contains file name

---

## Fix 5 — "All versions" list header above the list

Root cause (current): No section header exists above the `LazyColumn` of version rows.
Figma node `1842:12434` specifies an uppercase muted caption label "All versions".

### Acceptance Criteria

- [ ] **AC-VHP-5-001** GIVEN rows have loaded WHEN the list renders THEN an "All versions" label (from string `versions_all_versions_label`) is visible above the first row. — **Device/visual**: verify against Figma node `1842:12434`
- [ ] **AC-VHP-5-002** GIVEN the screen is in the skeleton/loading state (`isLoading = true`, `rows.isEmpty()`) WHEN rendered THEN the "All versions" header is NOT visible. — **Device/visual**
- [ ] **AC-VHP-5-003** GIVEN the screen is in full-screen error state (`errorFullScreen != null`) WHEN rendered THEN the "All versions" header is NOT visible. — **Device/visual**
- [ ] **AC-VHP-5-004** GIVEN the "All versions" label renders THEN it uses a DS caption style / muted color token consistent with Figma node `1842:12434` (not body/title size). — **Visual-only**: designer audit required

---

## Fix 6 — Cleanup dialog copy: title + plural-aware body

Root cause (current): The `FoldioDialog` at `FileVersionsScreen.kt:189` uses
`versions_cleanup_dialog_title` (old copy) and `versions_cleanup_dialog_body` (old copy, no
count arg). Correct title is "Clean up older versions?"; body must be count-aware with N =
non-current, non-pinned version count.

### Acceptance Criteria

- [ ] **AC-VHP-6-001** GIVEN the cleanup dialog is open WHEN rendered THEN the title reads exactly "Clean up older versions?". — **Device/visual**
- [ ] **AC-VHP-6-002** GIVEN N > 1 deletable versions exist WHEN the cleanup dialog renders THEN the body reads "{N} older versions will be permanently deleted. The current version and pinned versions are kept." — **Device/visual + VM-testable**: assert `cleanupDeletableCount` computed correctly from `rows.count { !it.version.isCurrent && !it.isPinned }`
- [ ] **AC-VHP-6-003** GIVEN exactly N = 1 deletable version exists WHEN the cleanup dialog renders THEN the body reads "1 older version will be permanently deleted. The current version and pinned versions are kept." (singular form from `versions_cleanup_dialog_body_one`). — **Device/visual + VM-testable**
- [ ] **AC-VHP-6-004** GIVEN `cleanupDeletableCount` is derived as a `FileVersionsState` property WHEN rows contain a mix of current, pinned, and deletable versions THEN only non-current and non-pinned rows are counted. — **VM-testable**: set up rows with isCurrent=true, isPinned=true, and plain versions; assert `cleanupDeletableCount` equals plain-only count
- [ ] **AC-VHP-6-005** GIVEN the cleanup dialog is open WHEN rendered THEN the confirm button remains red/destructive and keeps its existing text (`versions_cleanup_dialog_confirm`). — **Device/visual**

---

## Fix 7 — Delete single version shows confirmation dialog first

Root cause (current): `onDeleteVersion` (VM line 468) calls `versionRepository.deleteVersion`
immediately after the isCurrent/isPinned pre-flight guards. Figma node `1870:12704` requires a
destructive confirm dialog first.

Fix: `OnDeleteVersion` sets `deleteConfirmVersion` in state (no network call) after the
pre-flight guards pass. New `ConfirmDelete` action executes the network call. `DismissDeleteConfirm`
clears without network call.

### Acceptance Criteria

- [ ] **AC-VHP-7-001** GIVEN a non-current, non-pinned version row's Delete is tapped WHEN `OnDeleteVersion` is dispatched THEN `deleteConfirmVersion` is set and `versionRepository.deleteVersion` is NOT called. — **VM-testable**: dispatch `OnDeleteVersion(pastVersion)`, assert `deleteConfirmVersion != null`, assert `deleteVersion` not called
- [ ] **AC-VHP-7-002** GIVEN the delete confirm dialog is open WHEN the user taps "Delete" (confirm) THEN `versionRepository.deleteVersion` is called for the correct version and `deleteConfirmVersion` is cleared. — **VM-testable**: dispatch `ConfirmDelete`, verify `deleteVersion` invoked and `deleteConfirmVersion == null`
- [ ] **AC-VHP-7-003** GIVEN the delete confirm dialog is open WHEN the user taps "Cancel" THEN `versionRepository.deleteVersion` is NOT called and `deleteConfirmVersion` is cleared. — **VM-testable**: dispatch `DismissDeleteConfirm`, assert `deleteVersion` not called and `deleteConfirmVersion == null`
- [ ] **AC-VHP-7-004** GIVEN the delete confirm dialog is showing WHEN rendered THEN the title reads "Delete {vN}?" (e.g. "Delete v2?"). — **Device/visual**: verify against Figma node `1870:12704`
- [ ] **AC-VHP-7-005** GIVEN the delete confirm dialog is showing WHEN rendered THEN the body reads "{vN} from {timestamp} · {device} will be permanently deleted. Your current version is unaffected." using the row's `timestamp` and `deviceName` (or `versions_unknown_device` fallback). — **Device/visual**
- [ ] **AC-VHP-7-006** GIVEN the delete confirm dialog is showing WHEN rendered THEN the layout is HORIZONTAL (Cancel as ghost button, Delete as red/destructive pill), matching Figma `1870:12704`. — **Device/visual + designer audit**
- [ ] **AC-VHP-7-007** GIVEN a delete is in-flight WHEN the confirm dialog's "Delete" is tapped a second time THEN the second tap is a no-op (idempotency guard via `pendingDeleteIds`). — **VM-testable**: suspend `deleteVersion`, dispatch `ConfirmDelete` twice, assert one call
- [ ] **AC-VHP-7-008** GIVEN `OnDeleteVersion` is dispatched for the CURRENT version THEN the existing `versions_snackbar_delete_current_blocked` INFO snackbar fires and `deleteConfirmVersion` is NOT set (pre-flight guard unchanged). — **VM-testable**
- [ ] **AC-VHP-7-009** GIVEN `OnDeleteVersion` is dispatched for a PINNED version THEN the `versions_snackbar_delete_pinned_blocked` INFO snackbar fires and `deleteConfirmVersion` is NOT set. — **VM-testable**
- [ ] **AC-VHP-7-010** GIVEN the confirm dialog shows `isConfirmLoading = true` WHEN a delete is in-flight (version id in `pendingDeleteIds`) THEN the confirm button shows a spinner. — **Device/visual**

---

## Fix 8 — Overflow "Delete old versions" menu item is destructive red

Root cause (current): `DropdownMenuItem` at `FileVersionsScreen.kt:230` renders text and the
`Icons.Filled.History` icon in the default `onSurface` color. Must be `MaterialTheme.colorScheme.error`
= `FoldioError` (`#F24D4D`). No hardcoded hex — use the theme token.

### Acceptance Criteria

- [ ] **AC-VHP-8-001** GIVEN the overflow menu is open WHEN the "Delete old versions" item renders THEN the text color is `MaterialTheme.colorScheme.error`. — **Device/visual**
- [ ] **AC-VHP-8-002** GIVEN the overflow menu is open WHEN the "Delete old versions" item renders THEN the leading icon color is `MaterialTheme.colorScheme.error`. — **Device/visual**
- [ ] **AC-VHP-8-003** GIVEN the tint is applied WHEN inspected at code level THEN the `DropdownMenuItem` uses the `colors = MenuDefaults.itemColors(textColor = error, leadingIconColor = error)` param (NO hardcoded `Color(0xFFF24D4D)` hex in the call site). — **Code review / compile-time**
- [ ] **AC-VHP-8-004** GIVEN a dark theme is active WHEN the overflow menu renders THEN the destructive color resolves to the dark-variant of `colorScheme.error` (no static color bypass). — **Device/visual**

---

## DS Touch-point — FoldioDialog restore kind/glyph

- [ ] **AC-VHP-DS-001** GIVEN `FoldioDialogKind.RESTORE` is added WHEN the restore confirm dialog renders THEN the icon is a restore/backup glyph (e.g. `Icons.Default.SettingsBackupRestore`) on a primary-blue plate, matching Figma DS node `813:158` / `820:244`. — **Device/visual + designer audit**
- [ ] **AC-VHP-DS-002** GIVEN the existing `FoldioDialogKind` variants (DESTRUCTIVE, INFO, etc.) WHEN `RESTORE` is added THEN existing dialog golden tests continue to pass (no `kindIconAndTint` regressions). — **Screenshot golden**

---

## Regression-Risk — Must-still-PASS behaviors

The following behaviors were correct BEFORE this change and MUST remain passing after all 8 fixes land.

- [ ] **REG-001** Pin/unpin optimistic toggle: tapping the pin icon immediately reflects the new pinned state in the row's DS atom before the PATCH settles; on failure the row reverts to the server-confirmed state from Room. (`togglePin` / `pendingPinSwitchIds` path — must NOT be disturbed by the new `restoreConfirmVersion` / `deleteConfirmVersion` state fields.)
- [ ] **REG-002** Offline read-only banner: when `isOffline = true`, the `TAG_OFFLINE_BANNER` `FoldioInlineCard` is visible and write actions (Restore, Delete, Pin, Cleanup) are gated. The new restore/delete confirm dialogs must also be suppressed when offline (same guard already in `onRestoreVersion` / `onDeleteVersion` — verify it runs BEFORE setting `restoreConfirmVersion` / `deleteConfirmVersion`).
- [ ] **REG-003** Error banner vs full-screen-error split: error banner (`TAG_ERROR_BANNER`) only shows when cached rows exist; full-screen error (`TAG_ERROR_FULL`) only shows when rows are empty. The two states are mutually exclusive and neither shows alongside a skeleton. The loading-state fix in Fix 1 must not collapse this split.
- [ ] **REG-004** Double-tap guards for Restore: `pendingRestoreIds` blocks a concurrent second `ConfirmRestore` call for the same version while the first POST is in-flight (ERR-007 pattern). Guard must remain active on the `ConfirmRestore` action path, not on the old `OnRestoreVersion` path.
- [ ] **REG-005** Double-tap guards for Delete: `pendingDeleteIds` blocks a concurrent second `ConfirmDelete` call for the same version while the first DELETE is in-flight. Guard must remain active on the `ConfirmDelete` action path.
- [ ] **REG-006** Double-tap guards for Pin: `pendingPinSwitchIds` blocks a concurrent second pin-toggle while the first PATCH is in-flight. Must be unaffected by this change.
- [ ] **REG-007** SSE-triggered refresh via `SyncEventDispatcher` / `onItemUpdated`: an `ITEM_UPDATED` SSE event for the open file causes `refreshVersions` to fire and the version list to update. The removal of the `VersionRepositoryImpl.observeVersions` onStart fire-and-forget must NOT remove the `onItemUpdated` path. Verify the `subscriberCounts` ref-count lifecycle is intact.
- [ ] **REG-008** Download / save-as flow: tapping "Download" in the actions sheet calls `externalEditor.download` (SAF ACTION_CREATE_DOCUMENT), pre-fills the picker with a version-tagged filename (e.g. `Markdown-v2.md`), and `chooserActivityCoordinator.onChooserLaunched()` is called first. The `OnViewVersion` → edit change must NOT touch the `OnDownloadVersion` path.
- [ ] **REG-009** Version row ordering — current at top: `VersionRepositoryImpl` returns versions DESC by `versionNumber`; the current version (highest number) appears at position 0 in `state.rows`. No reordering introduced by the "All versions" header or any state-field additions.
- [ ] **REG-010** Cleanup bulk action flow: tapping overflow → "Delete old versions" opens the cleanup confirm dialog (`showCleanupConfirm = true`); confirm calls `cleanupNonPinnedVersions`; the dialog shows a spinner while `isCleanupInflight = true`; success/failure surfaces the appropriate snackbar. The copy-change in Fix 6 must not break these mechanics.
- [ ] **REG-011** Actions sheet dismiss on all sheet actions: every sheet action (View, Download, Restore, Delete, Pin) dismisses the sheet (`selectedVersion = null`) immediately before branching into its own flow. The confirm-dialog intermediary for Restore (Fix 2) and Delete (Fix 7) must not leave the sheet open behind the dialog.
- [ ] **REG-012** `VersionRepositoryImpl` per-fileId write serialisation mutex: the `fileWriteMutexes` pattern that prevents a concurrent `refreshVersions` from clobbering a targeted `upsert` (pin) or `deleteByVersionId` must be unaffected by the removal of the `observeVersions` onStart fire-and-forget. The mutex usage inside `setPinned`, `deleteVersion`, and `refreshVersions` is unchanged.
