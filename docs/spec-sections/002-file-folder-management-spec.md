# 2. File & Folder Management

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
- Sorting by criteria other than name, date, and size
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
- The system must allow users to share or export any file to other apps installed on the device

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

**Storage and recents**
- [ ] The user's available account storage is visible and accurately reflects current usage
- [ ] Recently modified files are surfaced without requiring the user to navigate to their original folder

**Share / export**
- [ ] A user can share a file to another app installed on the device
- [ ] The file opens correctly in the receiving app

---

## 2.4 Implementation Notes

**Unified content item model**

Folders and files share a single entity (`ContentItem`) and a single API base path:
`/api/v1/items`. There are no separate `/folders` or `/files` endpoints. Both types are
returned in the same list, always ordered folders-before-files regardless of sort parameter.
Response shape: `{ items: [...], nextCursor, hasMore }`.

**List/grid view** is client-side only — the server returns the same data regardless.

**Recents** are ordered by `updatedAt DESC` (server-side, modification-only — no
write-on-read). Reading a file does not move it into recents. Maximum 20 items.

**Batch operations — sync vs async**

For small selections, use synchronous variants (204 on completion):
- `POST /api/v1/items/batch-delete { itemIds }`
- `POST /api/v1/items/batch-move { itemIds, targetParentId }`

For large selections (e.g. moving a folder with hundreds of children), use async variants
that return immediately with HTTP 202 and stream progress via SSE:
- `POST /api/v1/items/batch-delete-async` → `202 { operationId }`
- `POST /api/v1/items/batch-move-async` → `202 { operationId }`

SSE events during async operations: `OPERATION_PROGRESS`, `OPERATION_COMPLETED`,
`OPERATION_FAILED`. Poll `GET /api/v1/items/batch-{type}-async/{operationId}` for status.

**Storage breakdown**

`GET /api/v1/storage/usage` returns cloud values only: `{ totalBytes, usedBytes, versionHistoryBytes }`.
On-device cache, upload queue size, and available device storage are computed locally by the client.

---

---

---
