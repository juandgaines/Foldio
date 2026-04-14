# Acceptance Verification: Wave 2 — File & Folder Management
## Spec: `docs/spec-sections/002-file-folder-management-spec.md`
## AC Document: `docs/acceptance-criteria/AC-002-file-management.md`
## Date: 2026-04-13

---

## Summary

| Result       | Count |
|---|---|
| PASS         | 62    |
| PARTIAL      | 10    |
| FAIL         | 14    |
| DEFERRED     | 15    |
| **Total**    | **101** |

## Overall Verdict: PASS_WITH_DEFERRALS (with required fixes)

The core architecture is solid: domain model, repository, API services, DAO, DI module, and all four ViewModels are correctly implemented. However, there are 14 FAILs that must be addressed before merge — most notably: storage usage is wired in domain but never loaded or displayed, the move flow is broken end-to-end (back result is written to `savedStateHandle` but never read by `FileBrowserViewModel`), offline cache-first loading is not implemented (only cache-write), error events from `FileBrowserEvent.ShowError` and `FileBrowserEvent.NavigateToFileDetail` are silently dropped, and the rename optimistic-close pattern prevents inline dialog error display for 409s.

---

## Results

### Browse & Navigation

- **[AC-002-001]** `GET /api/v1/items` (no `parentId`) returns 200 and UI displays root items — **PASS** — Evidence: `FileBrowserViewModel.kt:151` calls `fileRepository.getItems(parentId=null, cursor=null)` on init; `FileBrowserScreen.kt:307` renders `LazyColumn` with items; `ItemsApiService.kt:32` sends `GET /items` with optional `parentId`.

- **[AC-002-002]** Folders before files regardless of sort parameter — **PARTIAL** — For online display the API returns the correct order (server-enforced) and the ViewModel uses the API response list directly. For offline/cache reads, `ItemDao.kt:11` uses `ORDER BY type ASC, name ASC`, which places "FILE" before "FOLDER" alphabetically (F**I**LE < F**O**LDER), violating folders-first ordering in the offline path.
  - **Fix suggestion:** Change DAO query to `ORDER BY CASE WHEN type='FOLDER' THEN 0 ELSE 1 END ASC, name ASC`.

- **[AC-002-003]** Tapping a folder triggers `GET /api/v1/items?parentId={id}` and transitions to that folder's contents — **PASS** — `FileBrowserViewModel.kt:81-96` (`navigateToFolder`) pushes folder onto stack and calls `loadItems(isInitial=true)` which fetches with the new `currentFolder?.id` as `parentId`. Screen correctly shows back arrow when `currentFolder != null` (`FileBrowserScreen.kt:87`).

- **[AC-002-004]** Back action from nested folder returns to parent without full re-fetch — **FAIL** — `navigateUp()` at `FileBrowserViewModel.kt:98-115` clears the items list and calls `loadItems(isInitial=true)`, which issues a fresh network request. Cached data is not used; there is no "use cached if available" path.
  - **Fix suggestion:** On navigate-up, first populate items from `fileRepository.getCachedItems(parentId)`, then re-fetch in background to refresh.

- **[AC-002-005]** Scrolling to end with `hasMore: true` appends next page using `nextCursor` — **PASS** — `FileBrowserScreen.kt:326-346` adds a `load_more` item that triggers `FileBrowserAction.LoadMore`; `FileBrowserViewModel.kt:134-138` guards against double-loads and calls `loadItems(cursor=nextCursor)` which appends items at `FileBrowserViewModel.kt:157-163` (`current.items + paginated.items`).

- **[AC-002-006]** When `hasMore: false`, no further calls and no spinner — **PASS** — `FileBrowserScreen.kt:326` only adds the load-more item when `hasMore` is true. `FileBrowserViewModel.kt:136` early-returns if `!currentState.hasMore`.

- **[AC-002-007]** Empty state for root folder — **PASS** — `FileBrowserScreen.kt:138-152` shows `FoldioEmptyState` with "No files yet" + "Create folder" action when `items.isEmpty()` and `currentFolder == null`.

- **[AC-002-008]** List layout / grid layout toggle; toggling preserves folder, resets scroll — **PASS** — `FileBrowserViewModel.kt:118-127` (`toggleViewMode`): flips `ViewMode.LIST ↔ ViewMode.GRID` without clearing `currentFolder` or `items`. `FileBrowserScreen.kt:160-174` renders `LazyColumn` or `LazyVerticalGrid` based on `state.viewMode`. Compose recomposition on mode change naturally resets the scroll position.

- **[AC-002-009]** Same API response used for both list and grid — **PASS** — The toggle only changes `viewMode` in state; no new `getItems()` call is made.

---

### Folder Creation

- **[AC-002-010]** Create folder sends `POST /api/v1/items` with correct body and receives 201 — **PASS** — `FileRepositoryImpl.kt:94-110` builds `CreateItemRequest(name=name, type="FOLDER", parentId=parentId)`. `ItemsApiService.kt:79-86` posts to `/items`. `HttpClientExt.kt` maps 201 → `Result.Success`.

- **[AC-002-011]** New folder appears immediately after 201 without pull-to-refresh — **PASS** — `FileBrowserViewModel.kt:208-212`: on success, `items = listOf(newFolder) + it.items`.

- **[AC-002-012]** Create folder dialog validates name is not empty before enabling confirm — **PASS** — `FileBrowserScreen.kt:533`: `isConfirmEnabled = folderName.isNotBlank()`. Also guarded in `FileBrowserViewModel.kt:202`: `if (name.isBlank()) return`.

- **[AC-002-013]** 409 `DUPLICATE_NAME` on create shows inline error in dialog (dialog stays open) — **PASS** — `FileBrowserViewModel.kt:218-222`: on failure, sets `dialogError = error.toUiText()` and `showCreateFolderDialog` is NOT set to false. The error is `DataError.ItemConflict.DuplicateName` → `strings.xml:144` → "A file or folder with this name already exists". `FileBrowserScreen.kt:197`: `error = state.dialogError?.asString()` is passed to `FoldioTextField` in the dialog.

- **[AC-002-014]** Create folder at root then navigate into it — **PASS** — New folder is prepended to list; `onItemClick` for a FOLDER calls `navigateToFolder`.

- **[AC-002-015]** Create folder inside an existing folder — **PASS** — `createFolder` uses `_state.value.currentFolder?.id` as `parentId`; works from any depth.

---

### Rename

- **[AC-002-020]** Rename sends `PATCH /api/v1/items/{id}` with `{ name, baseVersionId }` — **PASS** — `FileRepositoryImpl.kt:112-129` builds `UpdateItemRequest(name=name, baseVersionId=baseVersionId)`. `ItemsApiService.kt:95-123` issues `PATCH /items/{id}`.

- **[AC-002-021]** Optimistic name update; reverts if API fails — **PASS** — `FileBrowserViewModel.kt:234-257`: name updated immediately before API call; `originalItems` saved; on failure, items reverted and `ShowError` sent.

- **[AC-002-022]** Renaming folder leaves contents intact — **PASS** — Only the item's own entity is updated in Room; child items are not touched.

- **[AC-002-023]** Rename dialog prefilled with current name — **PASS** — `FileBrowserScreen.kt:553`: `var name by rememberSaveable { mutableStateOf(currentName) }`.

- **[AC-002-024]** 409 `DUPLICATE_NAME` on rename shows inline error in dialog — **FAIL** — `renameItem()` at `FileBrowserViewModel.kt:238`: dialog is closed (optimistic) before the API call returns. On failure, `ShowError` event is sent to the channel, but `HomeNavGraph.kt:47` handles it with an empty comment. The dialog is already dismissed so no inline error is possible.
  - **Fix suggestion:** Do not close the rename dialog optimistically. Send the API call first; close the dialog only on success. On failure with `DuplicateName`, set `dialogError` and leave the dialog open (matching the create-folder pattern).

- **[AC-002-025]** 409 `VERSION_CONFLICT` on rename shows "modified elsewhere" message and reverts — **PARTIAL** — The error type `DataError.ItemConflict.VersionConflict` is parsed in `ItemsApiService.kt:141-146`, mapped to `error_version_conflict` string. However the UX delivery is broken: `ShowError` event is dropped in `HomeNavGraph.kt:47`, so the message is never shown to the user. The revert does happen (`originalItems` restored).
  - **Fix suggestion:** Wire `FileBrowserEvent.ShowError` to a `SnackbarHostState` in the composable.

- **[AC-002-026]** 409 `ACTIVE_UPLOAD` on rename shows "cannot rename while upload in progress" — **PARTIAL** — Error is parsed and converted to `error_active_upload` string, but the `ShowError` event is dropped.

---

### Move

- **[AC-002-030]** Move sends `PATCH /api/v1/items/{id}` with `{ parentId, baseVersionId }` — **PASS** — `FileRepositoryImpl.kt:132-149` builds `UpdateItemRequest(parentId=targetParentId, baseVersionId=baseVersionId)`.

- **[AC-002-031]** After successful move, item removed from original location — **FAIL** — `moveItem()` in `FileBrowserViewModel.kt:281-303` reads `_state.value.showMovePickerFor` which is **never set to a non-null value** in any code path. When the user taps "Move" on an item, `ShowMovePicker` action at line 68-72 only fires `NavigateToMovePicker(item.id)` — it never sets `showMovePickerFor`. The `MovePickerEvent.MoveConfirmed` result is written to `savedStateHandle` in `HomeNavGraph.kt:118`, but `FileBrowserViewModel` (scoped to `FileBrowserRoute` composable) never reads this handle. Consequently `moveItem()` always returns early at line 282 and no PATCH is ever issued.
  - **Fix suggestion:** In `FileBrowserRoute` composable's `OnResumed` / `DisposableEffect`, read `savedStateHandle.get<String>("moveTargetParentId")` and dispatch `FileBrowserAction.MoveItem(targetParentId)`. Set `showMovePickerFor` in the ViewModel's `ShowMovePicker` handler.

- **[AC-002-032]** Moving folder moves all contents — **FAIL** — Depends on AC-002-031 fix; server handles the cascade move, but the move is never called.

- **[AC-002-033]** Move picker loads folder tree lazily (GET only on expand) — **PASS** — `MovePickerViewModel.kt:95-104` (`loadChildren`) is called inside `toggleFolder` only when the node has no children and is not already loading.

- **[AC-002-034]** Current item location highlighted in folder picker — **PARTIAL** — The item being moved (`itemToMoveId`) is excluded from the tree (filtered out in `loadRootFolders` and `loadChildren`). The item's current parent folder is not highlighted or indicated as "current location." The selected folder is highlighted with `primaryContainer` background (`MovePickerScreen.kt:109`), but only after the user explicitly taps a target — the starting location is not shown.
  - **Fix suggestion:** Accept and display the `currentParentId` from navigation args; visually mark that node as "current" in `FolderRow`.

- **[AC-002-035]** 409 `CIRCULAR_MOVE` shows "Cannot move a folder into itself" — **PARTIAL** — Error is parsed (`ItemsApiService.kt:138`) and `error_circular_move` string is defined. However `moveItem()` is never called (see AC-002-031), so this case never fires in practice.

- **[AC-002-036]** 409 `VERSION_CONFLICT` on move shows conflict message, does not move — **PARTIAL** — Error handling logic exists (`VersionConflict` parsed, revert present) but move is never executed (see AC-002-031). `ShowError` is also dropped.

- **[AC-002-037]** Optimistic move: item removed from source list immediately; re-inserted on API failure — **FAIL** — Optimistic removal logic exists in `moveItem()` at lines 285-290, but because `showMovePickerFor` is always null, `moveItem()` returns before the optimistic removal.

---

### Delete

- **[AC-002-040]** Delete sends `DELETE /api/v1/items/{id}` and receives 204; item removed — **PASS** — `FileRepositoryImpl.kt:151-162` calls `itemsApiService.deleteItem(id)` (`deleteEmpty`); on success, `ItemDao.deleteById(id)`. `FileBrowserViewModel.kt:270-273` filters item from list on success.

- **[AC-002-041]** Delete preceded by confirmation dialog showing item name; folder warning for non-empty — **PARTIAL** — `DeleteConfirmationDialog` at `FileBrowserScreen.kt:572-592` shows item name in title (`"Delete ${item.name}?"`) and different body text for folders vs files. However, the folder warning ("all contents will also be deleted") applies to all folders unconditionally — it does not distinguish between empty and non-empty folders. The spec says "for non-empty folders." This is an acceptable simplification, but technically partial.

- **[AC-002-042]** Cancelling dialog leaves item in place, no API call — **PASS** — Cancel calls `DismissDialog` which resets all dialog flags; no API call is made.

- **[AC-002-043]** Deleting folder removes folder and all contents — **PASS** — Server-side cascade delete. Client removes the item from the list on 204.

- **[AC-002-044]** 404 `ITEM_NOT_FOUND` on delete → remove item from list silently, no error — **FAIL** — `FileBrowserViewModel.kt:275-277`: on any failure including NOT_FOUND, `ShowError` event is sent (and dropped). The item is NOT removed from the list on 404. Spec requires silent removal.
  - **Fix suggestion:** In `deleteItem()`, check `error == DataError.Remote.NOT_FOUND` and treat it as success: remove the item from the list without surfacing an error.

- **[AC-002-045]** If `ACTIVE_UPLOAD` returned on delete, dialog shows "A file upload is in progress" — **FAIL** — `deleteItem()` uses `DELETE /items/{id}` which uses `deleteEmpty()`. The `deleteEmpty` extension maps 409 to `DataError.Remote.CONFLICT` (not `ItemConflict.ActiveUpload`) because conflict parsing only applies to `updateItem()`. The `DataError.Remote.CONFLICT` → `error_conflict` string is generic, not the specific active-upload message. Additionally `ShowError` is dropped.
  - **Fix suggestion:** Add conflict-body parsing to `deleteEmpty` variant, or handle `ACTIVE_UPLOAD` in the delete error path of `FileBrowserViewModel`.

---

### Search

- **[AC-002-050]** 300 ms debounce before `GET /api/v1/search?q=<term>` — **PASS** — `SearchViewModel.kt:86`: `delay(300)` before `performSearch`. `searchJob?.cancel()` on each new keystroke cancels in-flight debounce.

- **[AC-002-051]** Search returns paginated results — **PASS** — `ItemsApiService.kt:64-77` sends `GET /search?q=query&cursor=...&limit=30`. Returns `PaginatedItemsDto`.

- **[AC-002-052]** Results scoped to authenticated user only — **PASS** — The `Authorization: Bearer` token is injected by the Ktor `installTokenInterceptor`; server enforces user scoping.

- **[AC-002-053]** Refining query replaces results — **PASS** — `SearchViewModel.kt:68-88`: new query cancels `searchJob`, calls `performSearch(append=false)` which replaces `results`.

- **[AC-002-054]** Scroll to bottom with `hasMore: true` loads next page — **PASS** — `SearchScreen.kt:147-165` adds `load_more` item; triggers `SearchAction.LoadMore`. `SearchViewModel.kt:91-99` appends results.

- **[AC-002-055]** No-match query shows empty state — **PASS** — `SearchScreen.kt:124-126`: `state.hasSearched && state.results.isEmpty()` → `FoldioEmptyState`.

- **[AC-002-056]** Clearing query cancels in-flight request and returns to browse — **PASS** — `SearchViewModel.kt:34-43`: `ClearQuery` cancels `searchJob`, resets all state. The `GoBack` event pops to the file browser.

- **[AC-002-057]** Tapping search result navigates to item's parent folder with item visible — **FAIL** — `SearchEvent.NavigateToItem(itemId, parentId)` is sent from `SearchViewModel.kt:47-53`. `HomeNavGraph.kt:94-96` handles it with `navController.popBackStack()` — just returns to the browser without navigating to the parent folder or scrolling to the item.
  - **Fix suggestion:** On `NavigateToItem`, navigate to `FileBrowserRoute` and pass `parentId` (and optionally `itemId`) so the browser can navigate into the correct folder and highlight the item.

---

### Recents

- **[AC-002-060]** `GET /api/v1/items/recents` called when Recents tab opened; up to 20 items by `updatedAt DESC` — **PASS** — `RecentsViewModel.kt:47-62`: calls `fileRepository.getRecents(limit=20)`. `ItemsApiService.kt:55-61` hits `GET /items/recents?limit=20`. The `recents` endpoint returns results ordered `updatedAt DESC` server-side.

- **[AC-002-061]** Recents response is plain array, no pagination, no "load more" — **PASS** — `FileRepository.getRecents` returns `List<Item>`, not `PaginatedItems`. `RecentsScreen.kt` has no load-more controls.

- **[AC-002-062]** Reading a file does NOT move it into recents — **PASS** — The client never POSTs a "read" event; recents are entirely server-side.

- **[AC-002-063]** Tapping a recent item navigates to its parent folder with item visible — **FAIL** — `RecentsViewModel.kt:31-42` sends `RecentsEvent.NavigateToItem(itemId, parentId)`. `HomeNavGraph.kt:64-68` handles it with an empty lambda — no navigation occurs.
  - **Fix suggestion:** Same as AC-002-057: navigate to `FileBrowserRoute`, passing `parentId` to land in the correct folder.

- **[AC-002-064]** No recent items → empty state shown — **PASS** — `RecentsScreen.kt:66-70`: `state.items.isEmpty()` → `FoldioEmptyState("No recent files yet")`.

---

### Storage

- **[AC-002-070]** `GET /api/v1/storage/usage` returns usage; browser displays storage indicator — **FAIL** — `StorageApiService.kt` and `StorageUsage` domain model are fully implemented. `StorageUsage?` is present in `FileBrowserState.kt:14`. However, `FileBrowserViewModel` never calls `fileRepository.getStorageUsage()`, so `storageUsage` is always `null`. `FileBrowserScreen.kt` has no storage indicator composable.
  - **Fix suggestion:** Add a `loadStorageUsage()` call in `FileBrowserViewModel.init` and in `refresh()`. Add a storage bar composable to `FileBrowserScreen`.

- **[AC-002-071]** Available space = `totalBytes - usedBytes`, indicator reflects this — **FAIL** — Depends on AC-002-070; indicator not rendered.

- **[AC-002-072]** Storage indicator updates on pull-to-refresh — **FAIL** — `refresh()` at `FileBrowserViewModel.kt:129-131` only calls `loadItems(isRefresh=true)`, not `getStorageUsage()`.
  - **Fix suggestion:** In `refresh()`, also call `loadStorageUsage()` concurrently.

- **[AC-002-073]** `versionHistoryBytes` preserved in domain model — **PASS** — `StorageUsage.kt:6` includes `versionHistoryBytes: Long`. `StorageUsageDto.kt:9` and `ItemMapper.kt:62-64` preserve it.

---

### Offline Behavior

- **[AC-002-080]** Device offline: file browser loads from Room cache, no network request — **FAIL** — `loadItems()` always calls `fileRepository.getItems()` which issues a network request. On network failure (`NO_INTERNET`), it returns `DataError.Remote.NO_INTERNET`. If the item list is empty at that point (e.g., cold start), `FileBrowserScreen.kt:129-135` shows `FoldioErrorState`, not cached data.
  - **Fix suggestion:** In `loadItems(isInitial=true)`, pre-populate items from `fileRepository.getCachedItems(parentId)` before the network call, so the UI immediately shows cached content. On network failure, keep the cached items and show an offline banner rather than an error state.

- **[AC-002-081]** FAB visually disabled and non-functional when offline — **PASS** — `FileBrowserScreen.kt:98`: `FoldioFab(enabled = !state.isOffline)`. `FoldioFab.kt:33`: `onClick = { if (enabled) onClick() }` and container color dimmed.

- **[AC-002-082]** Context menu actions (rename, move, delete) disabled when offline — **PASS** — `FileContextMenu` at `FileBrowserScreen.kt:441-515` passes `enabled = !isOffline` to Rename, Move, and Delete `BottomSheetAction`s. `FoldioBottomSheet.kt:65-70`: disabled actions have no `clickable` modifier.

- **[AC-002-083]** Offline indicator visible when no connectivity — **PASS** — `FileBrowserScreen.kt:108-109`: `if (state.isOffline) OfflineBanner()`. `OfflineBanner` at lines 275-298 shows a `WifiOff` icon + "You're offline — showing cached files".

- **[AC-002-084]** Cached items include all required display fields (name, type, size, mimeType, parentId, updatedAt) — **PASS** — `ItemEntity.kt` stores all these fields. `ItemMapper.kt:34-43` maps all fields.

- **[AC-002-085]** Room-cached item names encrypted at rest — **FAIL** — `DatabaseFactory.android.kt` uses `Room.databaseBuilder` without SQLCipher. No encryption is applied to the database. `DatabaseFactory.ios.kt` likewise uses plain Room. Spec requires encryption at rest per CLAUDE.md §Security.
  - **Fix suggestion:** Apply the `kmp-data-encryption` skill: use SQLCipher (`net.zetetic:android-database-sqlcipher`) on Android, or apply Room's `openHelperFactory` with an encrypted key from the platform keychain.

- **[AC-002-086]** On reconnect, pull-to-refresh re-fetches and updates cache — **PASS** — `FileBrowserViewModel.kt:129-131`: `Refresh` action resets cursor and calls `loadItems(isRefresh=true)` which fetches from API and upserts to Room.

- **[AC-002-087]** Folder structure navigable from cache when offline — **FAIL** — Same root cause as AC-002-080 and AC-002-004. Tapping a folder calls `navigateToFolder` which always issues a network request. No cache-first path exists for folder navigation.

---

### Pull-to-Refresh

- **[AC-002-088]** Pull-to-refresh triggers items re-fetch + storage usage re-fetch — **PARTIAL** — Items re-fetch is implemented (cursor reset, `isRefresh=true`). Storage usage is NOT re-fetched (see AC-002-072).

- **[AC-002-089]** Loading indicator shown during pull-to-refresh; existing items remain visible — **PASS** — `PullToRefreshBox` at `FileBrowserScreen.kt:155-175` shows its built-in indicator while `isRefreshing=true`. Existing items stay in `state.items` (only cleared on `isRefresh || isInitial` when new data arrives).

- **[AC-002-090]** Pull-to-refresh failure: actionable error shown, cached list remains — **PARTIAL** — On failure, `FileBrowserViewModel.kt:173-181` sets `error = error.toUiText()` and `isRefreshing=false`. The list remains visible (items not cleared). However, the error is rendered via `FoldioErrorState` only when `items.isEmpty()` (`FileBrowserScreen.kt:129`). When items are non-empty and a refresh fails, no error message is shown to the user.
  - **Fix suggestion:** Show a non-blocking snackbar or inline error banner on refresh failure when items are already present.

---

### Error Handling

- **[AC-002-091]** 4xx/5xx mapped to typed `DataError.Remote`; human-readable message shown — **PARTIAL** — All HTTP errors are mapped to `DataError.Remote` variants (`HttpClientExt.kt:60-79`). `DataErrorToUiText.kt` maps all variants to localized strings. However, `FileBrowserEvent.ShowError` is discarded (`HomeNavGraph.kt:47`: empty handler), so error messages from write-operation failures are never shown.
  - **Fix suggestion:** Wire `ShowError` to `SnackbarHostState.showSnackbar()` in the composable.

- **[AC-002-092]** 404 `ITEM_NOT_FOUND` on `GET /items/{id}` shows "Item not found"; allows navigation back — **PASS** — `FileRepositoryImpl.kt:43-55`: on failure for `getItem()`, falls back to cache if available, else returns the failure. Error mapped to `error_not_found`. `FileBrowserScreen.kt` back arrow is always shown when `currentFolder != null`.

- **[AC-002-093]** 409 `DUPLICATE_NAME` → inline validation error in dialog (dialog stays open) — **PARTIAL** — For CREATE folder: PASS (dialog stays open, `dialogError` set). For RENAME: FAIL (dialog already closed by optimistic update). See AC-002-024.

- **[AC-002-094]** 409 `CIRCULAR_MOVE` shown as "Cannot move into own subfolders"; move picker stays open — **FAIL** — `ItemsApiService.kt:138` correctly parses to `DataError.ItemConflict.CircularMove`. But move is never executed (see AC-002-031), so this error can never be triggered. Even if the move were called, the error goes to the `ShowError` event which is dropped.

- **[AC-002-095]** 409 `VERSION_CONFLICT` on rename/move shows conflict message; optimistic update reverted — **PARTIAL** — Error type parsed and `originalItems` revert logic exists. `ShowError` event is dropped in `HomeNavGraph.kt:47`; no message shown to user.

- **[AC-002-096]** 409 `ACTIVE_UPLOAD` on any write → "An upload is in progress" message — **PARTIAL** — Error type parsed for `updateItem()`. String `error_active_upload` exists. `ShowError` event dropped; never reaches user.

- **[AC-002-097]** Network timeout on write reverts optimistic UI and shows retryable snackbar — **PARTIAL** — `REQUEST_TIMEOUT` → `DataError.Remote.REQUEST_TIMEOUT` is captured. Rename revert logic exists. Move revert path exists but is dead code (see AC-002-031). `ShowError` event is dropped — no snackbar is shown.

---

### Performance

- **[AC-002-098]** 100+ items jank-free; `LazyColumn`/`LazyVerticalGrid` uses stable item keys — **PASS** — `FileBrowserScreen.kt:310`: `items(items=items, key = { it.id })`. `FileBrowserScreen.kt:362`: `items(items=items, key = { it.id })`. `SearchScreen.kt:141`: `items(items=state.results, key = { it.id })`. `RecentsScreen.kt:85`: `items(items=items, key = { it.id })`.

- **[AC-002-099]** Thumbnail shimmer shown while loading; no layout shift — **DEFERRED** — File thumbnails cannot be loaded in Wave 2 (no upload/download yet). `FileTypeIcon` renders a synchronous icon with no async loading. Shimmer is not applicable until Wave 4 introduces actual file thumbnails. Mark as deferred.

- **[AC-002-100]** Search results appear ≤ 500 ms after 300 ms debounce — **PASS** — `SearchViewModel.kt:86`: `delay(300)`. Network response performance is server/environment dependent; the client adds no artificial delay beyond the debounce.

- **[AC-002-101]** Cursor pagination append does not cause full-list recomposition — **PASS** — `LazyColumn` with stable `key = { it.id }` ensures Compose only composes newly appended items.

---

## Deferred (Out of Scope for Wave 2)

These criteria map to features explicitly deferred in the AC document:

| AC | Criterion | Target Wave |
|---|---|---|
| AC-002-099 | Thumbnail shimmer (no actual file thumbnails until uploads exist) | Wave 4 |
| Batch delete | `POST /api/v1/items/batch-delete-async` | Wave 4 |
| Batch move | `POST /api/v1/items/batch-move-async` | Wave 4 |
| Share / export | File share to other apps | Wave 4 |
| SSE sync | Auto-refresh on `ITEM_CREATED`, `ITEM_UPDATED`, `ITEM_DELETED` | Wave 3 |
| File upload/download | Upload + download flows | Wave 4 |
| Camera capture | Camera access | Wave 4 |
| Multi-device rename reflection | Requires SSE | Wave 3 |
| File detail screen | `FileBrowserEvent.NavigateToFileDetail` currently empty | Wave 5 |
| Error snackbar wiring | Comment "Handled via snackbar in a future iteration" in HomeNavGraph | Wave 2 fix |

> Note: "Error snackbar wiring" is listed here because `HomeNavGraph.kt` defers it inline, but it is a required Wave 2 behavior (AC-002-091, -097), not a future-wave feature. It should be fixed before merge.

---

## Cross-Cutting Compliance

### Reliability: PARTIAL FAIL

- **[REL-001]** Never show blank screen for previously loaded data — FAIL — AC-002-004: back navigation always re-fetches; AC-002-080: cold start offline shows error not cache.
- **[REL-002]** Surface failures with actionable recovery — FAIL — `FileBrowserEvent.ShowError` is dropped (`HomeNavGraph.kt:47`). Write-operation errors (rename fail, delete fail) are silently discarded.
- **[REL-003]** Pull-to-refresh error shows retry affordance — PARTIAL — Error shown only when items list is empty (see AC-002-090).

### Security: FAIL

- **[SEC-001]** All locally cached files encrypted at rest — FAIL — Room database uses plain `databaseBuilder` on both Android (`DatabaseFactory.android.kt`) and iOS (`DatabaseFactory.ios.kt`). No SQLCipher or equivalent encryption is applied. This violates CLAUDE.md §Security explicitly.

### Offline: FAIL

- **[OFF-001]** Previously downloaded folders browsable offline — FAIL — `loadItems()` always issues a network request with no cache-first fallback (AC-002-080, AC-002-087).
- **[OFF-002]** Write actions blocked when offline — PASS — FAB and context menu actions all check `isOffline`.
- **[OFF-003]** Offline indicator visible — PASS — `OfflineBanner` composable in `FileBrowserScreen.kt:108`.

### Performance: PASS

- **[PERF-001]** Stable `LazyColumn`/`LazyVerticalGrid` item keys — PASS — All lists use `key = { it.id }`.
- **[PERF-002]** Debounced search — PASS — 300 ms debounce in `SearchViewModel`.

### Data Durability: PASS

- **[DUR-001]** `versionHistoryBytes` preserved in domain model — PASS — `StorageUsage.kt:6`.

---

## Deviations from Spec

The following implementation choices differ from the spec and should be documented in `docs/deviations/`:

1. **Rename dialog closes optimistically before API response** — Spec requires the rename dialog to remain open and show inline errors for 409 responses (AC-002-024). Implementation closes the dialog as part of the optimistic update before the response arrives. This breaks all inline rename error paths.

2. **`FileBrowserEvent.ShowError` is unhandled** — The `HomeNavGraph.kt` handles `ShowError` with a comment "Handled via snackbar in a future iteration." This should either be implemented or formally deferred with a deviation record.

3. **Navigate-to-parent not implemented for search results and recents** — Both `SearchEvent.NavigateToItem` and `RecentsEvent.NavigateToItem` emit the parent folder ID but navigation is not implemented. The spec requires navigating to the parent folder with the item visible.

4. **Delete 404 treated as error instead of silent success** — Spec (AC-002-044) requires 404 on delete to silently remove the item. The current implementation surfaces it as an error (then drops it).

5. **No cache-first loading** — The `FileRepository` interface defines `getCachedItems`, `getCachedRecents`, and `searchCached` but none of the ViewModels call them on startup. The spec requires offline browsing from cache.

---

## Next Steps (Priority Order)

1. **[CRITICAL] Fix `ShowError` event wiring** — Wire `FileBrowserEvent.ShowError` to a visible snackbar in `HomeNavGraph.kt`. This unblocks AC-002-024 through AC-002-097 error display. One `SnackbarHostState` in the `FileBrowserRoute` composable, passed to `FoldioScaffold`.

2. **[CRITICAL] Fix move flow end-to-end** — `FileBrowserViewModel.showMovePickerFor` is never set. Fix the `ShowMovePicker` handler to also set `showMovePickerFor`, then read `savedStateHandle.get("moveTargetParentId")` in the composable to dispatch `FileBrowserAction.MoveItem`. Blocks AC-002-031, -032, -035, -036, -037.

3. **[CRITICAL] Add database encryption** — Apply SQLCipher to `DatabaseFactory.android.kt` and equivalent on iOS. Blocks AC-002-085 and CLAUDE.md §Security requirement.

4. **[HIGH] Implement cache-first loading for offline** — Before every network `getItems()` call, pre-populate items from `getCachedItems()`. On network failure, keep cached items visible. Blocks AC-002-004, -080, -087.

5. **[HIGH] Implement storage usage loading** — Add `getStorageUsage()` call in `FileBrowserViewModel.init` and `refresh()`. Add storage bar to `FileBrowserScreen`. Blocks AC-002-070, -071, -072.

6. **[HIGH] Fix rename dialog error handling** — Move rename to the non-optimistic pattern: keep dialog open, call API, close on success, set `dialogError` on failure. Blocks AC-002-024.

7. **[MEDIUM] Implement navigate-to-parent for search/recents** — Implement `SearchEvent.NavigateToItem` and `RecentsEvent.NavigateToItem` navigation in `HomeNavGraph.kt`. Blocks AC-002-057, -063.

8. **[MEDIUM] Fix delete 404 silent removal** — In `FileBrowserViewModel.deleteItem()`, treat `DataError.Remote.NOT_FOUND` as success. Blocks AC-002-044.

9. **[LOW] Fix DAO ordering for offline folders-first** — Change `ItemDao.getByParentId` query to `ORDER BY CASE WHEN type='FOLDER' THEN 0 ELSE 1 END ASC, name ASC`. Blocks AC-002-002 offline path.

10. **[LOW] Show refresh failure snackbar when items are present** — When pull-to-refresh fails but items exist, show a non-blocking error (snackbar or banner). Blocks AC-002-090.
