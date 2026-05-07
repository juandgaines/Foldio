# DSM-003 — 2026-05-07 Components Rework — Code Delta

**Track:** DS Migration
**Branch:** feature/ds-migration-2026-05-07-rework
**Source of truth:** Figma node 813:158 (file p3GmbWG5ZFgHFM4BzXHzCw)
**Iteration:** Dark mode only. Light deferred.
**Inputs:**
- docs/design-cache/ds-components-inventory.md
- docs/design-cache/ds-components-summary.md
- docs/design-cache/ds-components-screenshots/ (47 PNGs)

## Summary

- Total Figma components: 47 (1 platform-only — `push-notification` — excluded from Compose work; net 46)
- Existing Compose files mapped: 18
- Net-new components to author: 22
- Components with state/variant drift: 7
- Components with token drift only: 1
- Components with structural drift: 2
- Components with no change needed: 14

Counts above sum to more than 46 because a few components carry multiple drift kinds (e.g. `button` is STATE_DRIFT and TOKEN_DRIFT). The per-component sections below are authoritative.

## Per-component delta

### password-rule-row (Figma node `813:222`)

- **Code mapping**: `core/designsystem/components/FoldioPasswordRulesChecklist.kt`
- **Delta type**: `NO_CHANGE`
- **Required edits**: none. Compose already renders three visual states: `passed=true` → `extended.success` + check icon, `passed=false` → `error` + close icon, and the implicit "partial" simply maps to one rule passing while another fails inside the list. Figma's `State=Partial` is a per-rule state and the existing `PasswordRuleResult.passed: Boolean` already drives it.
- **Consumers**: `auth/presentation/register/RegisterScreen.kt`, `auth/presentation/passwordreset/ResetPasswordScreen.kt`
- **Risk**: low
- **Phase 3 owner**: presentation-dev (no work expected)

### fab (Figma node `813:265`)

- **Code mapping**: `core/designsystem/components/FoldioFab.kt`
- **Delta type**: `STATE_DRIFT`
- **Required edits**:
  - Existing `FoldioFab` only renders `State=Collapsed` (56×56 circular FAB).
  - Add an `ExpandedMvp` state — the shipping subset (177×168) that reveals a vertical mini-menu of upload actions (e.g. "Upload from Camera", "Upload from Files"). Defer `State=Expanded` (177×315 — full action set) until Wave 4 design lands.
  - Recommended API surface: introduce a sibling `FoldioExpandableFab` Composable that takes a `List<FabAction>` (icon + label + onClick) and renders Collapsed↔ExpandedMvp via animated visibility. Keep `FoldioFab` untouched for screens that only need the simple +.
- **Consumers**: `filemanagement/presentation/browser/FileBrowserScreen.kt`, `filemanagement/presentation/recents/RecentsScreen.kt`
- **Risk**: medium (new public composable; existing consumers untouched)
- **Phase 3 owner**: presentation-dev

### inline-card (Figma node `813:293`)

- **Code mapping**: `core/designsystem/components/FoldioInlineErrorBanner.kt`
- **Delta type**: `STRUCTURAL_DRIFT`
- **Required edits**:
  - Figma defines three kinds: `Warning`, `Info`, `Error`. Compose only handles Error and was named accordingly. Generalise to `FoldioInlineCard` with a `kind: InlineCardKind` enum (`WARNING`, `INFO`, `ERROR`).
  - Color mapping per kind: `WARNING` → `extended.warning` 10% fill / 30% border / `extended.warning` text; `INFO` → `primary` 10% / 30% / `primary` text; `ERROR` → existing tokens (no change). Reuse existing `FoldioInlineErrorBanner` shell as the layout — only the fill/border/text colors and leading icon vary by kind.
  - Keep `FoldioInlineErrorBanner` as a thin alias/wrapper that calls the new `FoldioInlineCard(kind = ERROR, …)` so the Wave 1 auth screens compile without churn. Wrapper can be deprecated in a follow-up.
- **Consumers**: `auth/presentation/login/LoginScreen.kt`, `auth/presentation/passwordreset/ResetPasswordScreen.kt` (existing), `filemanagement/presentation/browser/FileBrowserScreen.kt` (anticipated for Warning/Info banners — verify in Phase 3)
- **Risk**: medium (rename/expand; alias keeps existing call sites green)
- **Phase 3 owner**: presentation-dev

### empty-state (Figma node `813:324`)

- **Code mapping**: `core/designsystem/components/FoldioStateComponents.kt` (`FoldioEmptyState`)
- **Delta type**: `NO_CHANGE`
- **Required edits**: none. Existing `FoldioEmptyState(message, icon, subtitle, actionText, onAction)` is generic enough to render all five Figma scenarios (`EmptyFolder`, `NoResults`, `UpToDate`, `NoRecent`, `NoOffline`) by passing the right copy + icon at the call site. The Figma scenarios are content variants, not structural variants. Document the five canonical icon/copy bundles in the screen design caches when those land.
- **Consumers**: `filemanagement/presentation/browser/FileBrowserScreen.kt`, `filemanagement/presentation/recents/RecentsScreen.kt`, `filemanagement/presentation/search/SearchScreen.kt`, `filemanagement/presentation/move/MovePickerScreen.kt`
- **Risk**: low
- **Phase 3 owner**: presentation-dev (only at screen level — no DS edits)

### toggle (binary on/off) (Figma node `816:190`)

- **Code mapping**: `NEW`
- **Delta type**: `NEW`
- **Required edits**: net-new `FoldioSwitch` Composable wrapping Material 3 `Switch`. Signature sketch:
  ```
  @Composable
  fun FoldioSwitch(
      checked: Boolean,
      onCheckedChange: (Boolean) -> Unit,
      modifier: Modifier = Modifier,
      enabled: Boolean = true,
  )
  ```
  - Container 180dp wide × 44dp tall per Figma. Use `MaterialTheme.colorScheme.primary` for the on-state thumb track, `surfaceVariant` for off.
  - This is the only component on the page with explicit `Theme=Light` variants; for this iteration we only ship dark.
- **Consumers**: none yet. Settings (Wave 6) will be the first consumer.
- **Risk**: low (no current call sites; pure addition)
- **Phase 3 owner**: presentation-dev

### button (Figma node `817:198`)

- **Code mapping**: `core/designsystem/components/FoldioButtons.kt`
- **Delta type**: `STATE_DRIFT` + `TOKEN_DRIFT`
- **Required edits**:
  - **NEW kind — `FoldioGhostButton`**. Signature mirrors the existing primary/secondary:
    ```
    @Composable
    fun FoldioGhostButton(
        text: String,
        onClick: () -> Unit,
        enabled: Boolean = true,
        isLoading: Boolean = false,
        modifier: Modifier = Modifier,
    )
    ```
    No background, no border, label `onSurface` (`#F2F2F7` dark). Disabled drops label opacity to 0.4. Loading swaps label for a 20dp spinner (mirror primary).
  - **NEW size — XS** for all four kinds. Add a `size: FoldioButtonSize = FoldioButtonSize.Default` parameter (enum: `Default`, `XS`). Default = current 48dp height / 160dp min-width. XS = 22dp height / 64dp min-width, label still Inter Semi Bold 15 per Figma (font does not shrink). Apply via `heightIn(min = …)` and `widthIn(min = …)`.
  - **STATE — Loading on Secondary + Destructive.** Currently only `FoldioPrimaryButton` exposes `isLoading`. Figma defines Loading for all four kinds. Add `isLoading: Boolean = false` to `FoldioSecondaryButton` and `FoldioDestructiveButton` and render the spinner using `colorScheme.primary` (secondary) and `colorScheme.onError` (destructive). The Loading state for `FoldioGhostButton` uses `onSurface`.
  - **STATE — Disabled colors verification.** `FoldioPrimaryButton` already uses `primary @ 0.4f` + `onPrimary @ 0.6f`. Figma's disabled rendering for Secondary is "border + label at reduced opacity" — extend `FoldioSecondaryButton` to set `disabledBorderColor = outline @ 0.4f` and `disabledContentColor = primary @ 0.4f`. Destructive: `disabledContainerColor = error @ 0.4f`, `disabledContentColor = onError @ 0.6f`.
  - **TOKEN — Secondary border thickness**. Figma specifies a 1.5dp border; current code uses 1dp. Update to 1.5dp.
  - **TOKEN — Secondary border color**. Current code binds `colorScheme.outline` (`#2A2A32` dark, near-invisible). Figma binds `primary` (`#4F8EF7`). Change `border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)`.
- **Consumers**: `auth/presentation/onboarding/OnboardingScreen.kt`, `auth/presentation/login/LoginScreen.kt`, `auth/presentation/register/RegisterScreen.kt`, `auth/presentation/passwordreset/ForgotPasswordScreen.kt`, `auth/presentation/passwordreset/ResetPasswordScreen.kt`, `filemanagement/presentation/move/MovePickerScreen.kt`, `core/designsystem/components/FoldioStateComponents.kt`, `core/designsystem/components/FoldioDialog.kt`
- **Risk**: high (8 call sites across auth + file management; secondary border color change is visually loud; loading-param addition is source-compatible because of default value)
- **Phase 3 owner**: presentation-dev

### input-field (Figma node `819:220`)

- **Code mapping**: `core/designsystem/components/FoldioTextFields.kt`
- **Delta type**: `STATE_DRIFT`
- **Required edits**:
  - Existing `FoldioTextField` covers Default / Focused / Error implicitly via the `borderColor` when-block and via the `error: String?` param. Add explicit `Disabled` state by exposing `enabled: Boolean = true` (forwarded to `TextField`) and applying border `outline @ 0.4f` + content alpha 0.5f when disabled.
  - `Filled` state visually identical to `Default` once a value is present, but Figma renders it with the same border treatment as Default — no code change needed beyond confirming with Phase 4 visual diff.
  - Material3 `TextField` 56dp minimum vs Figma 48dp is a documented drift (see in-source comment). Carry over as-is for this iteration; tracked deviation, not a Phase 3 fix.
- **Consumers**: `auth/presentation/login/LoginScreen.kt`, `auth/presentation/register/RegisterScreen.kt`, `auth/presentation/passwordreset/ForgotPasswordScreen.kt`, `auth/presentation/passwordreset/ResetPasswordScreen.kt`, `filemanagement/presentation/browser/FileBrowserScreen.kt`
- **Risk**: low (param addition with default; no behaviour change for existing callers)
- **Phase 3 owner**: presentation-dev

### snackbar (Figma node `820:192`)

- **Code mapping**: `NEW` (M3 default `Snackbar` wired through `FoldioScaffold.snackbarHostState` today; no `FoldioSnackbar` exists)
- **Delta type**: `NEW`
- **Required edits**: net-new `FoldioSnackbar` Composable rendering the six kinds. Signature sketch:
  ```
  @Composable
  fun FoldioSnackbar(
      message: String,
      kind: FoldioSnackbarKind,
      action: SnackbarAction? = null,
      modifier: Modifier = Modifier,
  )
  enum class FoldioSnackbarKind { SUCCESS, RECONNECT, ERROR, INFO, MOVE, BULK_PARTIAL }
  data class SnackbarAction(val label: String, val onClick: () -> Unit)
  ```
  - Container: `surfaceVariant` bg, 12dp radius, 360×48, 16dp horizontal padding, drop shadow (Compose `Modifier.shadow(elevation = 4.dp)`).
  - Icon per kind: SUCCESS → `Check` `extended.success`; ERROR → `ErrorOutline` `error`; INFO → `Info` `primary`; RECONNECT → `Refresh` `extended.warning`; MOVE → `DriveFileMove` `primary`; BULK_PARTIAL → `Warning` `extended.warning`.
  - Wire through `SnackbarHost` via a custom `snackbar = { data -> FoldioSnackbar(...) }` slot. Plumb the kind via `Snackbar.Visuals` extension (see existing 7 SnackbarHost callers — they currently pass plain strings).
- **Consumers**: `navigation/HomeNavGraph.kt`, `filemanagement/presentation/browser/FileBrowserScreen.kt`, `auth/presentation/login/LoginScreen.kt`, `auth/presentation/register/RegisterScreen.kt`, `auth/presentation/passwordreset/ForgotPasswordScreen.kt`, `auth/presentation/passwordreset/ResetPasswordScreen.kt`
- **Risk**: medium (touches 6 call sites; visual-only change but the kind plumbing requires care)
- **Phase 3 owner**: presentation-dev

### dialog (Figma node `820:244`)

- **Code mapping**: `core/designsystem/components/FoldioDialog.kt`
- **Delta type**: `STATE_DRIFT`
- **Required edits**:
  - Existing `FoldioDialog` covers Horizontal layout + Destructive/Info kinds (via `isDestructive: Boolean`). Figma adds `Warning` kind, `Stacked` layout, and two conflict-resolution kinds (`ResolveEditEdit`, `ResolveDeletedElsewhere`) — the latter two are Wave 5 work and out of scope for this iteration; document as deferred.
  - **For this iteration**:
    - Add `Warning` rendering: replace `isDestructive: Boolean` with `kind: FoldioDialogKind = INFO` (enum: `INFO`, `WARNING`, `DESTRUCTIVE`). Map kind to:
      - icon plate: 52×52 16dp-radius `kind`-tinted box (`error @ 0.12` for DESTRUCTIVE, `extended.warning @ 0.12` for WARNING, `primary @ 0.12` for INFO). Existing dialog has no icon plate at all — new structural element.
      - confirm button: DESTRUCTIVE → `FoldioDestructiveButton`, WARNING → `FoldioPrimaryButton` themed warning (or new `FoldioWarningButton` if needed — defer until Phase 3 confirms reuse), INFO → `FoldioPrimaryButton`.
    - Add `layout: FoldioDialogLayout = HORIZONTAL` (enum: `HORIZONTAL`, `STACKED`). Stacked = `Column` with confirm above cancel, both `fillMaxWidth()`. Horizontal = current `Row` with end alignment.
  - Keep `isDestructive` as a deprecated boolean helper that maps to `kind = DESTRUCTIVE` for source-compatibility.
- **Consumers**: `filemanagement/presentation/browser/FileBrowserScreen.kt` (delete confirmation, rename dialog wrapper)
- **Risk**: medium (signature change with deprecation alias; one external call site)
- **Phase 3 owner**: presentation-dev

### tab-toggle (Figma node `824:259`)

- **Code mapping**: `core/designsystem/components/FoldioSegmentedToggle.kt`
- **Delta type**: `NO_CHANGE`
- **Required edits**: none. The existing 45dp container with 12dp/9dp inner pill + `surfaceVariant` active fill matches the Figma single-symbol export. Verify width via Phase 4 visual diff if Phase 6 audit flags it.
- **Consumers**: `auth/presentation/login/LoginScreen.kt`, `auth/presentation/register/RegisterScreen.kt`
- **Risk**: low
- **Phase 3 owner**: presentation-dev (no work expected)

### sort-chips (Figma node `825:251`)

- **Code mapping**: `NEW`
- **Delta type**: `NEW`
- **Required edits**: net-new `FoldioSortChipsRow` (or `FoldioFilterChipRow`) rendering a horizontal row of selectable chips. Wraps Material 3 `FilterChip`. Signature sketch:
  ```
  @Composable
  fun <T> FoldioSortChipsRow(
      options: List<T>,
      selected: T,
      onSelect: (T) -> Unit,
      label: (T) -> String,
      modifier: Modifier = Modifier,
  )
  ```
  - Selected chip: `primary` container, `onPrimary` label.
  - Unselected: `surfaceVariant` container, `onSurfaceVariant` label.
- **Consumers**: none yet (sort UI is currently inline in `FileBrowserScreen.kt`'s sort sheet — to be migrated)
- **Risk**: low
- **Phase 3 owner**: presentation-dev

### sort-direction-toggle (Figma node `825:257`)

- **Code mapping**: `NEW`
- **Delta type**: `NEW`
- **Required edits**: net-new `FoldioSortDirectionToggle`. A two-option segmented toggle for Asc/Desc. Could reuse `FoldioSegmentedToggle` with two options + leading arrow icons; recommend a thin wrapper named explicitly so screens don't have to wire icons themselves. Signature sketch:
  ```
  @Composable
  fun FoldioSortDirectionToggle(
      direction: SortDirection,
      onDirectionChange: (SortDirection) -> Unit,
      modifier: Modifier = Modifier,
  )
  ```
- **Consumers**: none yet (inline today)
- **Risk**: low
- **Phase 3 owner**: presentation-dev

### filter-checkboxes (Figma node `825:271`)

- **Code mapping**: `NEW`
- **Delta type**: `NEW`
- **Required edits**: net-new `FoldioCheckboxRow`. A row composable wrapping Material 3 `Checkbox` + label + 48dp tap target. Signature sketch:
  ```
  @Composable
  fun FoldioCheckboxRow(
      checked: Boolean,
      onCheckedChange: (Boolean) -> Unit,
      label: String,
      modifier: Modifier = Modifier,
      enabled: Boolean = true,
  )
  ```
- **Consumers**: none yet
- **Risk**: low
- **Phase 3 owner**: presentation-dev

### radio-options (Figma node `825:281`)

- **Code mapping**: `NEW`
- **Delta type**: `NEW`
- **Required edits**: net-new `FoldioRadioRow`. Same shape as `FoldioCheckboxRow` but with Material 3 `RadioButton`. Signature sketch:
  ```
  @Composable
  fun FoldioRadioRow(
      selected: Boolean,
      onSelect: () -> Unit,
      label: String,
      modifier: Modifier = Modifier,
      enabled: Boolean = true,
  )
  ```
- **Consumers**: none yet
- **Risk**: low
- **Phase 3 owner**: presentation-dev

### storage-card (Figma node `828:294`)

- **Code mapping**: `NEW` (`StorageIndicator.kt` exists but renders only the inline progress bar, not the card)
- **Delta type**: `NEW`
- **Required edits**: net-new `FoldioStorageCard` with two layouts (`ROW`, `COLUMN`) and three sync states (`SYNCED`, `SYNCING`, `OFFLINE`). Signature sketch:
  ```
  @Composable
  fun FoldioStorageCard(
      usedBytes: Long,
      totalBytes: Long,
      syncState: SyncCardState,
      layout: StorageCardLayout = StorageCardLayout.ROW,
      modifier: Modifier = Modifier,
  )
  enum class StorageCardLayout { ROW, COLUMN }
  enum class SyncCardState { SYNCED, SYNCING, OFFLINE }
  ```
  - ROW: 362×105 — left column with label + bytes, right column with sync icon + state copy.
  - COLUMN: 260×262 — vertical layout for Home dashboard slot.
  - Reuse existing `formatStorageBytes` from `StorageIndicator.kt` for byte formatting.
- **Consumers**: none yet (Wave 6 settings/storage)
- **Risk**: low
- **Phase 3 owner**: presentation-dev

### storage-indicator (Figma node `838:316`)

- **Code mapping**: `core/designsystem/components/StorageIndicator.kt`
- **Delta type**: `STATE_DRIFT`
- **Required edits**:
  - Existing `StorageIndicator` covers `Normal` and `Warning` (≥0.9 fill threshold). Add `Critical` (≥0.95? — verify Figma) and `Offline` states.
  - Add `state: StorageState? = null` override param. When null, derive from fraction (current behaviour). Otherwise, render explicit state:
    - `CRITICAL` → `error` indicator color.
    - `OFFLINE` → `extended.offline` indicator color, override label copy with "Offline" suffix.
  - Add `size: StorageIndicatorSize = StorageIndicatorSize.FULL` (`FULL` = current 200×40, `COMPACT` = 40×40 — drop label, render circular progress with sync icon overlay).
- **Consumers**: anticipated `FileBrowserScreen.kt` toolbar + Settings (none currently — code-grep yielded no consumers in feature code)
- **Risk**: low (no current external call sites; additive params)
- **Phase 3 owner**: presentation-dev

### app-bar / brand (Figma node `925:203`)

- **Code mapping**: `NEW`
- **Delta type**: `NEW`
- **Required edits**: net-new `FoldioBrandTopBar`. 390×56 with logo / wordmark centred. Signature sketch:
  ```
  @Composable
  fun FoldioBrandTopBar(
      modifier: Modifier = Modifier,
      trailing: @Composable (() -> Unit)? = null,
  )
  ```
- **Consumers**: anticipated for a future Home dashboard screen
- **Risk**: low
- **Phase 3 owner**: presentation-dev

### nav-bar / BottomBar · Labeled (Figma node `971:399`)

- **Code mapping**: `navigation/FoldioBottomBar.kt`
- **Delta type**: `STATE_DRIFT`
- **Required edits**: see `nav` (`1052:763`) entry — same code surface; the `nav-bar` symbol is a preview of the BottomBar style only.
- **Consumers**: `App.kt`
- **Risk**: see `nav`
- **Phase 3 owner**: presentation-dev

### file-icon (Figma node `995:481`)

- **Code mapping**: `core/designsystem/components/FileTypeIcon.kt` + `FileTypeStyle.kt`
- **Delta type**: `NO_CHANGE`
- **Required edits**: none. Existing `rememberFileTypeStyle` covers all 9 Figma file types: Image (image/*), Video (mp4/mov/avi), PDF (pdf), Document (doc/docx + txt/md), Archive (zip/rar), Code (txt/md), Audio (defaults to generic — see open question), Generic (default branch), Folder (`isFolder=true`). Verify Audio mapping in Phase 4 visual diff — we currently route audio extensions to the generic branch.
- **Consumers**: `core/designsystem/components/FileItemRow.kt` (transitively through callers), `filemanagement/presentation/browser/FileBrowserScreen.kt`, `filemanagement/presentation/recents/RecentsScreen.kt`, `filemanagement/presentation/search/SearchScreen.kt`, `filemanagement/presentation/move/MovePickerScreen.kt`
- **Risk**: low
- **Phase 3 owner**: presentation-dev (Audio mapping if visual diff flags it)

### sync-badge (Figma node `1001:472`)

- **Code mapping**: `core/designsystem/components/SyncStatus.kt` + `SyncStatusIndicator.kt`
- **Delta type**: `STATE_DRIFT`
- **Required edits**:
  - Existing `SyncStatus` enum has 3 values (`SYNCED`, `SYNCING`, `CONFLICT`). Figma defines 12 states for the file-row badge. Expand the DS-level enum:
    ```
    enum class SyncStatus {
        SYNCED, AVAILABLE, UNAVAILABLE, SYNCING,
        UPLOADING, UPLOAD_QUEUED,
        ERROR, CONFLICT,
        DOWNLOADING, DOWNLOAD_FAILED, DOWNLOAD_QUEUED,
        PARTIALLY_OFFLINE,
    }
    ```
  - Note name collision: `sync/domain/SyncStatus` (CONNECTING/SYNCED/PAUSED/ERROR/OFFLINE) is a different enum scoped to the global sync engine. Keep these separate — the DS one is per-item, the domain one is engine-wide. Document the distinction in the SyncStatus.kt header comment.
  - Extend `SyncStatusIndicator` to render an icon+tint for each new state:
    - `AVAILABLE` (cloud check) → `extended.success`
    - `UNAVAILABLE` (cloud off) → `extended.offline`
    - `UPLOADING` / `DOWNLOADING` → `Sync` `primary` (rotating)
    - `UPLOAD_QUEUED` / `DOWNLOAD_QUEUED` → `Schedule` `extended.offline`
    - `DOWNLOAD_FAILED` → `CloudOff` `error`
    - `ERROR` → `ErrorOutline` `error`
    - `PARTIALLY_OFFLINE` → split-cloud `extended.warning`
    - existing `CONFLICT`/`SYNCING`/`SYNCED` unchanged
- **Consumers**: `core/designsystem/components/FileItemRow.kt`. Indirect: every screen rendering rows.
- **Risk**: high (DS enum is referenced by domain mappers — verify there is no commonMain mapper expecting only 3 values; expanding an enum is binary-incompatible if any `when` lacks `else`)
- **Phase 3 owner**: presentation-dev (with shared-dev review of any domain `SyncStatus` mapper)

### nav (Drawer/BottomBar/Rail) (Figma node `1052:763`)

- **Code mapping**: `navigation/FoldioBottomBar.kt` (BottomBar only)
- **Delta type**: `STATE_DRIFT` + `NEW`
- **Required edits**:
  - **STATE_DRIFT on existing BottomBar**: add a `SyncDot` overlay on each `NavigationBarItem` per `SyncDot=None/Syncing/Failed`. Implementation: wrap the Files item's icon in a `BadgedBox` rendering a 6dp dot — `primary` for Syncing, `error` for Failed, hidden for None. Drive from `SyncRepository.status` flow read at `App.kt` and passed in as a param.
  - **NEW — `FoldioNavDrawer`** (232×520) and **`FoldioNavRail`** (72×354) for adaptive layouts on tablet/foldable. Defer until adaptive-layout step is scheduled (likely Wave 6); flag here so we don't lose them.
- **Consumers**: `App.kt` (BottomBar)
- **Risk**: medium for SyncDot (touches App.kt wiring); high for Drawer/Rail (deferred — out of scope this iteration)
- **Phase 3 owner**: presentation-dev (SyncDot only)

### breadcrumb (Figma node `1110:1606`)

- **Code mapping**: `core/designsystem/components/FoldioBreadcrumb.kt` + `BreadcrumbItem.kt`
- **Delta type**: `STATE_DRIFT`
- **Required edits**:
  - Existing component renders `State=Default` (collapsed inline path). Add `State=Expanded` — a popover triggered on overflow tap that lists intermediate folders. Implementation: when `path.size > 4`, collapse the middle into "…" (existing behaviour assumed but not yet implemented), and on tap of "…" show a popup-menu with the hidden folder names.
  - Currently the component renders all path items inline with horizontal scroll. The collapsed/expanded distinction is missing.
- **Consumers**: `filemanagement/presentation/browser/FileBrowserScreen.kt`
- **Risk**: medium (overflow + popover logic; one consumer)
- **Phase 3 owner**: presentation-dev

### folder-tree-drawer (Figma node `1114:1579`)

- **Code mapping**: `NEW`
- **Delta type**: `NEW`
- **Required edits**: net-new `FoldioFolderTreeDrawer` — 280×348 panel rendering an indented tree of folders with expand/collapse chevrons. Signature sketch:
  ```
  @Composable
  fun FoldioFolderTreeDrawer(
      nodes: List<FolderTreeNode>,
      onFolderClick: (String) -> Unit,
      onToggleExpand: (String) -> Unit,
      modifier: Modifier = Modifier,
  )
  data class FolderTreeNode(val id: String, val name: String, val depth: Int, val isExpanded: Boolean, val hasChildren: Boolean)
  ```
- **Consumers**: none yet (likely tablet/adaptive layout work)
- **Risk**: low
- **Phase 3 owner**: presentation-dev (deferred to adaptive iteration)

### folder-picker (Figma node `2019:13338`)

- **Code mapping**: existing `MovePickerScreen.kt` already implements Mode=Move flows; no DS-level component exists yet
- **Delta type**: `STRUCTURAL_DRIFT`
- **Required edits**: promote a thin DS wrapper `FoldioFolderPicker` only if it would be reused (Mode=Read scenarios likely belong to upload/save-to flows). For this iteration, leave `MovePickerScreen.kt` as-is and document that the new `Mode=Read` is deferred until upload/save flows arrive (Wave 4). Verify the existing Move picker matches the `Mode=Move, State=Default/Invalid` Figma frames in a Phase 4 visual diff.
- **Consumers**: `MovePickerScreen.kt`
- **Risk**: low (no DS code change this iteration)
- **Phase 3 owner**: presentation-dev (visual diff only)

### grid-card (Figma node `1120:1608`)

- **Code mapping**: `NEW`
- **Delta type**: `NEW`
- **Required edits**: net-new `FoldioGridCard` — 170×170 tile rendering `Kind=File/Folder` + `State=Default/Selected`. Signature sketch:
  ```
  @Composable
  fun FoldioGridCard(
      icon: @Composable () -> Unit,
      name: String,
      metadata: String,
      onClick: () -> Unit,
      onLongPress: () -> Unit,
      isSelected: Boolean = false,
      syncStatus: SyncStatus? = null,
      modifier: Modifier = Modifier,
  )
  ```
  - Selected fill: `primaryContainer`. Default: `surface`. 16dp radius (`cardShape`).
  - Defers to grid-view scope; Wave 2 ships list view only. Document as deferred.
- **Consumers**: none yet
- **Risk**: low
- **Phase 3 owner**: presentation-dev (deferred)

### app-bar / browse (Figma node `1123:1636`)

- **Code mapping**: inlined inside `FileBrowserScreen.kt` and `MovePickerScreen.kt` top bars
- **Delta type**: `NEW`
- **Required edits**: extract a `FoldioBrowseTopBar` Composable with four variants (`DEFAULT_GRID`, `DEFAULT_LIST`, `SELECTION`, `SEARCH`). Signature sketch:
  ```
  @Composable
  fun FoldioBrowseTopBar(
      title: String,
      variant: BrowseTopBarVariant,
      onNavBack: (() -> Unit)? = null,
      actions: @Composable RowScope.() -> Unit = {},
      modifier: Modifier = Modifier,
  )
  enum class BrowseTopBarVariant { DEFAULT_GRID, DEFAULT_LIST, SELECTION, SEARCH }
  ```
  - Variants govern the action-row layout: Selection shows count + bulk actions; Search shows the search field inline; Default shows grid/list toggle + overflow.
- **Consumers**: `filemanagement/presentation/browser/FileBrowserScreen.kt` (replaces inline top bar), `filemanagement/presentation/move/MovePickerScreen.kt` (uses Selection-like variant), `filemanagement/presentation/search/SearchScreen.kt` (Search variant), `filemanagement/presentation/recents/RecentsScreen.kt` (Default-List variant).
- **Risk**: high (4 screens migrate at once; visually loud refactor)
- **Phase 3 owner**: presentation-dev

### item-actions-sheet (Figma node `1150:2627`)

- **Code mapping**: `core/designsystem/components/FoldioBottomSheet.kt` (generic)
- **Delta type**: `NO_CHANGE` (DS layer); screen-level work to wire File vs Folder action lists
- **Required edits**: none in DS. The two Figma kinds (`File` 390×461, `Folder` 390×357) are content variants — different action lists in the same generic `FoldioBottomSheet`. Screen call sites pass the right `List<BottomSheetAction>` per item type. Optionally add a header slot helper `FoldioItemActionsSheetHeader` (item icon + name + metadata) if Phase 3 finds the same header re-implemented in 2+ call sites.
- **Consumers**: `filemanagement/presentation/browser/FileBrowserScreen.kt`
- **Risk**: low
- **Phase 3 owner**: presentation-dev (no DS work)

### rename-dialog (Figma node `1151:2608`)

- **Code mapping**: lives in `FileBrowserScreen.kt` today as a custom `FoldioDialog` invocation
- **Delta type**: `NEW`
- **Required edits**: promote to DS as `FoldioRenameDialog` since it is reused across files/folders/moves. Signature sketch:
  ```
  @Composable
  fun FoldioRenameDialog(
      currentName: String,
      onConfirm: (String) -> Unit,
      onCancel: () -> Unit,
      isSaving: Boolean = false,
      error: String? = null,
      modifier: Modifier = Modifier,
  )
  ```
  - State=Default / Error / Saving driven by `error: String?` and `isSaving: Boolean`.
  - Built on top of `FoldioDialog` + `FoldioTextField`.
- **Consumers**: `filemanagement/presentation/browser/FileBrowserScreen.kt` (existing inline implementation to replace)
- **Risk**: low (single consumer; reduces duplication)
- **Phase 3 owner**: presentation-dev

### sort-filter-sheet (Figma node `1152:2587`)

- **Code mapping**: lives inline in `FileBrowserScreen.kt` (sort sheet)
- **Delta type**: `NEW`
- **Required edits**: net-new `FoldioSortFilterSheet` — composes `sort-chips` + `sort-direction-toggle` + `filter-checkboxes` + `radio-options`. Signature sketch:
  ```
  @Composable
  fun FoldioSortFilterSheet(
      sortOptions: SortOptions,
      onApply: (SortOptions) -> Unit,
      onDismiss: () -> Unit,
      modifier: Modifier = Modifier,
  )
  ```
  - Built on `ModalBottomSheet`; reuses `FoldioBottomSheet` shape tokens.
  - Depends on the four primitive components above shipping first.
- **Consumers**: `filemanagement/presentation/browser/FileBrowserScreen.kt`
- **Risk**: medium (depends on 4 prerequisite components; one consumer)
- **Phase 3 owner**: presentation-dev

### pagination-footer (Figma node `1154:2592`)

- **Code mapping**: `NEW`
- **Delta type**: `NEW`
- **Required edits**: net-new `FoldioPaginationFooter` rendering Idle/Loading/End for Paging 3 footers. Signature sketch:
  ```
  @Composable
  fun FoldioPaginationFooter(
      state: PaginationFooterState,
      onRetry: () -> Unit = {},
      modifier: Modifier = Modifier,
  )
  enum class PaginationFooterState { IDLE, LOADING, END, ERROR }
  ```
  - `LOADING` → `CircularProgressIndicator` centred in 64dp row.
  - `END` → muted "No more items" label.
  - `ERROR` → label + retry button (extra state vs Figma — recommended for Paging 3 LoadState.Error completeness; flag as a deviation if disallowed).
- **Consumers**: `filemanagement/presentation/browser/FileBrowserScreen.kt`, `filemanagement/presentation/recents/RecentsScreen.kt`, `filemanagement/presentation/search/SearchScreen.kt`
- **Risk**: medium (3 consumers; replaces inline LoadState handling)
- **Phase 3 owner**: presentation-dev

### pull-to-refresh (Figma node `1155:2596`)

- **Code mapping**: Material 3 `PullToRefresh` (no Foldio wrapper)
- **Delta type**: `NO_CHANGE`
- **Required edits**: none. Material 3 `PullToRefreshContainer` rendering with default tokens already produces the correct dark spinner. Document the visual reference and let screens consume Material 3 directly.
- **Consumers**: anticipated `FileBrowserScreen.kt`, `RecentsScreen.kt`
- **Risk**: low
- **Phase 3 owner**: presentation-dev (no DS work)

### name-collision-dialog (Figma node `1159:3134`)

- **Code mapping**: not yet in code (upload/copy collision is upcoming Wave 4 work)
- **Delta type**: `NEW`
- **Required edits**: net-new `FoldioNameCollisionDialog`. Built on `FoldioDialog`. Signature sketch:
  ```
  @Composable
  fun FoldioNameCollisionDialog(
      existingName: String,
      onReplace: () -> Unit,
      onKeepBoth: () -> Unit,
      onCancel: () -> Unit,
      modifier: Modifier = Modifier,
  )
  ```
- **Consumers**: none yet (Wave 4)
- **Risk**: low (deferred until Wave 4)
- **Phase 3 owner**: presentation-dev (deferred)

### skeleton (Figma node `1165:3766`)

- **Code mapping**: `NEW`
- **Delta type**: `NEW`
- **Required edits**: net-new `FoldioSkeletonRow` and `FoldioSkeletonTile`. Signature sketches:
  ```
  @Composable
  fun FoldioSkeletonRow(modifier: Modifier = Modifier)   // 390×72
  @Composable
  fun FoldioSkeletonTile(modifier: Modifier = Modifier)  // 170×170
  ```
  - Use a shimmer brush — implement via `Brush.linearGradient` on `surfaceVariant` + `onSurfaceVariant @ 0.1f`, animated with `rememberInfiniteTransition`.
  - Counters Paging 3 first-frame `LoadState.Loading` issue documented in `feedback_paging3_screenshot_limitation.md`.
- **Consumers**: `filemanagement/presentation/browser/FileBrowserScreen.kt`, `filemanagement/presentation/recents/RecentsScreen.kt`, `filemanagement/presentation/search/SearchScreen.kt`
- **Risk**: medium (3 consumers; replaces M3 default loading indicator)
- **Phase 3 owner**: presentation-dev

### scope-chips (Figma node `1204:6736`)

- **Code mapping**: `NEW`
- **Delta type**: `NEW`
- **Required edits**: net-new `FoldioScopeChips` for search-scope toggle (`Current` vs `Everywhere`). Signature sketch:
  ```
  @Composable
  fun FoldioScopeChips(
      scope: SearchScope,
      onScopeChange: (SearchScope) -> Unit,
      modifier: Modifier = Modifier,
  )
  enum class SearchScope { CURRENT, EVERYWHERE }
  ```
- **Consumers**: `filemanagement/presentation/search/SearchScreen.kt`
- **Risk**: low
- **Phase 3 owner**: presentation-dev

### search-list-item (Figma node `1205:6798`)

- **Code mapping**: composes existing `FileItemRow`
- **Delta type**: `NEW`
- **Required edits**: net-new `FoldioSearchListItem` — wraps `FileItemRow` and adds a search-result subtitle slot (e.g. parent folder breadcrumb beneath the file name). Signature sketch:
  ```
  @Composable
  fun FoldioSearchListItem(
      icon: @Composable () -> Unit,
      name: String,
      parentPath: String,
      onClick: () -> Unit,
      onOverflowClick: () -> Unit,
      modifier: Modifier = Modifier,
      syncStatus: SyncStatus? = null,
  )
  ```
- **Consumers**: `filemanagement/presentation/search/SearchScreen.kt`
- **Risk**: low
- **Phase 3 owner**: presentation-dev

### recent-searches (Figma node `1206:6756`)

- **Code mapping**: `NEW`
- **Delta type**: `NEW`
- **Required edits**: net-new `FoldioRecentSearchesList` rendering header + rows with Default/Pressed states. Signature sketch:
  ```
  @Composable
  fun FoldioRecentSearchesList(
      queries: List<String>,
      onQueryClick: (String) -> Unit,
      onClearAll: () -> Unit,
      modifier: Modifier = Modifier,
  )
  ```
- **Consumers**: `filemanagement/presentation/search/SearchScreen.kt`
- **Risk**: low
- **Phase 3 owner**: presentation-dev

### list-section-header (Figma node `1279:7378`)

- **Code mapping**: `NEW`
- **Delta type**: `NEW`
- **Required edits**: net-new `FoldioListSectionHeader`. 390×40 row with uppercase label. Signature sketch:
  ```
  @Composable
  fun FoldioListSectionHeader(
      label: String,
      modifier: Modifier = Modifier,
      trailing: @Composable (() -> Unit)? = null,
  )
  ```
  - Style: Inter Medium 12sp, `onSurfaceVariant`, 16dp horizontal padding.
- **Consumers**: anticipated `RecentsScreen.kt` (Today / This Week sections), `SearchScreen.kt`
- **Risk**: low
- **Phase 3 owner**: presentation-dev

### connection-pin (Figma node `1353:8081`)

- **Code mapping**: `NEW`
- **Delta type**: `NEW`
- **Required edits**: net-new `FoldioConnectionPin` — 20dp dot indicating connectivity (`Hidden`, `Reconnecting`, `Offline`). Signature sketch:
  ```
  @Composable
  fun FoldioConnectionPin(
      state: ConnectionPinState,
      modifier: Modifier = Modifier,
  )
  enum class ConnectionPinState { HIDDEN, RECONNECTING, OFFLINE }
  ```
  - HIDDEN → render nothing.
  - RECONNECTING → animated `extended.warning` dot (pulse).
  - OFFLINE → static `extended.offline` dot.
- **Consumers**: anticipated top-bar overlay (visual prominence in app-bar/browse SyncDot)
- **Risk**: low
- **Phase 3 owner**: presentation-dev

### ongoing-operations-pill (Figma node `1357:8177`)

- **Code mapping**: `core/designsystem/components/FoldioSyncStatusPill.kt`
- **Delta type**: `STATE_DRIFT`
- **Required edits**:
  - Existing pill renders CONNECTING / SYNCED / PAUSED for the global SyncRepository status. Figma defines two states for the *operations* pill: `Active` (uploads/downloads in progress) and `HasFailures` (one or more failed).
  - These are conceptually different surfaces — one is the SSE/sync connection; the other tracks per-operation queues. **Recommendation**: do NOT modify `FoldioSyncStatusPill`. Add a new sibling `FoldioOperationsPill` for the `Active`/`HasFailures` states. Signature sketch:
    ```
    @Composable
    fun FoldioOperationsPill(
        state: OperationsPillState,
        activeCount: Int,
        onClick: () -> Unit,
        modifier: Modifier = Modifier,
    )
    enum class OperationsPillState { ACTIVE, HAS_FAILURES }
    ```
  - Wire only when Wave 4 (uploads) ships an operations queue — defer the consumer wiring; ship the DS component now so Wave 4 doesn't churn DS.
- **Consumers**: none yet
- **Risk**: low (no current consumer)
- **Phase 3 owner**: presentation-dev

### file-list-item · v2 (Figma node `1375:8169`)

- **Code mapping**: `core/designsystem/components/FileItemRow.kt`
- **Delta type**: `STATE_DRIFT`
- **Required edits**:
  - **Sync states** — the 12-value file enum + 7-value folder enum land via the `sync-badge` work above. `FileItemRow` simply forwards `syncStatus: SyncStatus?` to `SyncStatusIndicator`, which gets the new states.
  - **Selection-mode display**. Figma defines two selection axes: `Selection=Off` (no selection mode active), `Selection=On / Unchecked` (mode active, item not picked), `Selection=On` (mode active, item picked). Today's `isSelected: Boolean` collapses the first two. Add `selectionMode: Boolean = false` so the row can render a leading checkbox in `Off`/`On` style. New rendering:
    - `selectionMode=false, isSelected=anything` → no checkbox, current behaviour.
    - `selectionMode=true, isSelected=false` → leading 24dp empty checkbox + neutral row bg.
    - `selectionMode=true, isSelected=true` → leading 24dp checked checkbox + `primaryContainer` row bg.
  - **ContextMenu state**. Figma defines `ContextMenu=On` as a row that visually indicates a long-press context menu is open (typically a slight tint or a pressed-state bg). Today the row passes `onLongPress` to trigger a sheet but does not visually mark itself. Add `isContextMenuOpen: Boolean = false` and apply `surfaceVariant` bg when true.
  - **Drag visual states** — `none`, `pickup`, `drop-valid`, `drop-invalid`. Defer drag-and-drop until the drag system is scoped (later wave). Document as a structural gap in the deviations register; do not implement in this iteration.
  - **Stale state** — the 12-state enum already includes states like `UNAVAILABLE` which cover the cache-stale case. No additional row treatment beyond the badge.
- **Consumers**: `filemanagement/presentation/browser/FileBrowserScreen.kt`, `filemanagement/presentation/recents/RecentsScreen.kt`, `filemanagement/presentation/search/SearchScreen.kt`, `filemanagement/presentation/move/MovePickerScreen.kt`
- **Risk**: high (most-used DS row; selection-mode + context-menu params are used across 4 screens; sync enum expansion is binary-incompatible if any `when` block omits `else`)
- **Phase 3 owner**: presentation-dev (with shared-dev cross-check on `SyncStatus` mappers)

### version-cell (Figma node `1535:8723`)

- **Code mapping**: `NEW`
- **Delta type**: `NEW`
- **Required edits**: net-new `FoldioVersionCell` — 140×94 cell for horizontal version pickers. `State=Default/Selected`. Defer until Wave 5 (versioning). Signature sketch:
  ```
  @Composable
  fun FoldioVersionCell(
      label: String,
      timestamp: String,
      isSelected: Boolean,
      onClick: () -> Unit,
      modifier: Modifier = Modifier,
  )
  ```
- **Consumers**: none yet (Wave 5)
- **Risk**: low (deferred)
- **Phase 3 owner**: presentation-dev (deferred)

### progress-bar (Figma node `1546:8774`)

- **Code mapping**: Material 3 `LinearProgressIndicator` (used inline in `StorageIndicator.kt`)
- **Delta type**: `NEW`
- **Required edits**: net-new `FoldioProgressBar` thin wrapper accepting `kind = DEFAULT|CRITICAL`. Signature sketch:
  ```
  @Composable
  fun FoldioProgressBar(
      progress: Float,
      kind: ProgressBarKind = ProgressBarKind.DEFAULT,
      modifier: Modifier = Modifier,
  )
  enum class ProgressBarKind { DEFAULT, CRITICAL }
  ```
  - DEFAULT → `primary` indicator. CRITICAL → `error` indicator.
  - 200×6 default size; modifier override allowed.
- **Consumers**: none yet (will replace inline `LinearProgressIndicator` in `StorageIndicator.kt` once shipped)
- **Risk**: low
- **Phase 3 owner**: presentation-dev

### push-notification (Figma node `1556:8825`)

- **Code mapping**: not a Compose component — platform notification spec
- **Delta type**: `NO_CHANGE`
- **Required edits**: none for Compose. Use as a reference spec when implementing Android `NotificationCompat.Builder` / iOS `UNNotificationContent` formatting (Wave 4 uploads, Wave 5 conflicts).
- **Consumers**: n/a (platform layers — `androidMain` / `iosMain` notification modules)
- **Risk**: n/a
- **Phase 3 owner**: android-dev / ios-dev (out of this iteration's DS scope)

### encryption-status (Figma node `1625:9988`)

- **Code mapping**: `NEW`
- **Delta type**: `NEW`
- **Required edits**: net-new `FoldioEncryptionStatusCard` for Settings (Wave 6). 358 wide. Signature sketch:
  ```
  @Composable
  fun FoldioEncryptionStatusCard(
      state: EncryptionStatusState,
      onAction: () -> Unit,
      modifier: Modifier = Modifier,
  )
  enum class EncryptionStatusState { OK, NEEDS_REENCRYPTION, REENCRYPTING }
  ```
- **Consumers**: none yet (Wave 6)
- **Risk**: low (deferred)
- **Phase 3 owner**: presentation-dev (deferred)

### version-row (Figma node `1819:11221`)

- **Code mapping**: `NEW`
- **Delta type**: `NEW`
- **Required edits**: net-new `FoldioVersionRow` — 358×72 row for the version-history list. States: Default / Current / Pinned / Conflict. Defer until Wave 5.
- **Consumers**: none yet (Wave 5)
- **Risk**: low (deferred)
- **Phase 3 owner**: presentation-dev (deferred)

### version-actions-sheet (Figma node `1819:11261`)

- **Code mapping**: `NEW`
- **Delta type**: `NEW`
- **Required edits**: net-new `FoldioVersionActionsSheet` built on `FoldioBottomSheet`. Defer until Wave 5.
- **Consumers**: none yet (Wave 5)
- **Risk**: low (deferred)
- **Phase 3 owner**: presentation-dev (deferred)

### sort-filter-summary (Figma node `1988:13021`)

- **Code mapping**: `NEW`
- **Delta type**: `NEW`
- **Required edits**: net-new `FoldioSortFilterSummary` — 178×36 pill that summarises the active sort/filter and opens `FoldioSortFilterSheet` on tap. Signature sketch:
  ```
  @Composable
  fun FoldioSortFilterSummary(
      label: String,
      onClick: () -> Unit,
      modifier: Modifier = Modifier,
  )
  ```
- **Consumers**: `filemanagement/presentation/browser/FileBrowserScreen.kt`
- **Risk**: low
- **Phase 3 owner**: presentation-dev

## Token map (semantic-color additions / changes)

No new semantic tokens are required. All Figma observed tokens map to existing `MaterialTheme.colorScheme.*` and `ColorScheme.extended.*` slots:

| Figma observed | Existing token | Notes |
|---|---|---|
| `#4F8EF7` (primary brand) | `colorScheme.primary` | already correct |
| `#1A1A1F` (surface dark) | `colorScheme.surface` (`SurfaceDark`) | already correct |
| `#222228` (surface variant) | `colorScheme.surfaceVariant` (`SurfaceVariantDark`) | already correct |
| `#2A2A32` (outline) | `colorScheme.outline` (`OutlineDark`) | already correct |
| `#F2F2F7` (on-surface) | `colorScheme.onSurface` (`OnSurfaceDark`) | already correct |
| `#8E8E9A` (on-surface-variant) | `colorScheme.onSurfaceVariant` (`OnSurfaceVariantDark`) | already correct |
| `#23C55E` (success) | `extended.success` | already correct |
| `#F5A623` (warning) | `extended.warning` | already correct (note: Figma `inline-card` Kind=Warning resolves through Material symbol fill — verify hex during Phase 4) |
| `#F24D4D` (error) | `colorScheme.error` | already correct |
| `#6B7280` (offline) | `extended.offline` | already correct |

The only token-level edit is **`button.secondary` border color** (TOKEN_DRIFT in the `button` entry) — change from `outline` to `primary` and bump width 1dp → 1.5dp. This is binding correction, not a new token.

## Net-new component build order (rollout plan)

Risk-ordered. Highest-risk + highest-fanout first; cosmetic / deferred last.

1. **`button` (4 kinds × Default/XS, Loading on all, ghost kind)** — 8 call sites; secondary border color change is highly visible. Land first to absorb the visual recalibration in one PR.
2. **`file-list-item · v2` (selection-mode + context-menu params, sync enum expansion)** — 4 screen consumers; binary-compat risk on enum expansion. Land second so screens migrate to the new params right after buttons.
3. **`sync-badge` (12-state enum + indicator)** — coupled to `FileItemRow`. Ship with #2.
4. **`app-bar / browse` (4 variants)** — 4-screen migration; visual-loud refactor.
5. **`dialog` (kind + layout enums, icon plate)** — 1 external consumer; signature change with deprecated alias.
6. **`inline-card` (3 kinds)** — rename + alias; 2 known consumers + 1 anticipated.
7. **`snackbar` (6 kinds)** — 6 SnackbarHost call sites; visual-only.
8. **`pagination-footer`** — 3 consumers; replaces inline LoadState handling.
9. **`skeleton`** — 3 consumers; cosmetic upgrade.
10. **`fab` (ExpandableFab variant)** — 2 consumers; new sibling, additive.
11. **`breadcrumb` (Expanded popover)** — 1 consumer.
12. **`storage-indicator` (Critical + Offline + Compact)** — additive params, no current consumers.
13. **`nav` SyncDot overlay on BottomBar** — 1 consumer (`App.kt`).
14. **`input-field` (Disabled state)** — additive `enabled` param, 5 consumers.
15. **`rename-dialog` (DS promotion)** — 1 consumer.
16. **`sort-filter-summary` + `sort-chips` + `sort-direction-toggle` + `filter-checkboxes` + `radio-options` + `sort-filter-sheet`** — feature-bundle for `FileBrowserScreen` sort UI. Build the primitives, then the sheet.
17. **`scope-chips` + `search-list-item` + `recent-searches` + `list-section-header`** — search feature bundle.
18. **`toggle` (binary switch)** — net-new for Settings; no consumers yet.
19. **`app-bar / brand`** — net-new for future Home dashboard.
20. **`progress-bar` (DS wrapper)** — net-new; no consumers yet.
21. **`folder-tree-drawer`** — adaptive layout; deferred.
22. **`grid-card`** — grid view; deferred.
23. **`name-collision-dialog`** — Wave 4; deferred.
24. **`connection-pin`** — net-new; no consumers yet.
25. **`ongoing-operations-pill` (`FoldioOperationsPill` sibling)** — Wave 4; ship DS, defer wiring.
26. **`encryption-status`** — Wave 6; deferred.
27. **`version-cell`, `version-row`, `version-actions-sheet`** — Wave 5; deferred.

## Test impact

- **Existing screenshot tests likely affected**:
  - Auth flow (Login, Register, Forgot/Reset Password) — secondary button border color change + dialog kind change ripple through every login/forgot-password screenshot. Re-record under the new `feature/ds-migration-2026-05-07-rework` branch.
  - `FileBrowserScreen` recents/search/move screenshot tests — `FileItemRow` selection-mode default behaviour change; verify with `selectionMode = false` defaulted callers behave identically (no change expected for `Selection=Off`).
- **New screenshot tests recommended** (one `@PreviewTest` per net-new component):
  - `FoldioGhostButton` (Default + Loading + Disabled, Default + XS sizes) — 6 previews.
  - `FoldioInlineCard` (3 kinds) — 3 previews.
  - `FoldioSwitch` (on/off) — 2 previews.
  - `FoldioSnackbar` (6 kinds) — 6 previews.
  - `FoldioDialog` (3 kinds × 2 layouts) — 6 previews.
  - `FoldioStorageCard` (2 layouts × 3 sync states) — 6 previews.
  - `FoldioBrowseTopBar` (4 variants) — 4 previews.
  - `FoldioRenameDialog` (Default / Error / Saving) — 3 previews.
  - `FoldioPaginationFooter` (Idle / Loading / End / Error) — 4 previews.
  - `FoldioSkeletonRow` + `FoldioSkeletonTile` — 2 previews (static frame; shimmer animation off).
  - `FoldioOperationsPill` (Active / HasFailures) — 2 previews.
  - `FoldioListSectionHeader` — 1 preview.
  - `FoldioScopeChips`, `FoldioSearchListItem`, `FoldioRecentSearchesList` — 1 preview each.
  - `FoldioSortFilterSummary` — 1 preview.
- **Hard rule 11**: existing passing tests must stay green. Where Phase 3 changes ripple visually (auth secondary button border, FileItemRow selection-mode default), document deltas in the screenshot-test re-record commit and confirm the changes are explicitly intended. Any net-new screenshot test counts as "new", not as a regression of an existing one.

## Open questions (escalate to user before Phase 3)

1. **`FileTypeIcon` Audio mapping** — the inventory lists 9 file types including Audio; the current `rememberFileTypeStyle` falls through to the generic branch for audio extensions (mp3, wav, m4a, flac). Phase 4 visual diff will reveal whether the Figma `file-icon / FileType=Audio` frame uses a distinct icon+color we need to add. If yes, escalate before Phase 3 lands an opinion.
2. **`FoldioWarningButton`** — Figma `dialog / Kind=Warning` uses a primary-coloured confirm button or a yellow/orange-tinted one? The dialog inventory entry doesn't pin it down. Clarify before Phase 3 implements `FoldioDialog` Warning kind, otherwise default to `FoldioPrimaryButton` (low-effort path).
3. **`pagination-footer` ERROR state** — Figma defines Idle/Loading/End. Paging 3 has a fourth `LoadState.Error` reality. Adding an `ERROR` enum value to a DS component without a Figma frame is a deviation. Do we (a) ship the ERROR rendering as a Compose-side pragmatic addition (recommended; loud red retry footer), (b) suppress LoadState.Error at the screen level (loses error visibility), or (c) defer and use the existing `FoldioErrorState` full-screen for paged errors (jarring)? Default = (a). Confirm before Phase 3.
4. **`SyncStatus` enum collision** — DS-level `SyncStatus` (per-item, 3 → 12 values) vs `sync/domain/SyncStatus` (engine-wide, 5 values). Naming is identical and import sites can collide. Recommendation: rename DS-level enum to `ItemSyncStatus` to disambiguate. Confirm before Phase 3 because it ripples through `FileItemRow.kt` and every screen reading items.
