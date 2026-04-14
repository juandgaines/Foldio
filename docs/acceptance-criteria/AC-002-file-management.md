# AC-002 — File & Folder Management

> Generated from: `docs/spec-sections/002-file-folder-management-spec.md`
> Wave: 2 (File Management)
> Date: 2026-04-13

---

## Scope

**In scope:** Browse (list + grid, folder navigation, cursor pagination), create folder (root + nested), rename (OCC), move (folder picker, OCC), delete (single), search (debounced, cursor-paginated), recents (up to 20), storage usage display, offline browse (Room cache), write actions disabled when offline, pull-to-refresh.

**Out of scope for Wave 2 (deferred):** Batch delete, batch move, share/export, SSE real-time sync, file upload/download, camera capture. See "Deferred" section at the bottom.

---

## Acceptance Criteria

### Browse & Navigation

- [ ] AC-002-001: `GET /api/v1/items` (no `parentId`) returns 200 with `{ items, nextCursor, hasMore }` and the UI displays root-level items on first load. — `03-items.md#GET /items`
- [ ] AC-002-002: Items are ordered folders-before-files regardless of the active sort parameter. — `002-file-folder-management-spec.md§2.4`
- [ ] AC-002-003: Tapping a folder triggers `GET /api/v1/items?parentId={id}` and the browser screen transitions to show that folder's contents. — `03-items.md#GET /items`
- [ ] AC-002-004: The back action from a nested folder returns to the parent folder's content without a full re-fetch (Room cache serves the list). — `002-file-folder-management-spec.md§2.4`
- [ ] AC-002-005: Scrolling to the end of a page with `hasMore: true` appends the next page using `nextCursor` (no duplicate items, no blank flash). — `00-overview.md#Pagination`
- [ ] AC-002-006: When `hasMore: false`, no further network calls are made and no spinner is shown after the last item. — `00-overview.md#Pagination`
- [ ] AC-002-007: A freshly created account shows an empty state UI (not a blank screen or error) when the root folder is empty. — `wave-2-file-management.md§Step 2.2`
- [ ] AC-002-008: The file browser renders a list layout when list mode is active and a grid layout when grid mode is active; toggling between them preserves the current folder and scroll position is reset. — `002-file-folder-management-spec.md§2.3`
- [ ] AC-002-009: List/grid toggle state is client-side only; the same `GET /api/v1/items` response data is used for both views. — `002-file-folder-management-spec.md§2.4`

### Folder Creation

- [ ] AC-002-010: Tapping "Create Folder" sends `POST /api/v1/items` with `{ name, type: "FOLDER", parentId: null }` (root) or `{ name, type: "FOLDER", parentId: <uuid> }` (nested) and receives 201. — `03-items.md#POST /items`
- [ ] AC-002-011: The newly created folder appears in the list immediately after the 201 response without requiring a pull-to-refresh. — `002-file-folder-management-spec.md§2.3`
- [ ] AC-002-012: The create folder dialog validates that the name is not empty before enabling the confirm button (no API call made for empty names). — `wave-2-file-management.md§Step 2.3`
- [ ] AC-002-013: Submitting a folder name that already exists in the same parent returns 409 `DUPLICATE_NAME`; the dialog shows an inline error and remains open. — `03-items.md#POST /items`
- [ ] AC-002-014: A user can create a folder at the root level and navigate into it in the same session. — `002-file-folder-management-spec.md§2.3`
- [ ] AC-002-015: A user can create a folder inside an existing folder by navigating into that folder first, then using the same create flow. — `002-file-folder-management-spec.md§2.3`

### Rename

- [ ] AC-002-020: Renaming an item sends `PATCH /api/v1/items/{id}` with `{ name: "<new>", baseVersionId: "<currentVersionId>" }` and receives 200 with an updated `ContentItemDto`. — `03-items.md#PATCH /items/{id}`
- [ ] AC-002-021: The item name updates immediately in the list (optimistic UI) as soon as the user confirms rename; if the API call fails the original name is restored and an error is shown. — `wave-2-file-management.md§Step 2.3`
- [ ] AC-002-022: Renaming a folder leaves all its contents intact; navigating into the renamed folder shows the same child items as before. — `002-file-folder-management-spec.md§2.3`
- [ ] AC-002-023: The rename dialog is prefilled with the item's current name. — `wave-2-file-management.md§Step 2.3`
- [ ] AC-002-024: Submitting a rename where the new name already exists in the same folder returns 409 `DUPLICATE_NAME`; the rename dialog shows an inline error. — `03-items.md#PATCH /items/{id}`
- [ ] AC-002-025: If the server returns 409 `VERSION_CONFLICT` (i.e., `details.currentVersionId` present), the UI displays a "file was modified elsewhere" message and does not apply the rename. — `03-items.md#PATCH /items/{id}`
- [ ] AC-002-026: If the server returns 409 `ACTIVE_UPLOAD`, the UI displays a message indicating the item cannot be renamed while an upload is in progress. — `03-items.md#PATCH /items/{id}`

### Move

- [ ] AC-002-030: Moving an item sends `PATCH /api/v1/items/{id}` with `{ parentId: "<targetFolderId>", baseVersionId: "<currentVersionId>" }` and receives 200. — `03-items.md#PATCH /items/{id}`
- [ ] AC-002-031: After a successful move, the item is removed from its original location in the UI and does not appear until the user navigates to the target folder. — `002-file-folder-management-spec.md§2.3`
- [ ] AC-002-032: Moving a folder moves all of its contents with it; navigating into the moved folder in the target location shows the same child items as before. — `002-file-folder-management-spec.md§2.3`
- [ ] AC-002-033: The move picker screen loads the folder tree lazily (a `GET /api/v1/items?parentId=<id>` is issued only when expanding a folder in the picker). — `wave-2-file-management.md§Step 2.3`
- [ ] AC-002-034: The current location of the item being moved is highlighted (or otherwise indicated) in the folder picker. — `wave-2-file-management.md§Step 2.3`
- [ ] AC-002-035: If the server returns 409 `CIRCULAR_MOVE` (moving a folder into one of its own descendants), the UI displays "Cannot move a folder into itself" and the item stays in place. — `03-items.md#PATCH /items/{id}`
- [ ] AC-002-036: If the server returns 409 `VERSION_CONFLICT` on a move, the UI displays a conflict message and does not move the item. — `03-items.md#PATCH /items/{id}`
- [ ] AC-002-037: Optimistic UI: the item is removed from the source list immediately on confirm; on API failure the item is re-inserted at its original position and an error snackbar is shown. — `wave-2-file-management.md§Step 2.3`

### Delete

- [ ] AC-002-040: Deleting an item sends `DELETE /api/v1/items/{id}` and receives 204; the item is removed from the list. — `03-items.md#DELETE /items/{id}`
- [ ] AC-002-041: The delete action is preceded by a confirmation dialog showing the item name and, for non-empty folders, a warning that all contents will also be deleted. — `wave-2-file-management.md§Step 2.3`
- [ ] AC-002-042: Cancelling the confirmation dialog leaves the item in place and makes no API call. — `wave-2-file-management.md§Step 2.3`
- [ ] AC-002-043: Deleting a folder removes the folder and all of its contents from the list; the item is inaccessible after deletion. — `002-file-folder-management-spec.md§2.3`
- [ ] AC-002-044: If `DELETE /api/v1/items/{id}` returns 404 `ITEM_NOT_FOUND`, the UI removes the item from the list anyway (it no longer exists) and does not surface an error to the user. — `03-items.md#DELETE /items/{id}`
- [ ] AC-002-045: If `PATCH /api/v1/items/{id}` returns 409 `ACTIVE_UPLOAD` in response to an implicit delete precondition (e.g., a rename-then-delete scenario), the deletion dialog shows "A file upload is in progress — cannot delete" and the delete does not proceed. — `002-file-folder-management-spec.md§2.3`

### Search

- [ ] AC-002-050: The search field debounces input by 300 ms before issuing `GET /api/v1/search?q=<term>` — no API call is made on every keystroke. — `wave-2-file-management.md§Step 2.4`
- [ ] AC-002-051: `GET /api/v1/search?q=<term>` returns 200 with `{ items, nextCursor, hasMore }` containing all items whose names contain the query; all matching results are shown. — `07-search.md`
- [ ] AC-002-052: Search results are scoped to the authenticated user's items only; items from other users are never returned. — `07-search.md`
- [ ] AC-002-053: Refining the search term (typing more characters) replaces the current results with the narrower set; stale results are not shown during the debounce window. — `002-file-folder-management-spec.md§2.3`
- [ ] AC-002-054: Scrolling to the bottom of search results with `hasMore: true` loads the next page using `nextCursor` without duplicating items. — `07-search.md`, `00-overview.md#Pagination`
- [ ] AC-002-055: Searching for a term with no matches shows an empty-state UI (not a blank screen or error message). — `002-file-folder-management-spec.md§2.3`
- [ ] AC-002-056: Clearing the search field cancels any in-flight search request and returns the user to the default browse state. — `wave-2-file-management.md§Step 2.4`
- [ ] AC-002-057: Tapping a search result navigates to the item's parent folder with the item visible (highlighted or scrolled to). — `wave-2-file-management.md§Step 2.4`

### Recents

- [ ] AC-002-060: `GET /api/v1/items/recents` (with default `limit: 20`) is called when the Recents tab is opened; the UI displays up to 20 items ordered by `updatedAt DESC`. — `03-items.md#GET /items/recents`
- [ ] AC-002-061: The recents response is a plain `ContentItemDto[]` array (not a paginated envelope); the Recents screen does not implement pagination or show a "load more" control. — `002-file-folder-management-spec.md§2.4`
- [ ] AC-002-062: Reading a file (viewing or previewing) does NOT move that file into recents; only server-side modifications update the recents list. — `002-file-folder-management-spec.md§2.4`
- [ ] AC-002-063: Tapping a recent item navigates to its parent folder with the item visible. — `wave-2-file-management.md§Step 2.4`
- [ ] AC-002-064: When there are no recently modified items the Recents screen shows an empty state (not a blank screen or error). — `wave-2-file-management.md§Step 2.4`

### Storage

- [ ] AC-002-070: `GET /api/v1/storage/usage` returns 200 with `{ totalBytes, usedBytes, versionHistoryBytes }`; the file browser displays a storage indicator showing used vs. total (e.g., "5 GB of 10 GB used"). — `08-storage.md`
- [ ] AC-002-071: Available space is computed client-side as `totalBytes - usedBytes`; the indicator reflects this value. — `08-storage.md`
- [ ] AC-002-072: The storage indicator updates after a pull-to-refresh (a fresh `GET /api/v1/storage/usage` is issued alongside the items re-fetch). — `wave-2-file-management.md§Step 2.2`
- [ ] AC-002-073: `versionHistoryBytes` is available in the domain model for future use (Wave 5 version management) but does not need to be surfaced in the Wave 2 UI. — `08-storage.md` [AMBIGUOUS: spec does not explicitly require surfacing versionHistoryBytes in any Wave 2 screen, but the field must be preserved in the domain model for downstream waves]

### Offline Behavior

- [ ] AC-002-080: When the device is offline, the file browser loads folder contents from the Room cache without issuing any network request; previously fetched folders are browsable. — `002-file-folder-management-spec.md`, CLAUDE.md §Offline
- [ ] AC-002-081: When offline, the FAB (new folder / future upload actions) is visually disabled (greyed) and tapping it produces no action. — `wave-2-file-management.md§Step 2.2`
- [ ] AC-002-082: When offline, context menu actions (rename, move, delete) are disabled; the menu items are visually greyed and do not trigger any UI flow. — `wave-2-file-management.md§Step 2.2`, CLAUDE.md §Offline
- [ ] AC-002-083: An offline indicator (banner or icon) is visible in the file browser when the device has no network connectivity. — `wave-2-file-management.md§Step 2.2`
- [ ] AC-002-084: Items cached in Room include all fields required for display (name, type, size, mimeType, parentId, updatedAt); no "N/A" or missing data is shown for cached items. — `wave-2-file-management.md§Step 2.1`
- [ ] AC-002-085: Room-cached item names are encrypted at rest; the `ItemEntity` uses the project's encrypted storage mechanism (SQLCipher/Room encryption). — CLAUDE.md §Security, `wave-2-file-management.md§Step 2.R`
- [ ] AC-002-086: When the device reconnects, a pull-to-refresh re-fetches from the API and updates the Room cache; the UI reflects the refreshed server state. — `wave-2-file-management.md§Step 2.5`
- [ ] AC-002-087: Folder structure (parent–child relationships) is navigable entirely from cache when offline; tapping a folder that was previously fetched shows its cached children. — CLAUDE.md §Offline

### Pull-to-Refresh

- [ ] AC-002-088: Pulling down on the file browser list triggers a `GET /api/v1/items?parentId=<currentFolderId>` re-fetch from the API (cursor reset to null) and a `GET /api/v1/storage/usage` re-fetch. — `wave-2-file-management.md§Step 2.5`
- [ ] AC-002-089: During a pull-to-refresh, a loading indicator is shown and the list is not blanked out; existing cached items remain visible until the response arrives. — CLAUDE.md §Reliability
- [ ] AC-002-090: If the pull-to-refresh network call fails, an actionable error message is shown (e.g., "Couldn't refresh — tap to retry") and the cached list remains visible. — CLAUDE.md §Reliability

### Error Handling

- [ ] AC-002-091: All 4xx/5xx API error responses are mapped to typed `DataError.Remote` variants and surfaced to the user with a human-readable message; no raw JSON or stack traces are shown. — CLAUDE.md §Reliability
- [ ] AC-002-092: 404 `ITEM_NOT_FOUND` on `GET /api/v1/items/{id}` shows a "Item not found" message; if triggered by navigating from an outdated cache, the UI allows the user to navigate back. — `03-items.md`
- [ ] AC-002-093: 409 `DUPLICATE_NAME` on `POST /api/v1/items` or `PATCH /api/v1/items/{id}` is displayed as an inline validation error in the dialog (not a toast), keeping the dialog open so the user can correct the name. — `03-items.md`
- [ ] AC-002-094: 409 `CIRCULAR_MOVE` is displayed as "Cannot move a folder into one of its own subfolders"; the move picker remains open. — `03-items.md`
- [ ] AC-002-095: 409 `VERSION_CONFLICT` on rename or move shows a message explaining the item was changed elsewhere; the local optimistic update is reverted. — `03-items.md`
- [ ] AC-002-096: 409 `ACTIVE_UPLOAD` on any write operation shows "An upload is in progress — this action is not available"; the operation does not proceed. — `03-items.md`
- [ ] AC-002-097: Network timeout or unreachable host during a write action (create, rename, move, delete) reverts any optimistic UI change and shows a retry-able snackbar. — CLAUDE.md §Reliability

### Performance

- [ ] AC-002-098: Scrolling through a folder containing 100+ items in both list and grid view is jank-free (no dropped frames caused by the list); `LazyColumn`/`LazyVerticalGrid` uses stable item keys. — CLAUDE.md §Performance, `wave-2-file-management.md§Step 2.R`
- [ ] AC-002-099: File/folder thumbnail placeholders (shimmer) are shown immediately while thumbnails load; there is no layout shift when a thumbnail finishes loading. — CLAUDE.md §Performance, `wave-2-file-management.md§Step 2.2`
- [ ] AC-002-100: Search results appear within a perceptible delay (≤ 500 ms after the 300 ms debounce) under normal network conditions; the debounce prevents rapid-fire API calls. — CLAUDE.md §Performance, `wave-2-file-management.md§Step 2.4`
- [ ] AC-002-101: Cursor-based pagination append does not cause a full-list recomposition; only the newly appended items are composed. — CLAUDE.md §Performance

---

## Deferred (out of scope for Wave 2)

| Feature | Wave | Spec reference |
|---|---|---|
| Batch delete (`POST /api/v1/items/batch-delete-async`) | Wave 4 | `002-file-folder-management-spec.md§2.3`, `03-items.md` |
| Batch move (`POST /api/v1/items/batch-move-async`) | Wave 4 | `002-file-folder-management-spec.md§2.3`, `03-items.md` |
| Share / export file to other apps | Wave 4 | `002-file-folder-management-spec.md§2.3` |
| SSE real-time sync (auto-refresh on `ITEM_CREATED`, `ITEM_UPDATED`, `ITEM_DELETED`) | Wave 3 | `006-multi-device-sync-spec.md` |
| File upload / download | Wave 4 | `003-upload-download-spec.md` |
| Camera capture | Wave 4 | `010-camera-access-spec.md` |
| Multi-device rename reflection (requires SSE) | Wave 3 | `002-file-folder-management-spec.md§2.3` |
