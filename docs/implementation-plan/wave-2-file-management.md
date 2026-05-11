# Wave 2 -- File Management (Spec 002)

> **⚠️ Superseded (2026-05-11)** by **R3** in `replan-2026-05-07.md` (`/items` → `/files`, `FILE` → `REGULAR`, new `sort`/`order`/`kind` filters, `baseVersionId` on PATCH/DELETE). Kept as historical record only.

**Goal:** Users can browse, create, rename, move, and delete files and folders. Search and recents surface content. Offline folder structure cached in Room. No real-time sync yet — pull-to-refresh for updates.
**Blocks:** Wave 3 (SSE connects to file repository), Wave 4 (upload needs folder selection)
**Steps:** 5 code + 1 review

---

## Step 2.1 -- File Management Domain & API (Full CRUD)

**Agents:** spec-analyzer (checklist), shared-dev (code)
**Scope:** `filemanagement/domain/`, `filemanagement/data/` (API + Room)
**Skill refs:** `kmp-feature-module`, `kmp-api-service`, `kmp-room-database`, `kmp-error-handling`
**Size:** L (~600 lines)

**Deliverables:**
- Acceptance checklist AC-002-xxx (full CRUD — read + write, excluding batch)
- `Item` domain model (id, name, type: File/Folder, parentId, size, mimeType, currentVersionId, createdAt, updatedAt)
- `FileRepository` interface:
  - **Read:** getItems(parentId, cursor), getItem(id), getRecents(limit), search(query, cursor)
  - **Write:** createFolder(name, parentId), renameItem(id, name, baseVersionId), moveItem(id, targetParentId, baseVersionId), deleteItem(id)
- `ItemsApiService` -- Ktor:
  - `GET /items` (list, cursor-paginated)
  - `GET /items/{id}` (single item)
  - `GET /items/recents` (up to 20, plain array — not paginated)
  - `GET /search` (cursor-paginated)
  - `GET /storage/usage` (totalBytes, usedBytes, versionHistoryBytes)
  - `POST /items` (create folder/file entry) → 409 DUPLICATE_NAME
  - `PATCH /items/{id}` (rename/move with OCC) → 409 DUPLICATE_NAME, CIRCULAR_MOVE, VERSION_CONFLICT, ACTIVE_UPLOAD
  - `DELETE /items/{id}` → 404 ITEM_NOT_FOUND
- `ContentItemDto` + mapper (API ↔ domain)
- `ItemEntity` Room entity + `ItemDao`:
  - Read: getByParentId, getById, getRecents, searchByName
  - Write: insert, update, deleteById, deleteByParentId, upsertAll
- `FileRepositoryImpl` -- offline-first reads (Room first, API refresh on pull-to-refresh), direct-to-API writes
- `StorageUsage` domain model + `StorageApiService` (`GET /storage/usage`)

**API:** `GET /items`, `GET /items/{id}`, `GET /items/recents`, `GET /search`, `GET /storage/usage`, `POST /items`, `PATCH /items/{id}`, `DELETE /items/{id}`

**Error handling:** 409 responses mapped to typed `DataError.Remote` variants. `ACTIVE_UPLOAD` error handled gracefully even though uploads don't exist until Wave 4 — the server enforces this constraint.

---

## Step 2.2 -- File Browser UI (Browse & Navigate)

**Agents:** designer (Figma screens), presentation-dev (code)
**Scope:** `filemanagement/presentation/browser/`
**Depends on:** Step 2.1, Step 0.7 (design system)
**Size:** M (~500 lines)

**Deliverables:**
- Design cache: `docs/design-cache/file-browser.md`
- `FileBrowserState` (items, isLoading, currentFolder, viewMode, storageUsage, isOffline, error)
- `FileBrowserAction` (NavigateToFolder, NavigateUp, ToggleViewMode, Refresh, LoadMore, OnItemClick, OnItemLongPress)
- `FileBrowserEvent` (NavigateToFileDetail, ShowError)
- `FileBrowserViewModel` -- reads from FileRepository, observes NetworkObserver for offline state
- `FileBrowserScreen` -- LazyColumn (list) / LazyVerticalGrid (grid) with:
  - Folder-first ordering (folders before files)
  - Folder navigation (tap folder → navigate in, back → navigate up)
  - Cursor-based pagination (Paging 3 or manual append)
  - Thumbnail placeholders (shimmer, no layout shift)
  - Storage usage indicator (progress bar + "X of Y used")
  - Offline indicator when disconnected
  - Empty state for new accounts
  - Pull-to-refresh (manual sync — SSE auto-refresh comes in Wave 3)
  - FAB for "New" actions (create folder — file upload added in Wave 4)
  - Context menu / long-press menu (rename, move, delete — share added in Wave 4)
  - Write actions disabled (greyed FAB, disabled context menus) when offline

---

## Step 2.3 -- File CRUD UI (Create, Rename, Move, Delete)

**Agents:** presentation-dev
**Scope:** `filemanagement/presentation/browser/` (dialogs), `filemanagement/presentation/move/`
**Depends on:** Step 2.2 (browser screen to host dialogs), Step 2.1 (write methods in repo)
**Size:** M (~450 lines)

**Deliverables:**
- `CreateFolderDialog` -- name input, validation (empty name, server returns 409 on duplicate), loading state
- `RenameDialog` -- prefilled current name, same validation
- `DeleteConfirmationDialog` -- warning text, folder-with-contents warning, confirm/cancel. 409 ACTIVE_UPLOAD → "File is uploading, cannot delete" message
- `MovePickerScreen` -- folder tree picker (lazy-loaded from repo), current location highlighted, confirm destination. 409 CIRCULAR_MOVE → "Cannot move folder into itself" message
- Wire all dialogs into `FileBrowserScreen` FAB and context menu actions
- Optimistic UI: rename/move update local state immediately, revert on API error

---

## Step 2.4 -- Search & Recents UI

**Agents:** presentation-dev
**Scope:** `filemanagement/presentation/search/`, `filemanagement/presentation/recents/`
**Depends on:** Step 2.1 (repository)
**Parallel with:** Step 2.3
**Size:** S (~350 lines)

**Deliverables:**
- `SearchState/Action/Event/ViewModel/Screen` -- debounced search (300ms), cursor-paginated results, empty state for no matches
- `RecentsState/Action/Event/ViewModel/Screen` -- up to 20 items by updatedAt DESC, plain list (no pagination)
- Navigation: Home tabs (Files, Recents) + Search accessible from top bar icon
- Tapping a search/recent result navigates to its parent folder with the item highlighted

---

## Step 2.5 -- File Management DI & Wiring

**Agents:** shared-dev, presentation-dev
**Scope:** `filemanagement/di/`
**Depends on:** Steps 2.1-2.4
**Size:** S (~200 lines)

**Deliverables:**
- `fileManagementModule` Koin module (ItemsApiService, StorageApiService, FileRepository, ItemDao, ViewModels)
- Wire into root `appModule`
- Pull-to-refresh triggers `FileRepository.refresh()` (full re-fetch from API)
- Offline state: `NetworkObserver` → `FileBrowserViewModel` disables write actions

> Note: SSE-driven auto-refresh is added in Wave 3. This step provides a working file manager with manual refresh.

---

## Step 2.R -- Wave 2 Review

**Agents:** code-reviewer, acceptance-verifier

**Architecture & code checklist:**
- [ ] Offline: folder structure served from Room, write actions disabled (not warned, disabled)
- [ ] Pagination: no blank list, seamless cursor-based append
- [ ] 100+ item scroll performance (LazyColumn with stable keys)
- [ ] Thumbnail placeholders (shimmer, no layout shift)
- [ ] Search debounce (no perceptible delay, no rapid-fire API calls)
- [ ] Full CRUD: create folder, rename, move, delete — all wired and working
- [ ] OCC: `baseVersionId` sent on rename/move, 409 VERSION_CONFLICT handled
- [ ] 409 error mapping: DUPLICATE_NAME, CIRCULAR_MOVE, ACTIVE_UPLOAD all surfaced
- [ ] Encrypted Room data for file/folder names
- [ ] AC-002-xxx (full CRUD, excluding batch + share) mapping

**Human verification checklist (ordered test script):**

> Single-device testing. Pull-to-refresh for updates.

1. **Empty state** — Fresh account, log in → file browser shows empty state + storage bar
2. **Create folder** — Tap FAB → "New Folder" → type "Work" → folder appears in list
3. **Navigate** — Tap "Work" → inside folder → create "Reports" sub-folder
4. **List/grid** — Toggle list ↔ grid → layout changes, data preserved
5. **Rename** — Long-press "Reports" → Rename → "Monthly Reports" → name updates immediately
6. **Move** — Long-press "Monthly Reports" → Move → select root → it appears at root, gone from "Work"
7. **Delete** — Long-press "Work" (empty) → Delete → confirm → gone
8. **Duplicate name** — Create "Monthly Reports" at root → 409 error message shown
9. **Search** — Tap search icon → type "Monthly" → result appears → tap → navigates to folder
10. **Empty search** — Search "zzzzz" → empty state, no error
11. **Recents** — Tap Recents tab → recently modified folders listed by date
12. **Offline browse** — Disconnect → folders still visible from Room cache → FAB disabled
13. **Pull-to-refresh** — Reconnect → pull down → list refreshes with server state
