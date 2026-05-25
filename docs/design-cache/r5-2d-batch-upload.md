# R5.2d — Multi-file selection + batch upload — Design Cache

**Date:** 2026-05-21
**Figma file key:** `p3GmbWG5ZFgHFM4BzXHzCw`
**Spec:** `docs/acceptance/r5-2d-multi-file-batch.md` (55 ACs + 3 ambiguities)
**Pipeline phase:** Phase 2 DESIGN for R5.2d (multi-file picker + batch upload UI)
**Branch:** `feature/r5-2d-multi-file-batch`
**Screenshot directory:** `docs/design-cache/r5-2d-assets/` — see Provenance table; PNG bytes must be downloaded with curl (designer has no shell)

## Cache Status: FRESH (2026-05-21 fetch) — REDUCED CONFIDENCE for sheet
> Figma does **not** ship a `BatchUploadProgressSheet` mock. The sheet specified in AC-R5-2d-030 through AC-R5-2d-036 is **invented** from existing DS atoms (`FoldioBottomSheet` container + `FileTypeIcon` + `FoldioProgressBar` + `FoldioSnackbarKind`-style status chips). Figma follow-up filed in §5 "Pending design dependency". Implementation should NOT block on Figma drawing this — atom composition is unambiguous from the existing DS.

---

## Mode + DS notices (read first)

- **Dark-only this iteration** (`feedback_dark_only_this_iteration`). Tokens are bound through `MaterialTheme.colorScheme.*`; light scheme follows when re-enabled.
- **DS section `813:158` is source of truth.** All required atoms exist; only `BatchUploadProgressSheet` is a new composite atom (no new primitives).
- **R5.2d builds on R5.2a + R5.2c.** R5.2a (foreground happy-path + terminal snackbar) and R5.2c (background Worker + persistent cipher store) are merged. R5.2d adds **multi-file selection** + **persistent multi-row sheet** while preserving the single-file snackbar fallback.
- **Figma's in-flight upload language is inline per-row.** Figma frame `1167:4275` (`Phone · 32 · Flow · Upload starting`) shows upload activity as a per-row `sync-badge` (Uploading/UploadQueued) inside `file-list-item · v2`, NOT as a modal sheet. Our `BatchUploadProgressSheet` is an additive surface layered on top of this — they are not mutually exclusive. See §4.

---

## TL;DR for presentation-dev

| Concern | Verdict |
|---|---|
| FAB UX entry (AC-R5-2d-041) | **LOCKED: Single-tap FAB always opens the multi-file picker.** No long-press chips. See §1 "FAB Decision". `FoldioFab` reused unchanged. |
| FAB atom | **Reuse** `FoldioFab` at `core/designsystem/components/FoldioFab.kt`. Icon stays `Icons.Default.Add` (Figma source-of-truth `813:228`). Hidden when `state.isSelectionMode == true` (R5.2a guard preserved per AC-R5-2d-042). |
| Multi-file picker launcher | New common `expect` composable `rememberMultiFilePickerLauncher` per AC-R5-2d-005. No DS surface — it's a launcher only. |
| `BatchUploadProgressSheet` container | **Compose using `ModalBottomSheet` (Material 3) with DS tokens.** `FoldioBottomSheet` exists at `core/designsystem/components/FoldioBottomSheet.kt` but is **action-list shaped** (icon+label rows). `BatchUploadProgressSheet` needs a custom body (header + scrollable row list with per-row progress + actions). Use `ModalBottomSheet` directly with `containerColor = MaterialTheme.colorScheme.surfaceVariant`, `shape = FoldioTheme.shapes.contextMenuShape` to match `FoldioBottomSheet`. See §2. |
| Per-row sheet element | New composite atom `BatchUploadRow` (file private to `BatchUploadProgressSheet.kt`): reuses `FileTypeIcon` (48dp), name+status text column, `FoldioProgressBarFullWidth`, trailing per-row action button (`Retry` or `Cancel`). |
| Per-row status chip | Inline icon + colored text. Uses `extended.success` (Done), `MaterialTheme.colorScheme.error` (Failed), `MaterialTheme.colorScheme.primary` (Uploading), `MaterialTheme.colorScheme.onSurfaceVariant` (Queued). Glyphs: `check_circle` / `error` / no glyph (progress shown by bar) / `schedule`. |
| Sheet header | `Text` with `MaterialTheme.typography.titleMedium` ("Uploading"), aggregate line `MaterialTheme.typography.bodyMedium` color `onSurfaceVariant`, trailing `FoldioGhostButton` "Cancel All" + `FoldioGhostButton` "Dismiss". |
| Single-file path (batch == 1) | **Unchanged from R5.2a.** Per AC-R5-2d-045, batch size 1 still emits `UploadStarted` → terminal snackbar. Sheet `isVisible` stays `false`. |
| Inline per-row badges (`Uploading`/`UploadQueued`) on `FileItemRow` | **Already shipped** (`FileItemRow.kt` carries `ItemSyncStatus.Uploading`/`UploadQueued`). The sheet and the row badges co-exist: the sheet is the foreground surface; rows show the same activity state in the browser when sheet is dismissed. No code change needed in `FileItemRow`. |
| Hide-when-offline (FAB) | Already implemented (`FileBrowserScreen.kt:276` `enabled = !state.isOffline`). R5.2d inherits. |
| Sheet header behavior when offline | Per OFF-001, sheet shows all rows as `Queued`. No special "offline" state in the sheet — connectivity badge belongs to `FoldioConnectionPin` in the app bar, not the sheet. |

---

## Design Proof (Screenshots — Provenance)

Per `feedback_no_shell_curl_blocker`: designer agent cannot land PNG bytes on disk. Asset URLs are short-lived (~7 days). To materialize:

```bash
mkdir -p docs/design-cache/r5-2d-assets
curl -o docs/design-cache/r5-2d-assets/fab-master-3-states.png        "https://www.figma.com/api/mcp/asset/644b31ed-ae27-4a31-b88c-0fe89cd93a08"
curl -o docs/design-cache/r5-2d-assets/fab-expanded-mvp.png           "https://www.figma.com/api/mcp/asset/ef1c84a8-a391-41bc-b4f7-a4cd3f2663a8"
curl -o docs/design-cache/r5-2d-assets/upload-starting-inline-rows.png "https://www.figma.com/api/mcp/asset/33799fd0-9f7c-446c-bf33-962a62db5c88"
curl -o docs/design-cache/r5-2d-assets/download-in-flight-queue.png    "https://www.figma.com/api/mcp/asset/72af6fc6-2694-432b-af6b-a7b5b73797b1"
```

### Provenance table

| Asset | Local path (after curl) | Figma node | Relevance | Asset URL (expires ~2026-05-28) |
|---|---|---|---|---|
| FAB component set (3 states: Collapsed / Expanded / ExpandedMvp) | `r5-2d-assets/fab-master-3-states.png` | `813:265` (`fab`) | FAB UX decision — see §1 | https://www.figma.com/api/mcp/asset/644b31ed-ae27-4a31-b88c-0fe89cd93a08 |
| FAB ExpandedMvp variant (rejected pattern, kept for reference) | `r5-2d-assets/fab-expanded-mvp.png` | `2092:13392` (`State=ExpandedMvp`) | Rejected — see §1 "FAB Decision" rationale | https://www.figma.com/api/mcp/asset/ef1c84a8-a391-41bc-b4f7-a4cd3f2663a8 |
| Upload activity — inline per-row badge (`Uploading` activity state on file-list-item) | `r5-2d-assets/upload-starting-inline-rows.png` | `1167:4275` (`Phone · 32 · Flow · Upload starting`) | Shows Figma's NATIVE upload-progress language: per-row sync badge, NOT a sheet. Sheet design borrows row layout from this. | https://www.figma.com/api/mcp/asset/33799fd0-9f7c-446c-bf33-962a62db5c88 |
| Download in-flight — queued + in-progress rows (parallel pattern for uploads) | `r5-2d-assets/download-in-flight-queue.png` | `1180:5665` (`Phone · 48 · Download · In flight (queued + in-progress)`) | Reference: shows multi-row queue pattern Figma uses for transfers. Our sheet header copy ("N of M uploaded · K in progress") matches this in-row language. | https://www.figma.com/api/mcp/asset/72af6fc6-2694-432b-af6b-a7b5b73797b1 |

> **No Figma frame exists for `BatchUploadProgressSheet`.** The 4 sheet states required by AC-R5-2d-037/038/039/040 (queued / mid-progress / mixed-with-failure / all-done) are **invented in code from existing DS atoms** per §2 below. Designer follow-up filed in `docs/design-cache/r5-2d-pending-tasks.md`.

---

## 1. FAB Decision (locks AC-R5-2d-041)

### Decision: **single-tap FAB → multi-file picker, always**

Single tap opens `rememberMultiFilePickerLauncher`. Selecting one file is a degenerate batch of size 1 and routes to the R5.2a snackbar path (per AC-R5-2d-045). Selecting 2+ files routes to `BatchUploadProgressSheet` (per AC-R5-2d-027).

### Rationale

| Factor | Single-tap multi-file (CHOSEN) | Long-press → ExpandedMvp chips (REJECTED) |
|---|---|---|
| Discoverability | Discoverable — tap is the universal FAB affordance. Multi-pick is the OS picker default once `OpenMultipleDocuments` is wired (user can long-press OS items inside the picker). | Long-press as a hidden gesture is poor a11y. The Foldio Bottom Nav also reserves long-press for selection mode on items — overloading the FAB compounds gesture conflict. |
| Spec match | AC-R5-2d-045 already specifies "batch size == 1 still uses snackbar" — the single-tap flow naturally degenerates to single-file. No branching code. | Would require the FAB to also be hit-tested twice (single-tap = one-file picker, long-press = chips menu). Adds Compose `combinedClickable` complexity and gesture races with selection mode. |
| Figma support | `State=Collapsed` (default) — exact match. | `State=ExpandedMvp` (`2092:13392`) chips list **"New folder"** + **"Upload file"** — neither chip says "Upload multiple". The Expanded chips are designed for *action-class* selection (folder vs file), not *cardinality* selection. Using them for multi-vs-single would mislabel them. |
| Existing pattern | R5.2a already wires `OnFabClick → openSingleFilePicker`. R5.2d only swaps the launcher to `rememberMultiFilePickerLauncher`. One-line change. | Requires `FoldioExpandableFab` integration in `FileBrowserScreen` (currently unused — only `FoldioFab` is wired). Larger PR. |
| New-folder affordance | Already exists in the top app bar's `more_horiz` overflow per `files-browsing.md`. No regression. | If we used ExpandedMvp, we'd duplicate "New folder" between overflow and FAB chips — confusing. |
| Reliability | Single code path. | Two code paths: chip dispatch + single-tap legacy. Doubles the surface to test. |

### What this means for code

```kotlin
// In FileBrowserScreen.kt floatingActionButton slot — REPLACE the R5.2a snippet:
if (!state.isSelectionMode) {
    val multiPicker = rememberMultiFilePickerLauncher { result ->
        onAction(FileBrowserAction.OnMultiPickerResult(result))
    }
    FoldioFab(
        onClick = { multiPicker.launch() },
        enabled = !state.isOffline,
        icon = {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = stringResource(Res.string.cd_upload_fab),
                tint = if (!state.isOffline) MaterialTheme.colorScheme.onPrimary
                       else MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.6f),
            )
        },
    )
}
```

The R5.2a content description (`cd_upload_fab` = "Upload file") is retained — it correctly describes single OR multi upload intent.

### What does NOT change

- `FoldioFab` itself: untouched. No new icon, no new state.
- `FoldioExpandableFab`: continues to exist for future Wave 4 work (action-class chips). Not wired here.
- R5.2a single-file picker (`rememberFilePickerLauncher`): untouched per AC-R5-2d-006. Available for tests and future single-file-only screens.
- Selection-mode guard (`!state.isSelectionMode`): preserved per AC-R5-2d-042.

---

## 2. `BatchUploadProgressSheet` — invented atom

Figma does not draw this. The atom is composed from existing DS primitives and the row pattern from `1167:4275`. **Implementation pattern follows `FoldioVersionActionsSheet` and `FoldioSortFilterSheet`** — both are bespoke `ModalBottomSheet`-based composites that live in `core/designsystem/components/` alongside `FoldioBottomSheet`.

### Container

```kotlin
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatchUploadProgressSheet(
    state: BatchUploadState,
    onRetry: (uploadId: String) -> Unit,
    onCancelRow: (uploadId: String) -> Unit,
    onCancelAll: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
) {
    if (!state.isVisible) return
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = FoldioTheme.shapes.contextMenuShape,            // matches FoldioBottomSheet
        containerColor = MaterialTheme.colorScheme.surfaceVariant, // #222228 dark, matches FoldioBottomSheet
        modifier = modifier,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            BatchUploadSheetHeader(state, onCancelAll, onDismiss)
            FoldioDivider()
            BatchUploadRowList(
                rows = state.uploads,
                onRetry = onRetry,
                onCancelRow = onCancelRow,
            )
            VerticalSpacer(height = 16.dp) // bottom nav-bar inset handled by ModalBottomSheet windowInsets default
        }
    }
}
```

### Header (per AC-R5-2d-031, AC-R5-2d-032, AC-R5-2d-035)

```
┌────────────────────────────────────────────────────────┐
│ Uploading                                              │   ← titleMedium, onSurface
│ 1 of 3 uploaded · 1 in progress                        │   ← bodyMedium, onSurfaceVariant
│                                                        │
│  [Cancel All]                            [Dismiss]     │   ← Ghost buttons, 36dp height
└────────────────────────────────────────────────────────┘
```

| Element | Value |
|---|---|
| Header padding | `padding(horizontal = 16.dp, vertical = 12.dp)` |
| Title (`Text`) | "Uploading" — `stringResource(Res.string.batch_upload_sheet_title)` — `MaterialTheme.typography.titleMedium`, `color = MaterialTheme.colorScheme.onSurface` |
| Aggregate line (`Text`) | `stringResource(Res.string.batch_upload_aggregate_template, doneCount, totalCount, inProgressCount)` — pattern: "%1$d of %2$d uploaded · %3$d in progress" — `MaterialTheme.typography.bodyMedium`, `color = MaterialTheme.colorScheme.onSurfaceVariant` |
| Aggregate spacer | `VerticalSpacer(height = 12.dp)` |
| Button row | `Row(horizontalArrangement = Arrangement.SpaceBetween)` — `FoldioGhostButton` "Cancel All" (left, `isDestructive = true` → error tint) + `FoldioGhostButton` "Dismiss" (right) |
| Cancel All visibility | `if (state.inProgressCount + state.uploads.count { it.status is Queued } > 0) { CancelAllButton(...) }` per AC-R5-2d-032 |
| Dismiss | Always visible |

### Row layout (per AC-R5-2d-033, AC-R5-2d-034) — `BatchUploadRow`

```
┌──────────────────────────────────────────────────────────────┐
│ [icon 40dp]  banner_final.png                  [Cancel/Retry]│
│              ▓▓▓▓▓▓▓▓░░░░░░░░░░░░░░░░░░░░░░░░░  42% · 1.4MB │
└──────────────────────────────────────────────────────────────┘
```

| Element | Value | Token / source |
|---|---|---|
| Row height (min) | 72 dp | Matches `file-list-item · v2` (`heightIn(min = 72.dp)`) |
| Row padding | `padding(horizontal = 16.dp, vertical = 8.dp)` | Matches list-item padding |
| Leading icon | `FileTypeIcon` at 40 dp | Reuse `core/designsystem/components/FileTypeIcon.kt` — `FileTypeIcon(kind = FoldioFileKind.fromMime(row.mimeType), size = 40.dp)`. **NB:** Figma row uses 48 dp; we down-size to 40 dp inside the sheet to leave space for the trailing button without truncating the name on small screens. **MINOR DEVIATION** — flag in Phase 6 audit. |
| Icon→text gap | 12 dp | `HorizontalSpacer(width = 12.dp)` |
| Name text | `row.displayName` — `bodyMedium`, `color = MaterialTheme.colorScheme.onSurface`, `maxLines = 1`, `overflow = TextOverflow.Ellipsis` | Matches list-item v2 |
| Progress bar | `FoldioProgressBarFullWidth(progress = row.progressFraction, kind = if (row.status is Failed) CRITICAL else DEFAULT)` — only rendered when status is `Uploading` or `Failed` (Failed shows the bar at last-known progress, in critical/error color) | Reuse `FoldioProgressBar.kt` |
| Status sub-line | `"<status text> · <bytes if uploading>"` — `bodySmall`, `color = MaterialTheme.colorScheme.onSurfaceVariant` | Same density as Figma row's metadata line |
| Trailing action area | `Box(modifier = Modifier.widthIn(min = 64.dp))` | Reserves space; renders one of: |
| → Cancel (Queued/Uploading) | `FoldioGhostButton(text = stringResource(Res.string.action_cancel), onClick = { onCancelRow(row.uploadId) })` | Existing DS ghost button. **AC-R5-2d-034** — Cancel only for Queued/Uploading |
| → Retry (Failed) | `FoldioGhostButton(text = stringResource(Res.string.action_retry), onClick = { onRetry(row.uploadId) })` — primary tint | **AC-R5-2d-034** — Retry only for Failed |
| → Nothing (Done) | `Spacer` to preserve column alignment | **AC-R5-2d-034** — no action for Done |

### Row list

```kotlin
LazyColumn(
    modifier = Modifier
        .fillMaxWidth()
        .heightIn(max = 0.6f * configuration.screenHeight), // sheet max ~60% screen height
    contentPadding = PaddingValues(vertical = 8.dp),
) {
    items(items = rows, key = { it.uploadId }) { row ->
        BatchUploadRow(
            row = row,
            onRetry = onRetry,
            onCancelRow = onCancelRow,
        )
        if (row != rows.last()) FoldioDivider() // subtle 1dp divider matches FoldioBottomSheet action list
    }
}
```

`LazyColumn` (not `Column`) is required because PERF-002 mandates jank-free 50-row scroll.

### Per-row status icon + color mapping

| Status | Status text | Status icon (leading the status line) | Tint |
|---|---|---|---|
| `Queued` | "Waiting…" | `Icons.Default.Schedule` (clock) | `MaterialTheme.colorScheme.onSurfaceVariant` |
| `Uploading` | "{percent}% · {transferredBytes}" — e.g. "42% · 1.4 MB / 3.2 MB" | none (progress bar conveys state) | `MaterialTheme.colorScheme.primary` (text color for percent) |
| `Done` | "Uploaded" | `Icons.Default.CheckCircle` (filled, per `FoldioSnackbar` Success node `820:163`) | `MaterialTheme.colorScheme.extended.success` |
| `Failed` | "Failed — {error message}" — UiText from `UploadError` | `Icons.Default.Cancel` (filled, per `820:177` Error) | `MaterialTheme.colorScheme.error` |

> Glyphs match the Material **Symbols** filled variants per Figma `check_circle` / `cancel` / `schedule`. Use `Icons.Filled.CheckCircle` and `Icons.Filled.Cancel` (Material Icons filled variants) — same swap pattern called out in `r5-2a-pending-tasks.md` Task 2.

---

## 3. Sheet state matrices (per AC-R5-2d-037 → AC-R5-2d-040)

| State | Header aggregate | Cancel All button | Dismiss button | Row contents | Preview name |
|---|---|---|---|---|---|
| All queued (offline or pre-network) | "0 of 3 uploaded · 0 in progress" | Visible | Visible | 3 rows × `Queued` (clock icon, no progress bar) | `BatchUploadSheetAllQueuedDarkPreview` |
| Mid-progress | "1 of 3 uploaded · 1 in progress" | Visible | Visible | row 0 `Done`, row 1 `Uploading` (50%), row 2 `Queued` | `BatchUploadSheetMidProgressDarkPreview` |
| Mixed with failure | "1 of 3 uploaded · 1 in progress" | Visible (because row 2 is Uploading) | Visible | row 0 `Done`, row 1 `Failed` (Retry visible, critical-kind progress bar), row 2 `Uploading` | `BatchUploadSheetMixedFailureDarkPreview` |
| All done | "3 of 3 uploaded · 0 in progress" | **Absent** per AC-R5-2d-032 (no active rows) | Visible | 3 rows × `Done` (check_circle, "Uploaded") | `BatchUploadSheetAllDoneDarkPreview` |

All four require `@PreviewTest` annotations and committed goldens per AC-R5-2d-037/038/039/040 and `feedback_ds_component_previews_mandatory`.

### Goldens block (append to this cache when goldens record)

```yaml
goldens:
  - state: "BatchUploadSheet — all queued (3 rows)"
    figmaNode: null                       # invented atom — no Figma source
    figmaScreenshot: null
    composeGolden: null                   # to be recorded in R5.2d PR
    liveAdb: "deferred — gated by FileBrowserScreen integration in same PR"
  - state: "BatchUploadSheet — mid-progress (Done / Uploading 50% / Queued)"
    figmaNode: null
    figmaScreenshot: null
    composeGolden: null
    liveAdb: "deferred"
  - state: "BatchUploadSheet — mixed with failure (Done / Failed+Retry / Uploading)"
    figmaNode: null
    figmaScreenshot: null
    composeGolden: null
    liveAdb: "deferred"
  - state: "BatchUploadSheet — all done"
    figmaNode: null
    figmaScreenshot: null
    composeGolden: null
    liveAdb: "deferred"
  - state: "FAB — single-tap multi-file picker (collapsed, online, list view)"
    figmaNode: "1167:4275"                # closest Figma analogue: same FAB position + collapsed state
    figmaScreenshot: "r5-2d-assets/upload-starting-inline-rows.png"
    composeGolden: null                   # presentation-dev records in same PR; existing FileBrowserDefaultDarkPreview already covers this
    liveAdb: "covered by FileBrowserScreen ADB capture from R5.2a regression suite"
```

Phase 6 visual comparison runs **Figma↔Golden only** for the sheet states (no live Figma source). Phase 6 runs **all three legs** for the FAB state because the FAB has a Figma analogue.

---

## 4. Co-existence with inline per-row badges

Figma frame `1167:4275` is authoritative for upload activity on `FileItemRow` (file-list-item · v2). The current `FileItemRow.kt` + `ItemSyncStatus.kt` already implements `Uploading` and `UploadQueued` activity badges (per file-list-item · v2 `1375:8169` ACTIVITY priority rules).

**No DS change is required to the row.** When a batch upload is in progress:

1. `BatchUploadProgressSheet` is visible (foreground modal) — sheet rows show progress directly.
2. The underlying `FileBrowserScreen` list also shows the same uploads' rows in-place if the user has navigated to the row's parent folder, with the row's sync badge in `Uploading`/`UploadQueued` state. This is automatic per the existing R5.2c `WorkInfo` → `ItemSyncStatus` mapping.
3. When the user taps "Dismiss" on the sheet (per AC-R5-2d-028, AC-R5-2d-035), the modal closes but the inline row badges remain — that is the Figma-authored upload UX.

This duality is **intentional**: the sheet is "I want to monitor this batch", the inline badges are "I'm browsing and incidentally see what's happening". Neither replaces the other. AC-R5-2d-027 only governs the sheet's `isVisible`; row badge state is unrelated.

---

## 5. Pending design dependency (logged for follow-up)

### Task — Draw `BatchUploadProgressSheet` in Figma

**Status:** BLOCKED on Figma edit access for `juandavidgaines@gmail.com`. **Non-blocking for R5.2d code merge** — the atom is fully specified above from existing DS tokens.

**What's needed:** A new Figma component `batch-upload-sheet` under DS section `813:158` with 4 variants matching §3 state matrix. Place sibling to `sort-filter-sheet` (`1988:13021`) and `item-actions-sheet` in the DS hierarchy.

**Why deferred:** Implementation can proceed using the composed atoms specification in §2. Phase 6 audit for R5.2d uses **golden-only** comparison for the sheet (no Figma↔golden pair). Once Figma adds the component, a follow-up Phase 6 re-run produces the three-way diff and locks the design.

**Filed:** `docs/design-cache/r5-2d-pending-tasks.md` (created alongside this cache).

### Task — `FoldioGhostButton` "Cancel All" destructive variant in Figma

`FoldioGhostButton` exists with `isDestructive` flag (used in dialog confirmations). The Figma `button` component `820:330` ships Primary, Secondary, Ghost variants — Ghost-destructive is implicit (text color = `error`). Confirm visually in Phase 6 that Cancel All renders red.

---

## 6. Token table (everything the dev needs to bind)

| Token | Value (dark) | DS reference | Used by |
|---|---|---|---|
| Sheet container background | `#222228` (`surfaceVariant`) | `MaterialTheme.colorScheme.surfaceVariant` | `BatchUploadProgressSheet` `ModalBottomSheet.containerColor` |
| Sheet shape | top-rounded 16 dp | `FoldioTheme.shapes.contextMenuShape` | Matches `FoldioBottomSheet` |
| Header title color | `#F2F2F7` (`onSurface`) | `MaterialTheme.colorScheme.onSurface` | "Uploading" text |
| Header subtitle color | `#8E8E9A` (`onSurfaceVariant`) | `MaterialTheme.colorScheme.onSurfaceVariant` | Aggregate line |
| Title typography | titleMedium (16 sp, Inter Semi Bold) | `MaterialTheme.typography.titleMedium` | "Uploading" |
| Subtitle typography | bodyMedium (14 sp, Inter Medium) | `MaterialTheme.typography.bodyMedium` | Aggregate line, row name |
| Status sub-line typography | bodySmall (12 sp, Inter Regular) | `MaterialTheme.typography.bodySmall` | Per-row status text |
| Divider | 1 dp, `outlineVariant` | `FoldioDivider()` | Between header/body and between rows |
| Cancel All button | Ghost-destructive, `error` text | `FoldioGhostButton(isDestructive = true)` | Header |
| Dismiss button | Ghost, `onSurface` text | `FoldioGhostButton(isDestructive = false)` | Header |
| Per-row Cancel | Ghost, `onSurface` text | `FoldioGhostButton(isDestructive = false)` | Row trailing (Queued/Uploading) |
| Per-row Retry | Ghost, `primary` text | `FoldioGhostButton(isDestructive = false)` + explicit primary tint | Row trailing (Failed) |
| Progress bar — Uploading | primary `#4F8EF7` on `surfaceVariant` track | `FoldioProgressBarFullWidth(kind = DEFAULT)` | Row body |
| Progress bar — Failed | error `#F24D4D` on `surfaceVariant` track | `FoldioProgressBarFullWidth(kind = CRITICAL)` | Row body |
| Status icon — Done | `Icons.Filled.CheckCircle`, `extended.success` `#23C55E` | `MaterialTheme.colorScheme.extended.success` | Row status |
| Status icon — Failed | `Icons.Filled.Cancel`, `MaterialTheme.colorScheme.error` `#F24D4D` | inline | Row status |
| Status icon — Queued | `Icons.Default.Schedule`, `onSurfaceVariant` | inline | Row status |
| File-type icon size | 40 dp (NB: Figma row uses 48 dp; we shrink — see §2 row table) | `FileTypeIcon(size = 40.dp)` | Row leading |
| Row min-height | 72 dp | inline | `BatchUploadRow` |
| Row horizontal padding | 16 dp | inline | `BatchUploadRow` |
| Row vertical padding | 8 dp | inline | `BatchUploadRow` |
| Icon→text gap | 12 dp | `HorizontalSpacer(12.dp)` | `BatchUploadRow` |
| Sheet max height | 60% of `WindowInsets.height` | inline | Prevents sheet from covering entire screen |
| Sheet body bottom inset | handled by `ModalBottomSheet` `windowInsets` default | M3 default | Avoids nav-bar collision (AND-002) |
| FAB container (unchanged from R5.2a) | `#4F8EF7` `primary`, 16 dp radius, 6 dp elevation | `FoldioFab` | FAB entry point |
| FAB icon (unchanged) | `Icons.Default.Add`, `onPrimary` `#FFFFFF` | `FoldioFab` | FAB |

---

## 7. String resources to add (commonMain)

```xml
<!-- composeApp/src/commonMain/composeResources/values/strings.xml -->

<!-- R5.2d batch upload sheet -->
<string name="batch_upload_sheet_title">Uploading</string>
<string name="batch_upload_aggregate_template">%1$d of %2$d uploaded · %3$d in progress</string>
<string name="batch_upload_status_queued">Waiting…</string>
<string name="batch_upload_status_uploading_template">%1$d%% · %2$s</string>   <!-- e.g. "42% · 1.4 MB / 3.2 MB" -->
<string name="batch_upload_status_done">Uploaded</string>
<string name="batch_upload_status_failed_template">Failed — %1$s</string>      <!-- %1$s = UiText from UploadError -->
<string name="batch_upload_action_cancel_all">Cancel All</string>
<string name="batch_upload_action_dismiss">Dismiss</string>
<string name="batch_upload_action_retry">Retry</string>                         <!-- reuses action_retry from R5.2a if it exists -->
<string name="batch_upload_action_cancel">Cancel</string>
<string name="batch_upload_too_large_template">You selected %1$d files — maximum is %2$d. Please select fewer files.</string>  <!-- AC-R5-2d-044 snackbar copy -->
```

Reuse existing strings where possible:
- `Res.string.action_retry` (already added in R5.2a per `r5-2a-upload-trigger.md` §1) — use for per-row Retry.
- `Res.string.cd_upload_fab` (already added in R5.2a) — FAB content description unchanged.

---

## 8. Implementation guidance for presentation-dev

### Files to create (commonMain)

1. `composeApp/src/commonMain/kotlin/com/plcoding/foldio/filemanagement/presentation/browser/BatchUploadState.kt` — `BatchUploadState`, `UploadRowState`, `UploadRowStatus` sealed (Queued/Uploading/Done/Failed) per AC-R5-2d-024/025.
2. `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/components/BatchUploadProgressSheet.kt` — stateless composite per §2 (per AC-R5-2d-030).
3. `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/presentation/filepicker/FilePicker.kt` — add `rememberMultiFilePickerLauncher` `expect`, add `PickResult.PickedBatch` and `PickResult.BatchTooLarge`, add `MAX_BATCH_FILES = 50` const.

### Files to modify

- `composeApp/src/androidMain/kotlin/com/plcoding/foldio/core/presentation/filepicker/FilePicker.android.kt` — add Android `actual` per AC-R5-2d-008..012.
- `composeApp/src/iosMain/kotlin/com/plcoding/foldio/core/presentation/filepicker/FilePicker.ios.kt` — add iOS `actual` per AC-R5-2d-013..017.
- `composeApp/src/commonMain/kotlin/com/plcoding/foldio/filemanagement/presentation/browser/FileBrowserScreen.kt` — swap FAB launcher (§1 snippet) + render `BatchUploadProgressSheet` overlay (gated on `state.batchUpload.isVisible`).
- `composeApp/src/commonMain/kotlin/com/plcoding/foldio/filemanagement/presentation/browser/FileBrowserViewModel.kt` — add `BatchUploadState` aggregation from `WorkInfo` flow + `IosUploadTerminalEventBus`, plus `onPickerResultBatch`, `onRetry`, `onCancelRow`, `onCancelAll`, `onDismissBatch` actions per AC-R5-2d-026..028, AC-R5-2d-043..048.
- `composeApp/src/commonMain/kotlin/com/plcoding/foldio/filemanagement/domain/upload/UploadRepository.kt` — add `uploadBatch` per AC-R5-2d-018.
- `composeApp/src/commonMain/kotlin/com/plcoding/foldio/filemanagement/data/upload/UploadRepositoryImpl.kt` — implement `uploadBatch` per AC-R5-2d-019..023.

### Goldens (androidApp)

Add 4 `@PreviewTest`s in `androidApp/src/screenshotTestDebug/kotlin/com/plcoding/foldio/screenshots/FileManagementScreenshotsKt` per AC-R5-2d-037..040. Each renders `BatchUploadProgressSheet` directly (composite atoms are previewable without ModalBottomSheet wrapper — render the inner `Column` only for goldens; the ModalBottomSheet itself is a runtime scrim/animation and would noise the diff).

### What NOT to build

- ❌ Long-press FAB or chips menu — REJECTED per §1.
- ❌ A new `FoldioBottomSheet` overload — the existing action-list sheet is wrong shape. Use `ModalBottomSheet` directly (matches `FoldioVersionActionsSheet`, `FoldioSortFilterSheet`).
- ❌ A separate "offline" state on the sheet — `Queued` already covers it (OFF-001).
- ❌ A separate "all failed" header state — derived from the existing `failedCount` / `inProgressCount` aggregation (ERR-003).
- ❌ Server-issued upload-id swap UI — Figma's row badges already handle in-place upload activity; the sheet uses internal `uploadId` for keying.
- ❌ Auto-dismiss when "all done" — per AC-R5-2d-040 the sheet stays visible until user taps Dismiss. AC-R5-2d-035 explicitly contracts Dismiss as the only hide.

---

## 9. Phase 6 audit checklist (designer to run post-merge)

Per `kmp-visual-comparison` skill:

### Three-pair audits

1. **FAB (single-tap multi-file)** — three legs:
   - Figma `1167:4275` (closest analogue — list view with collapsed FAB) ↔ ADB capture of `FileBrowserScreen` (online, list view)
   - Compose golden `FileBrowserDefaultDarkPreview` ↔ ADB capture
   - Figma `1167:4275` ↔ Compose golden
   - Tolerance: standard 4 dp + 5% pixel. The FAB position should be unchanged from R5.2a — any drift here is a regression.

### Golden-only audits (no Figma source)

2. **`BatchUploadProgressSheet` — all queued** — Compose golden ↔ ADB capture (with sheet rendered in test harness). Figma side **skipped** with explicit "Figma source missing — invented atom per design cache §2" note.
3. **`BatchUploadProgressSheet` — mid-progress** — same.
4. **`BatchUploadProgressSheet` — mixed-with-failure** — same. Verify `extended.success` green check on Done row, `error` red Cancel icon + critical-kind progress bar on Failed row.
5. **`BatchUploadProgressSheet` — all done** — same. Verify Cancel All button is **absent** (AC-R5-2d-032), Dismiss button **present** (AC-R5-2d-035).

### REDUCED CONFIDENCE flag

Phase 6 audit markdown MUST flag the sheet states as **REDUCED CONFIDENCE — Figma source missing**. Resolve by drawing the component in Figma (pending task above) and re-running Phase 6.

---

## 10. References

- DS inventory: `docs/design-cache/ds-components-inventory.md`
- R5.2a cache (FAB + snackbar): `docs/design-cache/r5-2a-upload-trigger.md`
- R5.2a pending tasks (icon glyph normalisation): `docs/design-cache/r5-2a-pending-tasks.md`
- Files-browsing parent cache: `docs/design-cache/files-browsing.md`
- ADR-013 (persistent temp cipher store): `docs/decisions/013-persistent-temp-cipher-store.md`
- ADR-014 (iOS 26 BGContinuedProcessingTask): `docs/decisions/014-ios-26-bg-continued-processing-task.md`
- Existing FAB: `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/components/FoldioFab.kt`
- Existing ModalBottomSheet exemplar: `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/components/FoldioSortFilterSheet.kt`
- Existing ProgressBar: `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/components/FoldioProgressBar.kt`
- Existing FileTypeIcon: `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/components/FileTypeIcon.kt`
- Existing FoldioBottomSheet: `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/components/FoldioBottomSheet.kt`
- Existing FoldioOperationsPill (sibling pattern, for reference): `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/components/FoldioOperationsPill.kt`
- Acceptance criteria: `docs/acceptance/r5-2d-multi-file-batch.md` (55 ACs)
- Spec: `docs/spec-sections/003-upload-download-spec.md`
- Skill loaded: `kmp-design-system`, `kmp-visual-comparison`
