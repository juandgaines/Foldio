# UPG-010 — Data-layer + endpoint audit

**Branch:** `feature/files-upgrade-e-flow-1-drag-multiselect-delete`
**Auditor:** shared-dev (Phase 3b solo)
**Audit date:** 2026-05-14
**HEAD of branch at audit:** `5f8ec50` (`test(files): UPG-010 record 5 goldens for selection / drag / dialog / snackbar`)

## Verdict: PASS WITH ISSUES

The data layer (FileRepositoryImpl + FilesApiService + ItemDao + RemoteKeysDao + SyncEventDispatcher) is correctly implemented against the API spec in `docs/backend-api/03-items.md` and the Wave 2 retrofit patterns (`feedback_data_layer_patterns`). The four Phase 3 commits on this branch (`0fd0116`, `02ce4f4`, `5862e8c`, `5f8ec50`) only touched the presentation layer (State/Action/Event, ViewModel handlers, screen wiring, golden tests). They did NOT modify any of the data-layer files in scope of this audit, so the data layer is exactly what shipped with R3 + R4 + Wave 3.

Two MAJOR findings (sync/async routing in the wrong layer; drag-move-retry bypasses that routing) and one MINOR finding (no repository-level offline gate). None of the findings block Phase 5 (TEST) — the code is correct for the current spec, and the drag-move sync path is explicitly documented as ≤100 items because the on-screen page size cannot exceed that. Findings should be tracked as follow-up tickets, not fix-loops.

---

## §1 API service surface

`composeApp/src/commonMain/kotlin/com/plcoding/foldio/filemanagement/data/FilesApiService.kt`

| Endpoint | Implementation | Request DTO | Response handling | Verdict |
|---|---|---|---|---|
| `POST /files/batch-delete` (sync 204) | `batchDelete` at FilesApiService.kt:200-206 | `BatchDeleteRequestDto(itemIds)` at BatchDtos.kt:15-17 | Goes through `httpClient.postEmpty` → `toEmptyResult()` which maps 2xx → `Result.Success(Unit)` without body deserialization. | PASS |
| `POST /files/batch-move` (sync 204) | `batchMove` at FilesApiService.kt:213-220 | `BatchMoveRequestDto(itemIds, targetParentId)` at BatchDtos.kt:20-23 | Same `postEmpty`/`toEmptyResult` path — 204 handled correctly. | PASS |
| `POST /files/batch-delete-async` (202) | `batchDeleteAsync` at FilesApiService.kt:229-235 | `BatchDeleteRequestDto` | `BatchDeleteAcceptedDto` deserialization via `httpClient.post`. Wire shape (operationId/status/totalItems/createdAt) matches spec lines 218-224. | PASS |
| `POST /files/batch-move-async` (202) | `batchMoveAsync` at FilesApiService.kt:241-248 | `BatchMoveRequestDto` | `BatchMoveAcceptedDto` includes `targetParentId` per spec lines 240-247. | PASS |
| `GET /files/batch-delete-async/{operationId}` | `pollBatchDelete` at FilesApiService.kt:255-260 | — | `BatchDeleteStatusDto` (BatchDtos.kt:69-81) maps `status` / `failureKind` / `errorCode` / `failedItemsDetail` per spec lines 263-283. | PASS |
| `GET /files/batch-move-async/{operationId}` | `pollBatchMove` at FilesApiService.kt:266-271 | — | `BatchMoveStatusDto` mirrors delete + `targetParentId` per spec lines 293-307. | PASS |
| `DELETE /files/{id}` (single, OCC) | `deleteItem` at FilesApiService.kt:155-191 | — | Explicit 200..299/409/400/401/403/404/408/413/429/500/503/UNKNOWN status table. 409 path parses `ErrorResponseDto` via `parseConflictError` to surface `FileManagementError.ActiveUpload`/`FILE_NOT_FOUND` variants. | PASS |
| `PATCH /files/{id}` (single move/rename, OCC) | `updateItem` at FilesApiService.kt:116-145 | `UpdateItemRequest(name?, parentId?, baseVersionId?)` | 409 path parses `ErrorResponseDto` into `FileManagementError.DuplicateName` / `CircularMove` / `VersionConflict(currentVersionId)` / `ActiveUpload`. Non-409 routes through `responseToResult` → `ContentItemDto`. | PASS |

**OCC header behavior.** The spec models OCC via the JSON `baseVersionId` field on the PATCH body (spec line 117) — NOT via an `If-Match: <version>` HTTP header. The implementation is consistent with the spec: `UpdateItemRequest.baseVersionId` is serialized into the body. **Audit-context note**: my audit brief mentioned "If-Match: <version> sent on single delete/move/rename" — that's the conventional REST pattern but NOT how the Foldio backend models it. Implementation matches spec, not convention. PASS.

**Idempotency keys.** Spec `docs/backend-api/03-items.md` does NOT call for an idempotency-key header on either batch endpoint, and the spec for batch (lines 171-307) makes no mention of one. The audit-brief reference to "idempotency key" appears to be from a generic REST convention rather than Foldio's API. Not a defect.

**Coroutine / main-safety.** Ktor suspend calls manage their own dispatcher (`HttpClient` is main-safe per `feedback_data_layer_patterns`). No spurious `withContext(io)` wrapping in any of the seven endpoint methods. PASS.

**CancellationException discipline.** Only one general try/catch in the service (`parseConflictError` at FilesApiService.kt:279-308). It rethrows `CancellationException` (line 301-302) before catching `SerializationException`. PASS.

---

## §2 Repository contracts

`composeApp/src/commonMain/kotlin/com/plcoding/foldio/filemanagement/domain/FileRepository.kt`
`composeApp/src/commonMain/kotlin/com/plcoding/foldio/filemanagement/data/FileRepositoryImpl.kt`

| Item | Verdict | Notes |
|---|---|---|
| `batchDelete(ids): EmptyResult<DataError>` signature | PASS | FileRepository.kt:86; impl at FileRepositoryImpl.kt:248. Return type widened to `DataError` (not `.Remote`) so feature errors can ride through — correct per `feedback_error_layer_boundaries`. |
| `batchMove(ids, targetParentId): EmptyResult<DataError>` | PASS | FileRepository.kt:91; impl at FileRepositoryImpl.kt:278. |
| `batchDeleteAsync` / `batchMoveAsync` | PASS | FileRepository.kt:99 / :107; impl at FileRepositoryImpl.kt:302 / :308. Return `Result<BatchOperationHandle, DataError>`. |
| `pollBatchDeleteStatus` / `pollBatchMoveStatus` | PASS | FileRepository.kt:112 / :117; impl FileRepositoryImpl.kt:315 / :321. |
| `BATCH_SYNC_THRESHOLD = 100` constant | PASS (value), MAJOR (location) | Declared at `FileRepository.Companion.BATCH_SYNC_THRESHOLD` (FileRepository.kt:128). Value = 100, matches server cap per spec line 175. **However:** the if/else routing between sync and async (`ids.size <= BATCH_SYNC_THRESHOLD`) lives in `FileBrowserViewModel.batchDelete()` (line 559) and `FileBrowserViewModel.batchMove()` (line 596) — NOT in the repository. See finding F1. |
| Async polling | PASS (cancellable: Y, progress: indirect via SSE) | The poll endpoints (`pollBatchDeleteStatus`/`pollBatchMoveStatus`) are single-shot suspend calls. The actual progress UX is driven by SSE in the VM (`observeBatchSyncEvents` at FileBrowserViewModel.kt:123-163) which subscribes to `SyncRepository.events` filtered by active `operationId`. Cancellable because the SSE flow is collected with `launchIn(viewModelScope)`. The poll endpoints are fallbacks per UPG-002-030 (FilesApiService.kt:250-254). |
| Local cache invalidation on delete | PASS | Single: FileRepositoryImpl.kt:227-230 (`itemDao.deleteById(id)` + `remoteKeysDao.deleteById(id)`). Batch sync: FileRepositoryImpl.kt:264-271 (per-id parallel via `coroutineScope { itemIds.map { async { ... } }.awaitAll() }`). Per `feedback_data_layer_patterns` "Clear remote_keys on delete + move." PASS. |
| Local cache invalidation on move | PASS | Single: FileRepositoryImpl.kt:210-216 (upserts the returned item + drops `remote_keys` row to avoid old-parent cursor bleed). Batch sync: FileRepositoryImpl.kt:291-295 (clears `remote_keys` for each moved id; the SSE `ITEM_UPDATED` events arrive separately to refresh the item rows with new `parentId`). The comment at FileRepositoryImpl.kt:283-289 documents this design choice explicitly. |
| Cache invalidation strategy: server-confirmed (not optimistic) | PASS | All write operations apply local cache changes only after the server returns success. The batch async path explicitly does NOT touch the local cache (FileRepository.kt:96-98: "Local cache is NOT invalidated here — the SSE ITEM_DELETED per-item events drive that") — correct, because per-item failures in async mean some items may not actually be deleted. PASS. |
| CancellationException rethrown in catch blocks | PASS | The only general catch in the data layer is `parseConflictError` at FilesApiService.kt:279-308, which rethrows CancellationException at line 301-302. `SyncEventDispatcher.init` at SyncEventDispatcher.kt:80-88 also rethrows CancellationException correctly. No bare `catch(e: Exception)` blocks swallow cancellation. PASS. |

---

## §3 Error mapping

`composeApp/src/commonMain/kotlin/com/plcoding/foldio/filemanagement/domain/FileManagementError.kt`
`composeApp/src/commonMain/kotlin/com/plcoding/foldio/filemanagement/presentation/util/FileManagementErrorToUiText.kt`

| Item | Verdict | Notes |
|---|---|---|
| Feature errors live in feature/domain (not core) | PASS | `FileManagementError : DataError, Error` (FileManagementError.kt:13). Core `DataError` stays Remote/Local/Connection-only per `feedback_error_layer_boundaries`. |
| Typed 409 conflict subtypes for single delete/move/rename | PASS | `DuplicateName`, `CircularMove`, `VersionConflict(currentVersionId: String)`, `ActiveUpload` (FileManagementError.kt:14-17). All four parsed from `ErrorResponseDto.code` in `FilesApiService.parseConflictError`. |
| Typed errors for batch endpoints | PARTIAL (MINOR) | The sync batch endpoints (`batchDelete`/`batchMove`) only surface `DataError.Remote` from `postEmpty`/`toEmptyResult`. There is **no** `BatchTooLarge` (>100) variant, no `BatchPartialFailure` variant for the async path. Per spec lines 277-283 the async response carries `failureKind` (`PRECONDITION` / `PARTIAL`) and `failedItemsDetail`, but the domain models `BatchOperationStatus` (read at `domain/BatchOperation.kt`) and the dispatcher only treat the operation as completed/failed at the operation level — per-item failures only get logged (SyncEventDispatcher.kt:110-121). See finding F3. |
| Drag → move → 409 surfaces typed variants | PASS via batch | The drag-drop in `executeDragMove` (FileBrowserViewModel.kt:399-435 on the e-flow-1 branch) calls `fileRepository.batchMove` which goes through `POST /files/batch-move`. Per spec line 193-203 the sync batch-move endpoint does NOT return typed per-item conflict codes — it's atomic 204-or-error. The drag-drop flow correctly uses `Kind=Error + Retry` snackbar per GAP-010-004 because the sync batch endpoint cannot carry per-item DuplicateName/CircularMove subtypes. The user retries; if circular move is consistent, retry will also 409 (which still maps to `DataError.Remote.CONFLICT` because the batch endpoints don't expose conflict subcodes in their 4xx body). PASS for what the API offers. |
| VM error-dispatch pattern `is FileManagementError -> featureMap() else -> coreMap()` | PASS | `DataError.toDispatchedUiText()` in FileManagementErrorToUiText.kt:30-33 dispatches by `is FileManagementError`. Used by all FileBrowserViewModel error call-sites (`error.toDispatchedUiText()`). |

---

## §4 SSE invariants

`composeApp/src/commonMain/kotlin/com/plcoding/foldio/sync/data/SyncEventDispatcher.kt`

| Item | Verdict | Notes |
|---|---|---|
| Originating-device own-event idempotency | PASS | `SyncEventDispatcher.handle` routes `ItemDeleted`/`ItemUpdated`/`ItemCreated` to `fileRepository.invalidateItem(id)` (SyncEventDispatcher.kt:94-96). `invalidateItem` is `itemDao.deleteById(id)` + `remoteKeysDao.deleteById(id)` (FileRepositoryImpl.kt:329-332) — both are SQL `DELETE WHERE id = ?` which is a no-op if the row was already removed by the originating-device's sync batch success handler. No double-removal, no flash. |
| Batched events handled idempotently | PASS | The SSE batch path is per-item events (`ITEM_DELETED` per success, `ITEM_OPERATION_FAILED` per failure per spec line 227). Each handler is a single-row DAO call; bursts for the same id collapse via the SQL no-op. |
| Active-operationId filter | PASS | `observeBatchSyncEvents` in FileBrowserViewModel.kt:123-163 filters by `event.operationId != active.operationId` so a stale operation from a previous async batch doesn't trample the active one. |

---

## §5 Offline gate

| Item | Verdict | Notes |
|---|---|---|
| Repository-level offline gate | NOT IMPLEMENTED (MINOR — F4) | `FileRepositoryImpl` does NOT check `NetworkObserver.isConnected` before issuing a batch request. The Ktor client will fail with `DataError.Remote.NO_INTERNET` via the platform-specific `IOException` mapping in `HttpClientExt.jvm.common.kt` / `.ios.kt`. |
| Presentation-layer offline gate | PASS | `FileBrowserViewModel.onDragStarted` checks `snapshot.isOffline` before initiating a drag (e-flow-1 branch VM line 332). The action sheet / sort-filter sheet also gates on `isOffline`. The batch action bar's Delete/Move buttons remain enabled (gating happens after tap via the same `_state.value.isOffline` check in `batchDelete`/`batchMove`? — actually no, they don't pre-check. See finding F4.) |

---

## §6 Concurrency / refreshSignal

| Item | Verdict | Notes |
|---|---|---|
| `_refreshSignal.emit(Unit)` serialized correctly | PASS | All emits run on `viewModelScope` via `launch { }` — sequential dispatch from the same coroutine context. `MutableSharedFlow(extraBufferCapacity = 1)` (FileBrowserViewModel.kt:82) coalesces if a slow consumer falls behind. No flash hazard. |
| ItemDao indices on batch WHERE columns | PASS | `ItemEntity` declares `@Index("parentId")` and `@Index("updatedAt")` (ItemEntity.kt:16-19). The batch delete WHERE clause is `id = :id` (DELETE on PRIMARY KEY — index is implicit). Batch move doesn't touch ItemDao (only RemoteKeysDao). `remote_keys` table is keyed on `itemId` (PRIMARY KEY, RemoteKeysEntity.kt:8) — `deleteById` and `getRemoteKeys` lookups use the PK. The `clearByParent` subquery on `items.parentId` uses the existing parentId index. PASS. |
| Async batch DAO ops use structured concurrency | PASS | FileRepositoryImpl.kt:264-271 wraps 100 per-id DAO calls in `coroutineScope { itemIds.map { async { ... } }.awaitAll() }`. Children fail-fast on parent cancellation; caller `Result.Success` semantics preserved. |

---

## §7 BatchActionBar stub actions

`composeApp/src/commonMain/kotlin/com/plcoding/foldio/filemanagement/presentation/browser/FileBrowserScreen.kt:518-553`

| Action | Verdict | Notes |
|---|---|---|
| Delete | PASS | Wired to `FileBrowserAction.ConfirmBatchDelete` (e-flow-1) → opens `ShowBatchDeleteDialog` confirmation; on confirm calls `fileRepository.batchDelete`. |
| Move | PASS | Wired to `FileBrowserAction.ConfirmBatchMove(state.currentFolder?.id)` → calls `fileRepository.batchMove`. (Note: this passes the *current* folder id as the target, which is the dragless legacy path — the new drag UX provides a real folder target via DragDropped. The legacy "Move" button still works but moves items to the current folder, which is effectively a no-op. This is a presentation concern, not a data-layer concern — flagging in `Other observations` for presentation-dev follow-up.) |
| Copy | NOT WIRED | No Copy button rendered in `BatchActionBar` (lines 518-553). PASS — not a stub. |
| Download | NOT WIRED | No Download button rendered. PASS. |
| Share | NOT WIRED | No Share button rendered. PASS. |

The current BatchActionBar only renders **two icons**: move (IconButton at line 538-544) and delete (IconButton at line 545-551). No stubs to nonexistent endpoints. PASS per the audit ask "Copy + Download + Share are NOT wired to nonexistent batch endpoints."

---

## Findings

### F1 — MAJOR — Sync/async batch routing lives in ViewModel, not Repository

**Severity:** MAJOR (architecture concern; not a functional bug)
**Location:** `FileBrowserViewModel.batchDelete()` at FileBrowserViewModel.kt:555-590; `FileBrowserViewModel.batchMove()` at FileBrowserViewModel.kt:592-627.

The `if (ids.size <= FileRepository.BATCH_SYNC_THRESHOLD)` routing decision — which determines whether to call `batchDelete` (sync, 204) or `batchDeleteAsync` (returns operationId) — lives in the presentation layer. The repository exposes both endpoints as separate methods and lets the VM pick.

Per Clean Architecture and the audit-brief constraint "routing belongs in the repository (data layer decides which endpoint to call)", this is a layering violation. The repository should expose a single `batchDelete(ids): EmptyResult<DataError>` or a unified `batchDelete(ids): Flow<BatchProgress>` that internally picks sync vs async by size, so:

1. Other VMs that call batch delete don't have to repeat the threshold check (the e-flow-1 branch already adds three new call sites: `executeDragMove`, `retryBatchDelete`, `retryBatchMove`, two of which bypass the routing entirely — see F2).
2. Changing the threshold (e.g. if the backend lifts the cap to 200) is a one-line repository edit, not a hunt-and-update across VMs.
3. The repository can apply the unified offline gate (see F4) before deciding which endpoint to hit.

**Recommended fix (follow-up, not a fix-loop):** Add `FileRepository.batchDeleteRouted(ids)` and `batchMoveRouted(ids, targetParentId)` that internally branch on `BATCH_SYNC_THRESHOLD`. Returning a discriminated result type (`SyncCompleted` | `AsyncStarted(handle)`) lets callers branch on UX. Migrate the four VM call sites to the routed methods. **Don't do this in Phase 3b** — file as a tech-debt ticket.

### F2 — MAJOR — Drag-move-retry and delete-retry paths bypass sync/async routing entirely

**Severity:** MAJOR (correctness-adjacent — only manifests on > 100 retry IDs)
**Location:** `FileBrowserViewModel.executeDragMove` (e-flow-1 branch line 399-435), `retryBatchDelete` (line 442-471), `retryBatchMove` (line 477-…). All three call `fileRepository.batchMove`/`batchDelete` (sync) directly without the `<= BATCH_SYNC_THRESHOLD` check that `batchDelete()`/`batchMove()` apply.

The comment at line 394-396 justifies this for `executeDragMove`: "drag-initiated move uses the sync batch endpoint (≤100 items — the UI page size is below the threshold)". This is true for the dragless drop (you can't drag more than a screenful), BUT:

- `retryBatchDelete` and `retryBatchMove` receive `itemIds` from the *previous failed batch* — which could have been an async batch of > 100 items that the VM routed through `batchDeleteAsync`. If the retry path is invoked for a 200-item failed async delete, this code calls the sync endpoint, which the backend rejects with 4xx (validation: `itemIds.size > 100`).
- The retry call paths originate from snackbar Retry buttons. The state carries `batchDeleteRetryIds: List<String>` and `batchMoveRetryItemIds: List<String>` with no size guard.

This is fine TODAY because the only error path that populates the retry state is the sync-tier failure path (lines 461-470 in `batchDelete`/the analogous sync-tier failure in `batchMove`). The async tier sets `activeBatchOperation` instead. But it is fragile — any future change that lets the async tier fall through to `batchDeleteRetryIds` would silently send oversize retries to the sync endpoint and 4xx.

**Recommended fix (follow-up, not a fix-loop):** Either (a) consolidate retry through the same routed repository method as F1 above, or (b) add an `assert(ids.size <= BATCH_SYNC_THRESHOLD)` in `executeDragMove`/`retryBatch*` with a sealed `DataError.BatchTooLarge` failure path. Same ticket as F1.

### F3 — MINOR — No `BatchPartialFailure` domain error for async batches

**Severity:** MINOR (current UX is "log only" per spec — no immediate user impact)
**Location:** `SyncEventDispatcher` at SyncEventDispatcher.kt:110-121 (handler for `ItemOperationFailed`); `FileManagementError.kt` (missing variant).

Per `docs/backend-api/03-items.md` lines 277-283 the async batch poll response includes `failureKind = PARTIAL` and `failedItemsDetail: List<{ itemId, errorCode, name }>` for per-item failures. The current dispatcher logs these and the VM has no domain model to carry "operation completed but with N partial failures and here are the per-item codes." Per `feedback_error_layer_boundaries` "Typed API error parsing" rule, the per-item conflict subtypes (FILE_DUPLICATE_NAME, FILE_CIRCULAR_MOVE, FILE_VERSION_CONFLICT, FILE_ACTIVE_UPLOAD) returned in the per-item `errorCode` should map to `FileManagementError` variants too.

`FoldioSnackbar.Kind=BulkPartial` already exists in the DS (referenced in GAP-010-004 code comments). The data-layer plumbing to feed it does not.

**Recommended fix (follow-up):** Add `FileManagementError.BatchPartialFailure(failedItems: List<BatchItemFailure>)` where `BatchItemFailure` carries `itemId`, `name`, and a typed `FileManagementError` subtype. Wire `SyncEventDispatcher.handleItemOperationFailed` to a new dispatcher event that the VM consumes alongside `OperationCompleted` to emit `Kind=BulkPartial` snackbars. Cross-references UPG-R4 follow-up tickets.

### F4 — MINOR — No repository-level offline gate

**Severity:** MINOR (Ktor failure path already returns NO_INTERNET; no functional bug)
**Location:** `FileRepositoryImpl` (all write methods).

Per `CLAUDE.md` §Offline "All writes blocked when offline." The current implementation relies on:
- VM gating drag (`onDragStarted` checks `isOffline`).
- Ktor failure path: when offline, `httpClient.post`/`patch`/`delete` throws `IOException`, `platformSafeCall` maps to `DataError.Remote.NO_INTERNET`.

The BatchActionBar's Delete and Move buttons (FileBrowserScreen.kt:538-551) do NOT have an `enabled = !isOffline` guard. A user with selection mode active who goes offline can tap Delete; `batchDelete()` runs, the Ktor call fails fast with `NO_INTERNET`, the error snackbar shows. This is technically correct ("blocked when offline" — the write doesn't reach the server) but not consistent with the sort-filter-sheet style gating which short-circuits before the user can even open the action.

**Recommended fix (follow-up, not a fix-loop):** Either (a) add `enabled = !state.isOffline` on BatchActionBar's IconButtons (presentation), or (b) add a `fileRepository.guardOnline(): Result<Unit, DataError.Remote>` that batch methods call first. Prefer (a) — UI gate matches the existing pattern. This is a presentation concern; flagging for presentation-dev follow-up.

### F5 — MINOR (presentation) — Legacy "Move" IconButton moves to current folder

**Severity:** MINOR (UX papercut)
**Location:** FileBrowserScreen.kt:273 — `onMove = { onAction(FileBrowserAction.ConfirmBatchMove(state.currentFolder?.id)) }`.

The Move IconButton in the BatchActionBar passes `state.currentFolder?.id` as the target — i.e. moves the selected items to *where they already are*. The drag-and-drop flow supersedes this with a real target folder. The legacy button is effectively a no-op for any non-cross-folder selection.

**Recommended fix:** Replace with "Move to…" → opens MovePicker (follow the single-item rename/move pattern). Not in scope for this PR's data audit; flag to presentation-dev.

---

## Cross-cutting notes

1. **Phase 3 commits did not touch the data layer.** The four Phase 3 commits (`0fd0116`, `02ce4f4`, `5862e8c`, `5f8ec50`) only modified files under `presentation/`, `composeResources/`, and `screenshots/`. The data layer (FileRepositoryImpl, FilesApiService, ItemDao, RemoteKeysDao, SyncEventDispatcher, FileManagementError) is unchanged from R3+R4+Wave 3, and shipping a Phase 5 (TEST) gate based on the current data layer is safe.

2. **The `bug-001` review history** (`docs/reviews/bug-001-code-review.md`) and the R3 retrofit (`feedback_data_layer_patterns`) have already exercised this code through fix-loops; the structured-concurrency + remote-keys-cleanup + CancellationException-rethrow patterns are intact.

3. **No new DEV-NNN entries created.** Audit-only pass per the audit-brief constraint.

---

## Recommendation

**PROCEED TO PHASE 5 (TEST).**

- F1 / F2 are MAJOR but not blocking: the code is correct for the current spec and the e-flow-1 ACs. They are architecture/correctness-adjacent debt that should be filed as separate tickets.
- F3 is MINOR and depends on async batch UX work that is outside this PR's scope.
- F4 / F5 are presentation-layer follow-ups, not data-layer fixes.

**No fix-loop dispatch needed.** All findings should be tracked as follow-up improvement tickets:
- `tech-debt/UPG-DATA-001`: move sync/async batch routing into FileRepository (F1 + F2).
- `tech-debt/UPG-DATA-002`: add `BatchPartialFailure` domain error and `SyncEventDispatcher.handleItemOperationFailed` → presentation surface for `Kind=BulkPartial` snackbars (F3).
- `tech-debt/UPG-UI-003`: BatchActionBar Move button retargets via MovePicker; gate Delete/Move on `!isOffline` (F4 + F5).

Phase 3b closes.
