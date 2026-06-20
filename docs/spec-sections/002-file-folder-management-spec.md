# 2. File & Folder Management

> **Note (2026-05-11):** Migrated from `/items` → `/files` (and `FILE` enum → `REGULAR`) per R3 in `docs/implementation-plan/replan-2026-05-07.md`. This section now reflects the new API surface.

## 2.1 Overview

**Problem statement**
Files are only useful if users can organize, find, and act on them quickly. The core management surface — browsing, creating folders, renaming, moving, deleting, and searching — must be reliable and fast. If any of these operations feel slow or produce unexpected results, trust in the app as a storage product is broken.

**Goals**
- Full CRUD on files and folders
- Batch operations for move and delete
- List and grid view toggle
- Search by name
- Surface recently modified files
- Communicate available account storage

**Out of scope**
- Sorting by criteria other than name, date, size, and type
- Folder sharing or collaboration
- Tagging or metadata beyond file name and type

---

## 2.2 Behavioral Requirements

> **Why this matters:** This is the surface users interact with most. Slow or broken file operations — a rename that doesn't stick, a search that misses obvious results, a move that corrupts the folder structure — erode confidence faster than any other kind of bug in a storage app.

- The system must allow users to create folders at the root level and inside existing folders
- The system must allow users to rename any file or folder they own
- The system must allow users to move a file or folder to a different location in their hierarchy
- The system must allow users to delete files and folders, including folders with contents
- The system must allow users to select multiple files and folders simultaneously and apply a batch delete or batch move to the entire selection
- The system must allow users to switch between a list view and a grid view at any time
- The system must allow users to search for files and folders by name
- The system must communicate the maximum available storage for the user's account
- The system must surface recently modified files so users can return to recent work without manual navigation
- The system must allow users to share or export any file to other apps on the device. **Shipped via two paths:** (1) **export** — "Save to…" via the SAF document picker (`OnDownloadClick` → SAF export, single-file); (2) **open in another app** — the "Open with" external-edit flow (`externaledit/`, ADR-020/030). A dedicated system **share sheet** (`ACTION_SEND` / `UIActivityViewController`) is not implemented; export + open-with cover the requirement in v1.

---

## 2.3 Acceptance Checklist

**Folder creation**
- [ ] A user can create a folder at the root level and navigate into it
- [ ] A user can create a folder inside an existing folder

**Rename**
- [ ] Renaming a file updates the name immediately in the file list without a full refresh
- [ ] Renaming a folder leaves all its contents intact under the new name
- [ ] A rename is reflected on all other logged-in devices

**Move**
- [ ] Moving a file to another folder removes it from the original location and places it in the target
- [ ] Moving a folder moves all of its contents with it

**Delete**
- [ ] Deleting a file removes it from the list and makes it inaccessible
- [ ] Deleting a folder removes the folder and all of its contents
- [ ] Attempting to delete a folder that contains an active upload shows a warning; the delete does not proceed

**Batch operations**
- [ ] Selecting multiple files and applying a batch move places all of them in the target folder and removes them from the original location
- [ ] Selecting multiple items (files and folders mixed) and applying a batch delete removes all of them

**List and grid view**
- [ ] Switching from list view to grid view presents files in a grid layout
- [ ] Switching back to list view presents files in a list layout

**Search**
- [ ] Searching for a term that matches multiple filenames returns all matching results
- [ ] Refining the search term narrows results to only the files that match
- [ ] Searching for a term with no matches shows an empty state with no error

**Sort and filter**
- [ ] A user can sort the browser by name, date, size, or type and toggle ascending/descending
- [ ] A user can filter the browser by `FileKind` (e.g., IMAGE, DOCUMENT, VIDEO)
- [ ] Folders sort before files regardless of the active sort parameter

**Storage and recents**
- [ ] The user's available account storage is visible and accurately reflects current usage
- [ ] Recently modified files are surfaced without requiring the user to navigate to their original folder

**Share / export** *(via SAF export + "Open with" — no dedicated share sheet in v1, see §2.2)*
- [ ] A user can export a file to device storage via the SAF "Save to…" picker
- [ ] A user can open a file in another installed app via "Open with" (external edit)
- [ ] The file opens correctly in the receiving app

---

## 2.4 Implementation Notes

**Unified content item model**

Folders and files share a single entity (`ContentItem`) and a single API base path:
`/api/v1/files`. There are no separate `/folders` or `/items` endpoints (the legacy
`/items` path is retired — see R3 in `replan-2026-05-07.md`). Both types are
returned in the same list, always ordered folders-before-files regardless of sort parameter.
The file type enum is `REGULAR` (legacy `FILE` is retired); folders use `FOLDER`.
Response shape: `{ items: [...], nextCursor, hasMore }`.

**Sort, order, and kind filter**

`GET /api/v1/files` accepts three query parameters:
- `sort = name | date | size | type` (default `name`)
- `order = asc | desc` (default `asc`)
- `kind = <FileKind>` — optional filter on the typed file kind (IMAGE, DOCUMENT, VIDEO, etc.). Omit to return all.

Folders always sort before files regardless of `sort` / `order`.

**List/grid view** is client-side only — the server returns the same data regardless.

**Recents** are ordered by `updatedAt DESC` (server-side, modification-only — no
write-on-read). Reading a file does not move it into recents. Maximum 20 items.
`GET /api/v1/files/recents` returns a paginated `FileListDto` envelope (same shape as
`GET /files`: `{ items, nextCursor, hasMore }`). The client extracts `items` for the
recents list; pagination is not exposed to the UI in this iteration. See
`docs/backend-api/03-items.md`.

**Optimistic concurrency on writes**

`PATCH /api/v1/files/{id}` requires `baseVersionId` in the request body to enforce OCC;
conflicts return `409 FILE_VERSION_CONFLICT`.
`DELETE /api/v1/files/{id}` does **not** enforce OCC — the backend accepts no `baseVersionId`
on delete, so deletes are last-write-wins. Only PATCH is OCC-guarded. (Backend-confirmed; the
earlier "pending backend confirmation" note is resolved — see
`docs/deviations/DEV-R3-001-delete-no-occ.md`.) `FileRepository.deleteItem(id)` takes no
version argument accordingly.

**Batch operations**

Batch endpoints support both synchronous (≤100 items, blocking) and asynchronous variants.
Request body field is `itemIds` (per `docs/backend-api/03-items.md`); sync variants return
`204 No Content` (no response body):
- Sync: `POST /api/v1/files/batch-delete { itemIds }` → `204 No Content`
- Sync: `POST /api/v1/files/batch-move { itemIds, targetParentId }` → `204 No Content`
- Async: `POST /api/v1/files/batch-delete-async { itemIds }` → `202 { operationId, ... }`
- Async: `POST /api/v1/files/batch-move-async { itemIds, targetParentId }` → `202 { operationId, ... }`

SSE events during async operations: `OPERATION_PROGRESS`, `OPERATION_COMPLETED`,
`OPERATION_FAILED`. Poll `GET /api/v1/files/batch-{type}-async/{operationId}` for status.

**Storage breakdown**

`GET /api/v1/storage/usage` returns cloud values only: `{ totalBytes, usedBytes, versionHistoryBytes }`.
On-device cache, upload queue size, and available device storage are computed locally by the client.

---

---

---
