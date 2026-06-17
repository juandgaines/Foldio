# Design Cache: Sync-section UI corrections (#282 follow-ups)

## Figma Source
- **File:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio
- **Section:** Sync (`1444:8111`)
- **Per-item nodes:** see each section below.

## Generated: 2026-06-17
## Cache Status: FRESH — visuals fetched 2026-06-17 (team-lead session; the background designer session was un-authed, the main session had Figma access)

> ### How to read this cache (read first)
> Both halves are now complete:
> - **BEHAVIORAL / STRUCTURAL** — verified against the current `composeApp` source (file + composable
>   + line + action wiring). Where the brief and live code disagreed, the code wins (see items 2, 3).
> - **VISUAL** — the 7 nodes were fetched; screenshots are in `screenshots/sync-ui/` and the exact
>   copy + layout per item is in the "Figma visual (FETCHED)" block below. The nodes have **no bound
>   Figma variables** (`get_variable_defs` returned `{}`), so map to existing DS tokens by eye from
>   the screenshot — the DS section is the source of truth for color/spacing, as usual.

---

## Figma visuals — FETCHED 2026-06-17

> Screenshots saved under `docs/design-cache/screenshots/sync-ui/`. presentation-dev should open each
> PNG while implementing. Copy strings below are transcribed from the renders — lift them verbatim
> into `composeResources` string keys.

### 1 — Error/failure item — `1448:8504` → `screenshots/sync-ui/error-item.png` (412×72)
![error item](screenshots/sync-ui/error-item.png)
- Row: file-kind icon (left, rounded square, kind-tinted) · title = file name (body-strong) · subtitle = **"Upload failed · tap to retry"** (error/red) · trailing: a small amber/orange error badge dot **and an X (clear)** icon. **No retry button.**
- Behavior: **whole row tap → retry-confirm dialog (item 4b)**; the trailing **X stays** = clear/dismiss the failed row (the existing `OnClearFailed`-style action). Mirror for the failed `SyncDownloadItem`.

### 2 — Conflict item — `1448:8484` → `screenshots/sync-ui/conflict-item.png` (360×72)
![conflict item](screenshots/sync-ui/conflict-item.png)
- Row: file-kind icon · title · subtitle "{kind} · {size} · Deleted e…" (truncated; amber) · trailing amber badge dot **+ X**.
- Behavior: **row body tap → full `ConflictResolutionDialog`** (already wired via `OnConflictClick`); **trailing X → one-tap `discardLocal(fileId)`** (new `OnDiscardConflict` action; local-only, no server call).

### 3 — Persistent progress pill — `2790:14909` → `screenshots/sync-ui/progress-pill.png` (orig 3152×232, three states stacked)
![progress pill](screenshots/sync-ui/progress-pill.png)
- A pill with **three states**: (a) **"Uploading N items"** — sync icon, trailing **chevron-right + X**; (b) **"Upload complete"** — green check; (c) **"Some uploads failed"** — red error icon, chevron + X.
- Behavior: **persists until the user taps X** (no auto-dismiss); **tap the body → navigate to Sync** (`NavigateToSync`). It's a variant set of the existing `FoldioOperationsPill` (icon + label + chevron + **new close X**), hosted **app-global** in `GlobalBatchUploadSheetHost`. DS shape decision: extend `FoldioOperationsPill` with a trailing close affordance + a `complete` state — not a new atom.

### 4a — Cancel-upload dialog — `2795:14975` → `screenshots/sync-ui/cancel-dialog.png` (390×396)
![cancel dialog](screenshots/sync-ui/cancel-dialog.png)
- `FoldioDialog`, **DESTRUCTIVE**, **STACKED**. Icon: red circle-✕ plate.
- Title: **"Cancel upload?"** · Body: **""{name}" won't finish uploading. The file stays on this device."**
- Buttons: **"Keep uploading"** (ghost, top) · **"Cancel"** (red filled, bottom). Shown BEFORE `OnCancelTransfer`.

### 4b — Retry-upload dialog — `2781:14540` → `screenshots/sync-ui/retry-dialog.png` (372×321)
![retry dialog](screenshots/sync-ui/retry-dialog.png)
- `FoldioDialog`, **STACKED**, blue primary. Icon: red circle-(!) plate.
- Title: **"Upload failed"** · Body: **"{name} couldn't finish uploading. Retry, or cancel this upload?"**
- Buttons: **"Retry upload"** (blue/primary filled, top) → `OnRetryFailed` · **"Cancel upload"** (ghost, bottom) → opens 4a / cancels. Shown on the error-row tap (item 1).

### 5a — Empty state — `1519:8671` → `screenshots/sync-ui/empty-state.png` (240×160)
![empty](screenshots/sync-ui/empty-state.png)
- Green **cloud-with-check** icon · title **"Everything is up to date"**. No subtitle/CTA. Maps to `SyncEmptyBody` SYNCED variant via `FoldioEmptyState`.

### 5b — Offline state — `2816:14998` → `screenshots/sync-ui/offline-state.png` (240×160)
![offline](screenshots/sync-ui/offline-state.png)
- Grey **download/tray** icon · title **"No files saved for offline"**. Maps to the offline `SyncEmptyBody` variant (distinct from `SyncConnectivityBanner`).

### Figma fetch manifest (re-run all 9 when auth is restored)

| Item | Node ID | Screenshot target | Status |
|---|---|---|---|
| 1. Error/failure feed item (no retry button, whole row taps to retry) | `1448:8504` | `screenshots/sync-ui/error-item-1448-8504.png` | NOT FETCHED |
| 2. Conflict feed item (adds × quick "use server / discard local") | `1448:8484` | `screenshots/sync-ui/conflict-item-1448-8484.png` | NOT FETCHED |
| 3. Persistent upload pill (replaces progress pill; close + tap-to-Sync) | `2790:14909` | `screenshots/sync-ui/upload-pill-2790-14909.png` | NOT FETCHED |
| 4a. Cancel-upload confirmation dialog | `2795:14975` | `screenshots/sync-ui/cancel-dialog-2795-14975.png` | NOT FETCHED |
| 4b. Retry-upload confirmation dialog | `2781:14540` | `screenshots/sync-ui/retry-dialog-2781-14540.png` | NOT FETCHED |
| 5a. Sync empty state | `1519:8671` | `screenshots/sync-ui/empty-1519-8671.png` | NOT FETCHED |
| 5b. Sync offline state | `2816:14998` | `screenshots/sync-ui/offline-2816-14998.png` | NOT FETCHED |

Re-fetch each with:
```
mcp__figma__get_screenshot(nodeId="<id>", fileKey="p3GmbWG5ZFgHFM4BzXHzCw")
mcp__figma__get_variable_defs(nodeId="<id>", fileKey="p3GmbWG5ZFgHFM4BzXHzCw")
mcp__figma__get_metadata(nodeId="<id>", fileKey="p3GmbWG5ZFgHFM4BzXHzCw")
```
then `curl -o docs/design-cache/screenshots/sync-ui/<target>.png "<asset-url>"`.

---

## DS component reuse summary

| Item | Reused DS atom | New / changed |
|---|---|---|
| 1. Error item | `SyncFailedItem` + the FAILED variant of `SyncDownloadItem` (both private in `SyncScreen.kt`) | **CHANGE** — remove inline `SyncRetryChip`; make whole `SyncRowCard` `clickable` → retry-confirm dialog → existing retry path |
| 2. Conflict item | `SyncConflictItem` (private in `SyncScreen.kt`) | **CHANGE** — add a trailing `×` `IconButton` → `discardLocal` (one-tap, local-only). Row-body tap already opens the conflict dialog (already wired — see item 2). |
| 3. Upload pill | `FoldioOperationsPill` + its app-global host `GlobalBatchUploadSheetHost` | **CHANGE (behaviour)** — add a close `×` affordance + persist after completion. Navigate-to-Sync + dismiss/show plumbing **already exist** in the host + `GlobalBatchUploadSheetViewModel`. New variant vs new atom = the one open structural Q (needs `2790:14909`). |
| 4a/4b. Confirm dialogs | `FoldioDialog` (`core/designsystem/components`) | **REUSE** — two new call sites (cancel = DESTRUCTIVE/GHOST, retry = WARNING or INFO); no DS change expected |
| 5a/5b. Empty + offline states | `FoldioEmptyState` + `FoldioInlineCard` (via `SyncEmptyBody` / `SyncConnectivityBanner`) | **VERIFY** copy/illustration against nodes; likely REUSE |

> **Confidence flag for Phase 6:** items 1, 2, 4a, 4b, 5a, 5b map cleanly to existing atoms with
> behaviour fully specified below. The only open *structural* question is item 3's DS shape (a new
> `onDismiss`/persistent variant of `FoldioOperationsPill` vs a brand-new atom) — that cannot be
> settled without fetching `2790:14909`. The item-3 *behaviour* (close affordance, persistence,
> navigate-to-Sync) is fully specified and buildable now against the existing host plumbing.

---

## 1. Error / failure feed item — `1448:8504`

![Error feed item](./screenshots/sync-ui/error-item-1448-8504.png)
> **NOT FETCHED** — placeholder reference. Re-fetch `1448:8504`.

### Figma spec — PENDING-FIGMA (visual placeholders)
- Row layout, error styling (red badge? red metadata? full-card error tint?): **PENDING-FIGMA**.
- Confirm there is **no inline retry chip** (per brief): **PENDING-FIGMA / confirm**.
- Whether the row keeps a trailing `×` clear or drops it too: **PENDING-FIGMA**.
- Tokens / spacing / typography: **PENDING-FIGMA** (`get_variable_defs`).
- Copy strings (any new "tap to retry" supporting line?): **PENDING-FIGMA**.

### Implementer notes (behavior — COMPLETE, buildable now)
- **File:** `composeApp/src/commonMain/kotlin/com/plcoding/foldio/sync/presentation/SyncScreen.kt`
- **Composables (BOTH directions — ADR-018 unified transfers):**
  - `SyncFailedItem(row: SyncFailedRow, onAction)` — the failed **upload** card (lines ~777–832).
  - `SyncDownloadItem(...)` **FAILED branch** (`isFailed == true`, lines ~990–1004) — the failed
    **download** card. It renders its OWN `SyncRetryChip` (dispatches
    `SyncAction.OnRetryDownload(fileId, versionId, displayName)`). The brief's "error item" applies
    to **both** — apply the identical treatment to the download failed branch so the two stay
    consistent.
- **Current behaviour:** `SyncFailedItem` renders an outlined `↻ Retry` chip (`SyncRetryChip` →
  `SyncAction.OnRetryFailed(row.uploadId)`), a red `SyncBadge(ErrorOutline, colorScheme.error)`, and
  a per-row `×` `IconButton` (→ `SyncAction.OnClearFailed(row.uploadId)`). The card is **not**
  clickable. The download failed branch is the same minus the per-row clear.
- **Required behaviour (confirmed by lead):** **remove the inline retry chip; the whole row is the
  tap target; tap → opens the retry-confirm dialog (item 4b) → on confirm, retry.**
  1. **Upload (`SyncFailedItem`):** delete the `SyncRetryChip(...)` call + its trailing
     `HorizontalSpacer`. Make `SyncRowCard` `clickable`. The click opens the retry-confirm dialog;
     **confirm** dispatches the existing `SyncAction.OnRetryFailed(row.uploadId)` →
     `SyncViewModel.retryFailed(listOf(uploadId))` (SyncViewModel.kt:192) → re-enqueues the upload
     Worker. **Dismiss** = no-op.
  2. **Download (`SyncDownloadItem` failed branch):** delete its `SyncRetryChip`. Make the card
     `clickable`; confirm dispatches the existing
     `SyncAction.OnRetryDownload(fileId, versionId, displayName)` (SyncViewModel.kt:208 →
     `retryDownload`). Same dialog.
  3. **Dialog gating — recommended wiring:** keep the existing retry actions UNCHANGED and gate at
     the UI layer — the screen owns a small `var pendingRetry: RetryTarget? by remember { ... }`
     (host-level state, not in a DS atom), set on row tap, cleared on dialog dismiss, and on confirm
     it dispatches the existing action. This avoids adding a new no-op `SyncAction` and keeps the VM
     contract stable. (Alternative: a new `SyncAction.OnFailedRowClick`/`OnFailedDownloadRowClick`
     that the VM turns into a `SyncEvent` to drive the dialog — heavier; only do this if the dialog
     must be VM-owned for testing.)
- **Per-row `×` clear:** **keep it** on the upload card (tap-body = retry-confirm, tap-`×` =
  `OnClearFailed`). The brief says the row is the retry target but does not say to drop the clear;
  losing the only way to dismiss a permanently-failed upload would be a regression. **Confirm
  against `1448:8504`** — if the node truly has no `×`, remove it. Keep `testTag("sync-failed-row")`
  on the card (already present in spirit; add it explicitly) so the Phase 6 diff can match.
- **Owner:** presentation-dev.
- **A11y:** the existing `sync_failed_row_a11y` content description names the file + reason; update
  it to advertise the tap-to-retry affordance once the row is clickable.

---

## 2. Conflict feed item — `1448:8484`

![Conflict feed item](./screenshots/sync-ui/conflict-item-1448-8484.png)
> **NOT FETCHED** — placeholder reference. Re-fetch `1448:8484`.

### Figma spec — PENDING-FIGMA (visual placeholders)
- × icon placement (trailing, after the amber conflict badge? before it?): **PENDING-FIGMA**.
- × icon glyph / size / tint: **PENDING-FIGMA**.
- Whether the × has its own label/tooltip copy: **PENDING-FIGMA**.
- Tokens / spacing: **PENDING-FIGMA**.

### Implementer notes (behavior — COMPLETE, buildable now)
- **File:** `composeApp/src/commonMain/kotlin/com/plcoding/foldio/sync/presentation/SyncScreen.kt`
- **Composable:** `SyncConflictItem(row: SyncConflictRow, onAction)` (currently lines ~725–764).
- **CORRECTION to the brief:** the lead's note said "wire `SyncViewModel.OnConflictClick` (currently
  a no-op)" — **it is NOT a no-op.** `OnConflictClick` is already fully wired (SyncViewModel.kt:198):
  it emits `SyncEvent.OpenConflictResolution(fileId)`, which `SyncRoute` translates into the
  `ConflictResolutionDialog` (the W5' wire-up replaced the old W5a-4 stub). So the **row-body tap →
  full conflict-resolution dialog already works** — no change needed there. The ONLY net-new work
  for item 2 is the trailing `×`.
- **Current row:** the whole `SyncRowCard` is `clickable` → `SyncAction.OnConflictClick(row.fileId)`.
  Renders the file-type icon, an amber "2 versions · tap to resolve" line (`extended.warning`), and
  an amber `SyncBadge(ErrorOutline, extended.warning, contentTint = scrim)`. **No × today.**
- **Required behaviour (confirmed by lead — one-tap, local-only):**
  1. Add a trailing `×` `IconButton` after the `SyncBadge` (mirror `SyncFailedItem`'s `×`: 24dp box,
     18dp `Icons.Default.Close`, `onSurfaceVariant` tint — **confirm tint/placement from
     `1448:8484`**).
  2. New action `SyncAction.OnDiscardConflict(fileId)` → new `SyncViewModel` handler →
     `conflictRepository.discardLocal(fileId)`. **One-tap, no confirm dialog** (lead-confirmed).
     `discardLocal` is **purely local cleanup, no server call** — it accepts the server version and
     drops the local edit (`ConflictRepositoryImpl.discardLocal`,
     `composeApp/.../conflicts/data/ConflictRepositoryImpl.kt:244`). Same path as the full dialog's
     "Keep theirs / Discard" CTA (`ConflictResolutionViewModel` `OnKeepTheirs`/`OnDiscard` →
     `discardLocal`). The row leaves the feed on the next SSE/feed emission (ADR-017 — feed is SoT;
     no optimistic removal).
  3. New VM handler pattern (matches the existing best-effort cancel handlers):
     ```kotlin
     is SyncAction.OnDiscardConflict -> discardConflict(action.fileId)
     // ...
     private fun discardConflict(fileId: String) {
         viewModelScope.launch {
             try { conflictRepository.discardLocal(fileId) }
             catch (e: CancellationException) { throw e }
             catch (_: Throwable) { /* best-effort; feed reconciles */ }
         }
     }
     ```
     (`ConflictRepository` is already a `SyncViewModel` collaborator path via the conflicts module —
     **confirm it is injected into `SyncViewModel`; if not, shared-dev adds the dependency.**)
  4. The `×` `onClick` must **not** also fire the row's `OnConflictClick`. An `IconButton` consumes
     its own tap so the outer `clickable` won't fire — but verify on device (a known
     gesture-propagation gotcha).
- **Owner:** presentation-dev (UI + new action) + shared-dev (only if `ConflictRepository` needs
  adding to `SyncViewModel`'s constructor / Koin module).
- **testTag:** keep `sync-conflict-row` on the card; add `sync-conflict-discard` on the × button.

---

## 3. Persistent upload pill (replaces the progress pill) — `2790:14909`

![Upload pill](./screenshots/sync-ui/upload-pill-2790-14909.png)
> **NOT FETCHED** — placeholder reference. Re-fetch `2790:14909`. Behaviour below is complete;
> only the DS *shape* (new variant vs new atom) + visual tokens wait on this node.

### Figma spec — PENDING-FIGMA (visual placeholders)
- Full anatomy: leading icon, copy, progress treatment (inline bar? percentage?), **close (×)
  affordance** placement: **PENDING-FIGMA**.
- States (active upload / multiple uploads / failed / completed-and-persisting?): **PENDING-FIGMA**.
- Tokens / dimensions (current pill is min-44dp tall, 22dp radius — confirm the new one):
  **PENDING-FIGMA**.
- Copy strings: **PENDING-FIGMA**.

### Implementer notes (behavior — COMPLETE, buildable now)
- **CORRECTION to the brief:** the persistent pill is NOT (only) `SyncTransfersPill` on the Sync
  screen. The app-global pill the user sees while a batch uploads is **`GlobalBatchUploadSheetHost`**
  (`composeApp/.../core/presentation/batch/GlobalBatchUploadSheetHost.kt`), mounted **above** the
  bottom-nav `NavHost` in `App.kt` (ADR-015) so it stays visible across Home/Files/Recents/Sync/
  Settings. It renders a `FoldioOperationsPill` and is driven by `GlobalBatchUploadSheetViewModel`.
  - There is ALSO a Sync-screen-local `SyncTransfersPill` (SyncScreen.kt ~1303) docked inside the
    Sync body — but the "persists during upload, drill into Sync" affordance the brief describes is
    the **global** one. Apply the change there; leave the in-Sync pill consistent (or hide it when
    the global pill is shown, to avoid two pills — **flag for lead**).
- **What ALREADY exists (no new plumbing needed):**
  - **Navigate-to-Sync:** `onClick = viewModel::onPillTapped` → `GlobalBatchUploadSheetViewModel.onPillTapped()`
    (VM line 148) sends `BatchUploadHostEvent.NavigateToSync` → `ObserveAsEvents` in the host (line 61)
    → `onNavigateToSync()` callback → `App.kt` does `navController.navigate(SyncRoute)`. **Done.**
  - **Dismiss / re-show:** the aggregator already supports it — `GlobalBatchUploadSheetViewModel.onDismiss()`
    → `aggregator.dismiss()` (VM line 139) and `onShow()` → `aggregator.show()` (VM line 142). These
    are leftovers from the retired re-open-chip design and are **ready to reuse** for the close `×`.
- **What's MISSING (the net-new work):**
  1. **Auto-dismiss must become persist-until-close.** Today the host hides itself at
     `GlobalBatchUploadSheetHost.kt:81`: `val hasSummary = pendingCount > 0 || failedCount > 0; if
     (!hasSummary) return`. So when a batch completes cleanly (`pendingCount == 0 && failedCount == 0`)
     the pill vanishes on its own — the brief wants it to **persist until the user taps ×**. Change
     the visibility predicate to also stay visible when the aggregator's dismissed-flag is false and
     the batch has been seen — i.e. drive visibility off the aggregator's `dismiss()`/`show()` state,
     NOT off the live counts alone. (The aggregator owns the user-intent flag; the host stays a thin
     renderer — `feedback_no_remember_in_ds_components`.) **Confirm the exact persistence rule from
     `2790:14909`:** persist on success until ×? persist on failure until ×? Both?
  2. **Close `×` affordance.** `FoldioOperationsPill` today ends with a `ChevronRight` and has no
     `onDismiss`. Add a close affordance — **either** a new `onDismiss: (() -> Unit)? = null` param
     on `FoldioOperationsPill` (renders a trailing `×` when non-null, keeps the chevron as the
     row-tap affordance) **or** a new dedicated atom. Wire its `onClick` to
     `viewModel::onDismiss` (already exists). **Placement (× vs chevron, both?) = PENDING-FIGMA
     `2790:14909`.**
- **The ONE open structural question (needs the node):** is `2790:14909` a **new variant** of
  `FoldioOperationsPill` (add `onDismiss` + a persisted flag) or a **brand-new atom** (e.g.
  `FoldioPersistentUploadPill`)? The behaviour is identical either way; only the DS shape differs.
  Acceptance + the visual audit need a real Figma source before this is locked (no inventing).
- **Owner:** presentation-dev (DS atom param + host predicate change); the VM/aggregator/nav plumbing
  is already in place.

---

## 4a. Cancel-upload confirmation dialog — `2795:14975`

![Cancel-upload dialog](./screenshots/sync-ui/cancel-dialog-2795-14975.png)
> **NOT FETCHED** — placeholder reference. Re-fetch `2795:14975`.

### Figma spec — PENDING-FIGMA (visual placeholders)
- Title copy, body copy, button labels (confirm = "Cancel upload"? / dismiss = "Keep uploading"?):
  **PENDING-FIGMA**.
- Confirm-button kind (destructive red?), cancel-button variant (ghost?): **PENDING-FIGMA** —
  cancelling an upload is destructive-ish (loses progress), so expect DESTRUCTIVE/GHOST.
- Layout (STACKED vs HORIZONTAL): **PENDING-FIGMA**.

### Implementer notes (behavior — COMPLETE, buildable now)
- **Reuses:** `FoldioDialog` (`core/designsystem/components/FoldioDialog.kt`). No DS change expected.
- **Where:** shown **before** cancelling an upload — i.e. when the user taps the `×` cancel on a
  Transferring row (`SyncTransferItem`, dispatches `SyncAction.OnCancelTransfer(uploadId)` today).
  Gate that dispatch behind this confirm dialog: tapping `×` opens the dialog; confirm → existing
  `OnCancelTransfer` path (`SyncViewModel.cancelTransfer` → `UploadRepository.cancel` + optimistic
  row removal); dismiss → no-op. Gate at the UI layer (same `var pendingX by remember` pattern as
  item 1) — no new `SyncAction` needed.
- **Also applies to the global pill's Cancel-all:** `GlobalBatchUploadSheetViewModel.onCancelAll()`
  (VM line 100) cancels every in-flight upload then dismisses — if the global pill gains a cancel
  affordance, gate it behind this same dialog. **Confirm scope from `2795:14975`** (single-row
  cancel vs cancel-all).
- **FoldioDialog wiring (placeholder until copy fetched):**
  ```
  FoldioDialog(
      title = stringResource(Res.string.sync_cancel_upload_dialog_title),   // TO ADD — copy TO FETCH
      body = stringResource(Res.string.sync_cancel_upload_dialog_body),     // TO ADD — copy TO FETCH
      confirmText = stringResource(Res.string.sync_cancel_upload_confirm),  // TO ADD — copy TO FETCH
      cancelText = stringResource(Res.string.sync_cancel_upload_dismiss),   // TO ADD — copy TO FETCH
      kind = FoldioDialogKind.DESTRUCTIVE,                 // TO CONFIRM from 2795:14975
      cancelButtonVariant = FoldioDialogCancelVariant.GHOST, // TO CONFIRM
      layout = FoldioDialogLayout.STACKED,                 // TO CONFIRM
      onConfirm = { onAction(SyncAction.OnCancelTransfer(uploadId)) },
      onCancel = { /* dismiss */ },
  )
  ```
  > Note `STACKED` renders **Cancel-on-top, Confirm-on-bottom** per the DS source of truth (see
  > `project_foldiodialog_stacked_order_delta`). Verify the node's button order before locking.
- **Owner:** presentation-dev.

---

## 4b. Retry-upload confirmation dialog — `2781:14540`

![Retry-upload dialog](./screenshots/sync-ui/retry-dialog-2781-14540.png)
> **NOT FETCHED** — placeholder reference. Re-fetch `2781:14540`.

### Figma spec — PENDING-FIGMA (visual placeholders)
- Title / body / button labels: **PENDING-FIGMA**.
- Confirm-button kind (retry is non-destructive → likely primary INFO/WARNING plate), cancel
  variant, layout: **PENDING-FIGMA**.

### Implementer notes (behavior — COMPLETE, buildable now)
- **Reuses:** `FoldioDialog`. No DS change expected.
- **Where:** shown when the user taps **retry on the error item** — which, per item 1, is now the
  **whole failed row** (both `SyncFailedItem` AND the `SyncDownloadItem` failed branch become
  clickable). Tapping the row opens this dialog; confirm → existing retry path
  (`SyncAction.OnRetryFailed(uploadId)` for uploads / `OnRetryDownload(...)` for downloads); dismiss
  → no-op. Same UI-layer gating as item 1 (one `var pendingRetry` carrying the upload-vs-download
  target).
- **FoldioDialog wiring (placeholder until copy fetched):**
  ```
  FoldioDialog(
      title = stringResource(Res.string.sync_retry_upload_dialog_title),   // TO ADD — copy TO FETCH
      body = stringResource(Res.string.sync_retry_upload_dialog_body),     // TO ADD — copy TO FETCH
      confirmText = stringResource(Res.string.sync_retry_upload_confirm),  // TO ADD — copy TO FETCH
      cancelText = stringResource(Res.string.sync_retry_upload_dismiss),   // TO ADD — copy TO FETCH
      kind = FoldioDialogKind.WARNING,   // TO CONFIRM (retry is non-destructive — could be INFO)
      layout = FoldioDialogLayout.STACKED, // TO CONFIRM
      onConfirm = { onAction(SyncAction.OnRetryFailed(uploadId)) },
      onCancel = { /* dismiss */ },
  )
  ```
- **Owner:** presentation-dev.

---

## 5a. Sync empty state — `1519:8671`

![Sync empty state](./screenshots/sync-ui/empty-1519-8671.png)
> **NOT FETCHED** — placeholder reference. Re-fetch `1519:8671`.

### Figma spec — PENDING-FIGMA (visual placeholders)
- Illustration / icon, title copy, subtitle copy, CTA (if any): **PENDING-FIGMA**.
- Which empty variant this is (all-synced "Everything's synced" vs "No syncs yet" vs
  "Nothing to sync"): **PENDING-FIGMA** — `SyncEmptyBody` already distinguishes four cases.

### Implementer notes (behavior — COMPLETE, buildable now)
- **Reuses:** `FoldioEmptyState` via `SyncEmptyBody` (`SyncScreen.kt`, lines ~1571–1607).
- **Current behaviour:** `SyncEmptyBody` already renders four copy variants
  (`sync_empty_synced_*`, `sync_empty_nothing_*`, `sync_empty_nothing_to_sync_*`,
  `sync_empty_no_conflicts_*`) selected by chip + connectivity, each with `Icons.Default.CheckCircle`
  or `Icons.Default.CloudQueue`. **Likely REUSE** — verify the node's title/subtitle/illustration
  against the existing strings and swap copy/icon only if the node differs.
- **TO CONFIRM from `1519:8671`:** exact copy + whether the empty state gains a CTA (e.g. an
  "Upload a file" button) — none exists today.
- **Owner:** presentation-dev (copy / icon only, unless a CTA is added).

---

## 5b. Sync offline state — `2816:14998`

![Sync offline state](./screenshots/sync-ui/offline-2816-14998.png)
> **NOT FETCHED** — placeholder reference. Re-fetch `2816:14998`.

### Figma spec — PENDING-FIGMA (visual placeholders)
- Banner copy, illustration, whether the body is empty or shows last-known content: **PENDING-FIGMA**.
- Banner kind / tokens (current offline banner is `FoldioInlineCard(kind = ERROR)`): **PENDING-FIGMA**.

### Implementer notes (behavior — COMPLETE, buildable now)
- **Reuses:** `SyncConnectivityBanner` + `SyncEmptyBody` (`SyncScreen.kt`, lines ~1402–1438 and
  ~1571–1607).
- **Current behaviour:** when `status == SyncStatus.OFFLINE`, `SyncConnectivityBanner` renders a
  full-width `FoldioInlineCard(kind = InlineCardKind.ERROR)` with `sync_banner_offline` copy, and
  the body falls through to `SyncEmptyBody`'s "degraded" branch → `sync_empty_nothing_to_sync_*`
  copy with the `CloudQueue` icon (it does **not** claim "Everything's synced" while offline).
- **TO CONFIRM from `2816:14998`:** the exact offline banner copy + whether the offline empty body
  uses a distinct illustration/copy from the generic degraded copy.
- **Owner:** presentation-dev (copy / token verification).

---

## Resolved by the lead (no longer open)
- **Item 2 conflict ×:** **one-tap, local-only** discard — no confirm dialog. (Behaviour locked.)
- **Item 2 row-body tap:** already opens the conflict dialog (`OnConflictClick` is wired, not a
  no-op) — no change needed.
- **Item 3 navigate-to-Sync + dismiss/show plumbing:** already exists in
  `GlobalBatchUploadSheetHost` + `GlobalBatchUploadSheetViewModel` — reuse, don't rebuild.

## Open questions (need Figma `2790:14909` / the other nodes to resolve)
1. **Item 1:** does the failed row keep its per-row `×` clear, or is tap-body the only affordance?
   (Recommendation: keep it — see item 1.)
2. **Item 3 (only structural Q left):** is the persistent pill a **new variant** of
   `FoldioOperationsPill` (add `onDismiss` + persisted flag) or a **brand-new atom**? Behaviour is
   identical either way. Also: when both the global pill and the in-Sync `SyncTransfersPill` would
   show, do we hide one? (Recommendation: hide the in-Sync pill when the global one is visible.)
3. **Item 3 persistence rule:** persist after a clean success until ×, after a failure until ×, or
   both? (`2790:14909`.)
4. **Items 4a/4b:** exact copy strings, button kinds, and layout (STACKED vs HORIZONTAL). Item 4a:
   single-row cancel vs cancel-all scope.

## New string resources to add (copy PENDING-FIGMA)
- `sync_cancel_upload_dialog_title` / `_body` / `_confirm` / `_dismiss`
- `sync_retry_upload_dialog_title` / `_body` / `_confirm` / `_dismiss`
- `sync_conflict_discard_a11y` (× content description)
- Possibly new empty/offline copy if `1519:8671` / `2816:14998` differ from existing strings.

## New / changed SyncActions (behavior locked)
- **NEW** `SyncAction.OnDiscardConflict(fileId)` (item 2) → new VM handler `discardConflict(fileId)`
  → `conflictRepository.discardLocal(fileId)`. (Confirm `ConflictRepository` is injected into
  `SyncViewModel`; shared-dev adds it if not.)
- **Items 1 + 4a + 4b — NO new actions required.** Gate the existing `OnRetryFailed` /
  `OnRetryDownload` / `OnCancelTransfer` behind their confirm dialogs at the UI layer (a host-level
  `var pending… by remember`), then dispatch the existing action on confirm. The VM contract is
  unchanged. (Only introduce a new `OnFailedRowClick` action if the dialog must be VM-owned for
  testing — heavier; not recommended.)
- **Item 3 — NO new SyncAction.** Reuse `GlobalBatchUploadSheetViewModel.onDismiss()` (close ×) and
  `onPillTapped()` (navigate-to-Sync), both already present. The only code change is the host
  visibility predicate + a `FoldioOperationsPill` close affordance.
