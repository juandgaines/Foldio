# Design Cache: Sync-section UI corrections (#282 follow-ups)

## Figma Source
- **File:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio
- **Section:** Sync (`1444:8111`)
- **Per-item nodes:** see each section below.

## Generated: 2026-06-17
## Cache Status: PARTIAL — code-grounded, **Figma NOT FETCHED**

> ### Blocker (read first)
> The Figma MCP tools were **unregistered** for the session that authored this cache —
> `get_screenshot` and `get_metadata` both returned `No such tool available` (the server +
> instructions load, but the remote OAuth is not authed). **No screenshots, variable bindings,
> spacing, or copy strings were fetched from Figma.** Per the designer-agent contract, the
> designs were **not invented**.
>
> Everything in the **"Implementer notes (code-grounded)"** blocks below is verified against the
> current `composeApp` source and is safe to act on. Everything in the **"Figma spec (TO FETCH)"**
> blocks is a **placeholder** — the exact tokens, dp values, glyphs, and copy strings MUST be
> pulled from the node before the visual is final, and the Phase 6 visual audit cannot pass until
> they are.
>
> **To unblock:** run `/mcp` and re-auth Figma, then re-fetch every node with the command printed
> in each section and replace the placeholder rows. Mark the cache `FRESH` when all 9 nodes are in.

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
| 1. Error item | `SyncFailedItem` (private in `SyncScreen.kt`) | **CHANGE** — remove inline `SyncRetryChip` + per-row `×`; make whole `SyncRowCard` `clickable` → retry-confirm dialog |
| 2. Conflict item | `SyncConflictItem` (private in `SyncScreen.kt`) | **CHANGE** — add a trailing `×` `IconButton` that triggers `discardLocal`; row body keeps `OnConflictClick` |
| 3. Upload pill | `FoldioOperationsPill` (`core/designsystem/components`) | **NEW behaviour or NEW atom** — persistence + close affordance + navigate-to-Sync; current pill auto-hides and has a no-op `onClick`. Likely a NEW DS variant/atom (`2790:14909`). |
| 4a/4b. Confirm dialogs | `FoldioDialog` (`core/designsystem/components`) | **REUSE** — two new call sites (cancel = DESTRUCTIVE/GHOST, retry = WARNING or INFO); no DS change expected |
| 5a/5b. Empty + offline states | `FoldioEmptyState` + `FoldioInlineCard` (via `SyncEmptyBody` / `SyncConnectivityBanner`) | **VERIFY** copy/illustration against nodes; likely REUSE |

> **Confidence flag for Phase 6:** items 1, 2, 4a, 4b, 5a, 5b map cleanly to existing atoms — the
> only open structural question is item 3 (is the persistent pill a new variant of
> `FoldioOperationsPill` or a brand-new atom?). That cannot be settled without fetching
> `2790:14909`. Treat item 3 as REDUCED CONFIDENCE until then.

---

## 1. Error / failure feed item — `1448:8504`

![Error feed item](./screenshots/sync-ui/error-item-1448-8504.png)
> **NOT FETCHED** — placeholder reference. Re-fetch `1448:8504`.

### Figma spec (TO FETCH — placeholders)
- Row layout, error styling (red badge? red metadata? full-card error tint?): **TO FETCH**.
- Confirm there is **no inline retry chip** (per brief): **TO FETCH / TO CONFIRM**.
- Whether the row keeps a trailing `×` clear or drops it too: **TO FETCH**.
- Tokens / spacing / typography: **TO FETCH** (`get_variable_defs`).
- Copy strings (any new "tap to retry" supporting line?): **TO FETCH**.

### Implementer notes (code-grounded)
- **File:** `composeApp/src/commonMain/kotlin/com/plcoding/foldio/sync/presentation/SyncScreen.kt`
- **Composable:** `SyncFailedItem(row: SyncFailedRow, onAction)` (currently lines ~777–832).
- **Current behaviour:** renders an outlined `↻ Retry` chip (`SyncRetryChip`, dispatches
  `SyncAction.OnRetryFailed(row.uploadId)`), a red `SyncBadge(Icons.Default.ErrorOutline,
  colorScheme.error)`, and a per-row `×` `IconButton` (dispatches
  `SyncAction.OnClearFailed(row.uploadId)`). The card itself is **not** clickable.
- **Required change (per brief):** the new design has **no retry button** — the **whole row is the
  tap target** and tapping it triggers retry (which now opens the retry-confirm dialog, item 4b).
  1. Remove the `SyncRetryChip(...)` call + its trailing `HorizontalSpacer`.
  2. Make `SyncRowCard` `clickable { ... }`. The click must surface the **retry-confirm dialog**
     (item 4b) before dispatching `OnRetryFailed` — i.e. introduce a new
     `SyncAction.OnFailedRowClick(uploadId)` (or reuse `OnRetryFailed` but gate it behind the
     dialog in the VM). Confirm-on-dialog → existing `OnRetryFailed` path
     (`SyncViewModel` re-enqueues the upload Worker).
  3. Decide the fate of the per-row `×` clear: the brief says "the whole row is the tap target
     (tap → retry)" — **TO CONFIRM from `1448:8504`** whether the `×` clear stays (so tap-body =
     retry, tap-× = clear) or is removed. Keep a `testTag("sync-failed-row")` on the card so the
     Phase 6 diff can match it.
- **Owner:** presentation-dev.
- **A11y:** the existing `sync_failed_row_a11y` content description already names the file +
  reason; update it to advertise the tap-to-retry affordance once the row is clickable.

---

## 2. Conflict feed item — `1448:8484`

![Conflict feed item](./screenshots/sync-ui/conflict-item-1448-8484.png)
> **NOT FETCHED** — placeholder reference. Re-fetch `1448:8484`.

### Figma spec (TO FETCH — placeholders)
- × icon placement (trailing, after the amber conflict badge? before it?): **TO FETCH**.
- × icon glyph / size / tint: **TO FETCH**.
- Whether the × has its own label/tooltip copy: **TO FETCH**.
- Tokens / spacing: **TO FETCH**.

### Implementer notes (code-grounded)
- **File:** `composeApp/src/commonMain/kotlin/com/plcoding/foldio/sync/presentation/SyncScreen.kt`
- **Composable:** `SyncConflictItem(row: SyncConflictRow, onAction)` (currently lines ~725–764).
- **Current behaviour:** the whole `SyncRowCard` is `clickable` → `SyncAction.OnConflictClick(row.fileId)`
  (deep-links to the conflict-resolution screen / dialog). Renders the file-type icon, an
  amber-tinted "2 versions · tap to resolve" supporting line (`extended.warning`), and an amber
  `SyncBadge(Icons.Default.ErrorOutline, extended.warning, contentTint = scrim)`. **No × today.**
- **Required change (per brief):** add a trailing **close (×) icon** that is a quick
  "use server / discard local" action. Tapping the **row body** (not the ×) still opens the full
  conflict-resolution dialog.
  1. Add an `×` `IconButton` after the `SyncBadge` (mirror the `SyncFailedItem` `×` structure —
     24dp box, 18dp `Icons.Default.Close`, `onSurfaceVariant` tint, **TO CONFIRM tint from Figma**).
  2. New action: `SyncAction.OnDiscardConflict(fileId)` → `SyncViewModel` →
     `conflictRepository.discardLocal(fileId)`. `discardLocal` is **purely local cleanup, no server
     call** (it accepts the server version and drops the local edit — see
     `ConflictRepositoryImpl.discardLocal`, `composeApp/.../conflicts/data/ConflictRepositoryImpl.kt:244`).
     This is the same path the full dialog's "Keep theirs / Discard" CTA uses
     (`ConflictResolutionViewModel` `OnKeepTheirs`/`OnDiscard`).
  3. The `×` `onClick` must **not** also fire the row's `OnConflictClick` — guard against the
     `clickable` propagating (the `IconButton` already consumes its own tap, but verify on device).
  4. **Consider a confirm step:** discarding a local edit is destructive (loses the user's
     unsynced changes). **TO CONFIRM from `1448:8484`** whether the × is a one-tap action or itself
     opens a small confirm. The brief says "quick action" → likely one-tap, but flag for the lead.
- **Owner:** presentation-dev (UI) + shared-dev (if a new `SyncAction` → repository wiring needs a
  VM method; `discardLocal` already exists on `ConflictRepository`).
- **testTag:** keep `sync-conflict-row` on the card; add `sync-conflict-discard` on the × button so
  the Phase 6 diff can identify it.

---

## 3. Persistent upload pill (replaces the progress pill) — `2790:14909`

![Upload pill](./screenshots/sync-ui/upload-pill-2790-14909.png)
> **NOT FETCHED** — placeholder reference. Re-fetch `2790:14909`. **REDUCED CONFIDENCE** —
> structural question (new variant vs new atom) cannot be settled without this node.

### Figma spec (TO FETCH — placeholders)
- Full anatomy: leading icon, copy, progress treatment (inline bar? percentage?), **close (×)
  affordance** placement: **TO FETCH**.
- States (active upload / multiple uploads / failed?): **TO FETCH**.
- Tokens / dimensions (current pill is 320×44, 22dp radius — confirm the new one): **TO FETCH**.
- Copy strings: **TO FETCH**.

### Implementer notes (code-grounded)
- **Current pill:** `FoldioOperationsPill`
  (`composeApp/.../core/designsystem/components/FoldioOperationsPill.kt`), rendered by
  `SyncTransfersPill` in `SyncScreen.kt` (lines ~1303–1336) and docked in `SyncScreenContent`.
  - Today it is **transient**: `pillVisible = combinedTransferringCount > 0 || combinedFailedCount > 0`
    — it **auto-hides** when there is no active/failed work. `onClick = {}` is a **no-op** ("tap-to-detail
    is W5a-5"). It ends with a `ChevronRight` glyph and **has no close affordance**.
- **Required change (per brief):** the new component **persists until the user taps a close icon**,
  and **tapping it navigates to the Sync section** (for an upload). Two concrete deltas:
  1. **Close affordance:** add a trailing `×` (replacing or alongside the chevron — **TO CONFIRM
     from `2790:14909`**). Tapping × dismisses the pill until the next upload starts. This needs a
     dismiss state owned by the host (the pill is stateless per `feedback_no_remember_in_ds_components`
     — the dismissed flag lives in the ViewModel / a global host, not in the atom).
  2. **Persistence:** the pill must survive after the upload completes/fails until dismissed —
     decouple visibility from `combinedTransferringCount`. The host tracks "has the user dismissed
     the current batch?" The exact persistence rule (does it persist on success? only while
     uploading? until tapped close?) is **TO CONFIRM from `2790:14909`**.
  3. **Navigate to Sync:** wire a real `onClick` that navigates to the Sync tab. Today the pill is
     already **on** the Sync screen, so for the Sync-screen instance the tap may be a no-op or
     scroll-to-top; the navigate-to-Sync behaviour matters when this pill is shown **elsewhere**
     (e.g. Home / FileBrowser). **TO CONFIRM from `2790:14909`** where this persistent pill is
     hosted — if it is a global/app-level pill, the navigation target is the Sync route and this is
     likely a **NEW DS atom** distinct from `FoldioOperationsPill`.
- **Structural decision (BLOCKING for impl):** is `2790:14909` a **new variant** of
  `FoldioOperationsPill` (add `onDismiss` + persistent flag) or a **brand-new atom** (e.g.
  `FoldioPersistentUploadPill`)? Resolve by fetching the node. The acceptance + visual audit will
  fail without a real Figma source for this one (no inventing).
- **Owner:** presentation-dev (DS atom + host wiring); coordinate with whoever owns app-level chrome
  if the pill is global.

---

## 4a. Cancel-upload confirmation dialog — `2795:14975`

![Cancel-upload dialog](./screenshots/sync-ui/cancel-dialog-2795-14975.png)
> **NOT FETCHED** — placeholder reference. Re-fetch `2795:14975`.

### Figma spec (TO FETCH — placeholders)
- Title copy, body copy, button labels (confirm = "Cancel upload"? / dismiss = "Keep uploading"?):
  **TO FETCH**.
- Confirm-button kind (destructive red?), cancel-button variant (ghost?): **TO FETCH** —
  cancelling an upload is destructive-ish (loses progress), so expect DESTRUCTIVE/GHOST.
- Layout (STACKED vs HORIZONTAL): **TO FETCH**.

### Implementer notes (code-grounded)
- **Reuses:** `FoldioDialog` (`core/designsystem/components/FoldioDialog.kt`). No DS change expected.
- **Where:** shown **before** cancelling an upload — i.e. when the user taps the `×` cancel on a
  Transferring row (`SyncTransferItem`, dispatches `SyncAction.OnCancelTransfer(uploadId)` today).
  Gate that dispatch behind this confirm dialog: tapping `×` opens the dialog; confirm → existing
  `OnCancelTransfer` path (`SyncViewModel.cancelTransfer` → `UploadRepository.cancel` + optimistic
  row removal); dismiss → no-op.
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

### Figma spec (TO FETCH — placeholders)
- Title / body / button labels: **TO FETCH**.
- Confirm-button kind (retry is non-destructive → likely primary INFO/WARNING plate), cancel
  variant, layout: **TO FETCH**.

### Implementer notes (code-grounded)
- **Reuses:** `FoldioDialog`. No DS change expected.
- **Where:** shown when the user taps **retry on the error item** — which, per item 1, is now the
  **whole failed row** (`SyncFailedItem` becomes clickable). Tapping the row opens this dialog;
  confirm → existing `SyncAction.OnRetryFailed(uploadId)` path (`SyncViewModel` re-enqueues the
  upload Worker); dismiss → no-op.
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

### Figma spec (TO FETCH — placeholders)
- Illustration / icon, title copy, subtitle copy, CTA (if any): **TO FETCH**.
- Which empty variant this is (all-synced "Everything's synced" vs "No syncs yet" vs
  "Nothing to sync"): **TO FETCH** — `SyncEmptyBody` already distinguishes four cases.

### Implementer notes (code-grounded)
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

### Figma spec (TO FETCH — placeholders)
- Banner copy, illustration, whether the body is empty or shows last-known content: **TO FETCH**.
- Banner kind / tokens (current offline banner is `FoldioInlineCard(kind = ERROR)`): **TO FETCH**.

### Implementer notes (code-grounded)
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

## Open questions for the lead (need Figma to resolve)

1. **Item 1:** does the failed row keep its per-row `×` clear, or is tap-body the only affordance?
2. **Item 2:** is the conflict `×` one-tap discard, or does it open its own confirm? (Discarding a
   local edit is destructive.)
3. **Item 3 (BLOCKING):** is the persistent pill a new variant of `FoldioOperationsPill` or a new
   atom? Where is it hosted (Sync-only or app-global)? This determines the navigation wiring.
4. **Items 4a/4b:** exact copy strings, button kinds, and layout (STACKED vs HORIZONTAL).

## New string resources to add (copy TO FETCH)
- `sync_cancel_upload_dialog_title` / `_body` / `_confirm` / `_dismiss`
- `sync_retry_upload_dialog_title` / `_body` / `_confirm` / `_dismiss`
- Possibly `sync_conflict_discard_a11y` (× content description)
- Possibly new empty/offline copy if `1519:8671` / `2816:14998` differ from existing strings.

## New / changed SyncActions
- `SyncAction.OnDiscardConflict(fileId)` (item 2) → VM → `conflictRepository.discardLocal(fileId)`.
- Item 1 + 4b: either a new `OnFailedRowClick(uploadId)` (opens retry dialog) or gate the existing
  `OnRetryFailed` behind the dialog in the VM.
- Item 4a: gate the existing `OnCancelTransfer` behind the cancel dialog (UI-only; no new action
  strictly required).
