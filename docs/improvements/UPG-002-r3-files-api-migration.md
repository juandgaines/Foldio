---
id: UPG-002
slug: r3-files-api-migration
severity: High
resolves:
related_deviations:
reported_at: 2026-05-11
---

# UPG-002 — R3 Files API Path Migration Delta

**Track:** Improvement — Retrofit (R3)
**Primary spec:** `docs/spec-sections/002-file-folder-management-spec.md` (updated 2026-05-11)
**API spec:** `docs/backend-api/03-items.md`
**Related specs:** `docs/spec-sections/014-reliability-spec.md`, `docs/spec-sections/015-security-spec.md`, `docs/spec-sections/008-offline-access-spec.md`
**Replan ref:** `docs/implementation-plan/replan-2026-05-07.md` §R3

---

## What this upgrade replaces

The original Wave 2 implementation routes all file/folder API calls to `/api/v1/items`
and encodes the file-type discriminator as `FILE`. The backend retired the `/items` path
in favour of `/files` and renamed the type value to `REGULAR`. This retrofit:

1. Renames every `/items` URL segment in `ItemsApiService` to `/files`.
2. Renames `ItemType.FILE` → `ItemType.REGULAR` in the domain, DTOs, and Room mapper,
   with a backward-compat migration for the `"FILE"` string already stored in `ItemEntity.type`.
3. Wires the three new query parameters (`sort`, `order`, `kind`) end-to-end from
   `ItemsApiService` → `FileRepository` → `FileBrowserViewModel` → `FileBrowserState` → UI.
4. Adds sort/filter top-bar UI in the Files browser (Figma `1139:1595`).
5. Completes OCC coverage: `baseVersionId` is already wired for PATCH; this upgrade
   evaluates whether DELETE also requires it (see GAP-002-001).
6. Upgrades batch operations to support both sync (≤100 items, blocking) and async
   variants, with client-side routing by selection size.
7. Reconciles the `/files/recents` response contract: the spec now documents a plain
   array; the backend doc shows `FileListDto` (paginated envelope) — see GAP-002-002.

---

## What exists today vs what UPG-002 adds

| Concern | Today (HEAD) | After UPG-002 |
|---|---|---|
| API base path | `/api/v1/items` (all calls) | `/api/v1/files` (all calls) |
| File-type enum (domain) | `ItemType { FILE, FOLDER }` | `ItemType { REGULAR, FOLDER }` |
| File-type enum (Room `type` column) | Raw string `"FILE"` or `"FOLDER"` | `"REGULAR"` or `"FOLDER"` (one-shot migration; dual-read during transition) |
| DTO type discriminator | `"FILE"` | `"REGULAR"` |
| `parseItemType` fallback | `ItemType.FILE` | `ItemType.REGULAR` |
| Sort query param | `sort` wired (name only, default) | `sort`, `order`, `kind` all wired |
| Sort/filter UI | Not present | Sort menu + kind-filter chip row in `FileBrowserScreen` top bar |
| `FileBrowserState` sort fields | Not present | `sortBy`, `sortOrder`, `kindFilter` fields added |
| `FileRepository.pagedItems` signature | `pagedItems(parentId)` | `pagedItems(parentId, sortBy, sortOrder, kindFilter)` |
| Batch ops | Not implemented (deferred in Wave 2) | Sync and async variants; routing by selection size |
| `DELETE /files/{id}` + OCC | No `baseVersionId` sent | Pending backend confirmation (GAP-002-001) |
| `CreateItemRequest.type` value | `"FOLDER"` hard-coded | `"FOLDER"` for folders; `"REGULAR"` for direct file entries (upload flow) |
| `ItemsApiService` class name | `ItemsApiService` | `FilesApiService` (rename to match path) |
| Error code mapping | `ITEM_NOT_FOUND`, `DUPLICATE_NAME`, etc. | `FILE_NOT_FOUND`, `FILE_DUPLICATE_NAME`, `FILE_VERSION_CONFLICT`, `FILE_ACTIVE_UPLOAD`, `FILE_CIRCULAR_MOVE` (spec 012 rename) |

---

## Section 1 — New Acceptance Criteria

Format: `UPG-002-NNN — <description> — Testable condition — Priority`

---

### 1.1 API Path Rename (`/items` → `/files`)

**UPG-002-001** — All `GET /api/v1/files` calls (list, recents, get-by-id, search) return
`200` with the expected response bodies. Previously `/items`; retire that path completely.
Testable: integration test against stub server verifies no request contains `/items` in the URL.
Priority: MUST

**UPG-002-002** — All write calls (`POST`, `PATCH`, `DELETE`) target `/api/v1/files` and
the service class (renamed `FilesApiService`) contains no string literal `/items`.
Testable: grep the compiled source tree confirms zero `/items` route literals remain.
Priority: MUST

**UPG-002-003** — `FilesApiService` (renamed from `ItemsApiService`) is registered in the
DI module under the new name; all injection sites resolve without build errors.
Testable: `./gradlew :composeApp:assembleDebug` passes with zero unresolved-reference errors.
Priority: MUST

**UPG-002-004** — Error-code strings in `parseConflictError` are updated from
`DUPLICATE_NAME`, `CIRCULAR_MOVE`, `ACTIVE_UPLOAD`, `VERSION_CONFLICT` to the new
prefixed values `FILE_DUPLICATE_NAME`, `FILE_CIRCULAR_MOVE`, `FILE_ACTIVE_UPLOAD`,
`FILE_VERSION_CONFLICT` as documented in `docs/backend-api/03-items.md`.
Testable: unit test feeds each new error code string into the parser and asserts the correct
`FileManagementError` variant is returned.
Priority: MUST

---

### 1.2 `FILE` → `REGULAR` Enum Rename

**UPG-002-005** — `ItemType.FILE` is renamed to `ItemType.REGULAR` in
`filemanagement/domain/Item.kt`; all call sites (`FileBrowserViewModel`,
`ItemsRemoteMediator`, `FileBrowserScreen`, etc.) compile with the new name.
Testable: `./gradlew :composeApp:assembleDebug` passes; no compile error.
Priority: MUST

**UPG-002-006** — `ContentItemDto.type` value `"REGULAR"` is deserialized correctly to
`ItemType.REGULAR` via `parseItemType`. The function `ItemType.valueOf("REGULAR")` succeeds
without falling to the catch branch.
Testable: unit test — `parseItemType("REGULAR")` returns `ItemType.REGULAR`.
Priority: MUST

**UPG-002-007** — `parseItemType` retains its dual-read capability during the transition
window: the legacy string `"FILE"` (already stored in the Room cache from Wave 2 production
data) maps to `ItemType.REGULAR` (not a crash or `UNKNOWN` state).
Testable: unit test — `parseItemType("FILE")` returns `ItemType.REGULAR` (not an exception
and not the old fallback behavior, which previously returned `ItemType.FILE`).
Priority: MUST

**UPG-002-008** — `CreateItemRequest.type` for folders remains `"FOLDER"` (unchanged). Any
site that previously passed `"FILE"` for a file entry now passes `"REGULAR"`.
Testable: unit test — `CreateItemRequest` for a file entry serializes to `"type": "REGULAR"`.
Priority: MUST

---

### 1.3 Room Migration

**UPG-002-009** — A Room database migration is provided that rewrites all existing
`ItemEntity` rows where `type = 'FILE'` to `type = 'REGULAR'`. The migration runs
automatically on app upgrade; no manual action required by the user.
Testable: migration test (using `MigrationTestHelper`) — populate the pre-migration schema
with a `"FILE"` row, run the migration, assert the row reads back as `"REGULAR"`.
Priority: MUST

**UPG-002-010** — After the migration runs, `ItemDao.pagingSource` ORDER BY clause
`CASE WHEN type='FOLDER' THEN 0 ELSE 1 END` continues to sort folders before files
because the migration only changes `"FILE"` → `"REGULAR"` (not `"FOLDER"`).
Testable: post-migration integration test — list of items with mixed types returns folders
at the top in both the migrated and freshly-inserted cases.
Priority: MUST

**UPG-002-011** — The Room schema version number is incremented, and the `FoldioDatabase`
`migrations` list includes the new migration object. The app does not `fallbackToDestructiveMigration()`.
Testable: `./gradlew :composeApp:assembleDebug` passes and `FoldioDatabase.kt` contains the migration in its builder chain.
Priority: MUST

---

### 1.4 Sort, Order, and Kind Filter Parameters

**UPG-002-012** — `FilesApiService.getItems` (renamed from `ItemsApiService`) accepts
`sort: String`, `order: String`, and `kind: String?` parameters and appends them to the
`GET /files` query string. `kind` is omitted from the query string when null.
Testable: unit test — verify `buildMap` produces the correct key/value pairs for each
valid combination; verify `kind = null` does not add a `kind` key.
Priority: MUST

**UPG-002-013** — `FileRepository.pagedItems` signature is extended to accept
`sortBy: SortBy`, `sortOrder: SortOrder`, and `kindFilter: FileKind?`. The existing
default `pagedItems(parentId)` call sites compile without change (default parameter values
or overload).
Testable: `./gradlew :composeApp:assembleDebug` passes. Unit test verifies the mediator
receives the correct string arguments derived from the enum values.
Priority: MUST

**UPG-002-014** — `SortBy` sealed class or enum with values `NAME`, `DATE`, `SIZE`, `TYPE`
is defined in `filemanagement/domain/`. `SortOrder` enum has values `ASC` and `DESC`.
`FileKind` enum has values `IMAGE`, `VIDEO`, `AUDIO`, `DOCUMENT`, `ARCHIVE`, `OTHER`.
Testable: these types exist in commonMain and are referenced by `FileBrowserState` and
`FilesApiService`.
Priority: MUST

**UPG-002-015** — `FileBrowserState` gains three new fields: `sortBy: SortBy = SortBy.NAME`,
`sortOrder: SortOrder = SortOrder.ASC`, `kindFilter: FileKind? = null`. Default values
preserve existing behavior — no change to tests that construct `FileBrowserState()`.
Testable: unit test constructs `FileBrowserState()` and asserts the three fields have their
defaults; existing tests that omit these fields compile without change.
Priority: MUST

**UPG-002-016** — When the user changes the sort or filter, `FileBrowserViewModel.onAction`
updates `_state` with the new values and re-emits `parentIdFlow` (or a new `sortFlow`) so
the `pagedItems` pipeline restarts with the new parameters.
Testable: ViewModel unit test — dispatch `FileBrowserAction.SetSort(SortBy.DATE, SortOrder.DESC)`,
assert `state.sortBy == SortBy.DATE && state.sortOrder == SortOrder.DESC` and that the paging
flow is invalidated (mediator receives new params).
Priority: MUST

**UPG-002-017** — The server-declared `sort=type` behavior (groups by FileKind in the order
IMAGE → VIDEO → AUDIO → DOCUMENT → ARCHIVE → OTHER, alphabetical within each group) is
documented in the domain layer via a code comment on `SortBy.TYPE`; no client-side resorting
is performed — the server result is displayed as received.
Testable: code review — `SortBy.TYPE` has a doc comment referencing `03-items.md`; no
client-side sort transformation exists in the mapper or ViewModel.
Priority: SHOULD

---

### 1.5 Folders-Before-Files Invariant with Server-Side Sort

**UPG-002-018** — When `sort` and `order` query params are active, the server guarantees
folders sort before files. The Room `ORDER BY CASE WHEN type='FOLDER' THEN 0 ELSE 1 END`
clause in `ItemDao.pagingSource` must still hold for cache reads (offline / back-navigation
case). After the enum rename the `CASE WHEN type='FOLDER'` comparison remains correct
because `"FOLDER"` is unchanged.
Testable: Room unit test — insert a mix of `"FOLDER"` and `"REGULAR"` rows; assert
`pagingSource` always returns folders first regardless of `name` ordering.
Priority: MUST

---

### 1.6 Sort/Filter UI in Files Browser

**UPG-002-019** — The Files browser top bar (`FileBrowserScreen`) displays a sort
control (button or icon) that opens a sort menu with the four options (Name, Date, Size,
Type) and a direction toggle (ascending/descending). The control is visible at the same
level as the view-mode toggle.
Testable: UI screenshot or inspection — sort control present in the top bar; tapping each
option updates `FileBrowserState.sortBy`.
Priority: MUST (spec §2.3 "Sort and filter")

**UPG-002-020** — The Files browser top bar displays a scrollable row of kind-filter chips
(All, Images, Videos, Documents, Audio, Archives, Other). "All" is the default (maps to
`kindFilter = null`). Selecting a kind chip sets `kindFilter` and triggers a list refresh;
only one kind can be active at a time.
Testable: UI inspection — chip row rendered; selecting "Images" sets
`FileBrowserState.kindFilter = FileKind.IMAGE`; list re-fetches from API with `kind=IMAGE`.
Priority: MUST (spec §2.3 "Sort and filter")

**UPG-002-021** — Sort and filter selections are persisted in `FileBrowserState` (not
`SavedStateHandle` or DataStore — ViewModel-scope only). Rotating the screen or leaving
and returning within the subscription timeout window restores the selections.
Testable: ViewModel retains state across configuration change (via `stateIn` + `WhileSubscribed`).
Priority: SHOULD

**UPG-002-022** — Sort and kind-filter controls are visually disabled (greyed, non-interactive)
when the device is offline (`FileBrowserState.isOffline == true`), because a parameter change
would require a network re-fetch that cannot complete.
Testable: UI test — set `isOffline = true`; assert sort and filter controls have `enabled = false`.
Priority: SHOULD (CLAUDE.md §Offline: all writes and refresh-triggering actions blocked offline)

**UPG-002-023** — The sort/filter UI components are implemented using existing DS components
where applicable (chip row, dropdown/sheet). If a new DS component is introduced for the
sort menu, it ships with a `@PreviewTest` + golden in the same PR per
`feedback_ds_component_previews_mandatory`.
Testable: PR contains `@PreviewTest` annotation on the new DS component and a golden PNG.
Priority: MUST (if new DS component introduced)

---

### 1.7 DELETE OCC (`baseVersionId`)

**UPG-002-024** — IF backend confirms `DELETE /files/{id}` accepts `baseVersionId` in the
request body: `FilesApiService.deleteItem` sends `{ "baseVersionId": "<currentVersionId>" }`
when the caller supplies a non-null version. `FileRepositoryImpl.deleteItem` passes the
item's `currentVersionId`. `FileBrowserViewModel.deleteItem` retrieves the version from
`_state.value.selectedItem.currentVersionId` and forwards it.
Testable: unit test — `deleteItem` call with a mocked API verifies the request body contains
`baseVersionId`.
Priority: MUST pending backend confirmation per INC-03; see GAP-002-001.
[PENDING CONFIRMATION — do not implement until GAP-002-001 is resolved]

**UPG-002-025** — IF DELETE OCC is implemented: a `409 FILE_VERSION_CONFLICT` response from
`DELETE /files/{id}` is surfaced to the user as "This item was changed elsewhere — please
refresh and try again." The item is NOT removed from the local cache.
Testable: unit test — mock API returns `{ "code": "FILE_VERSION_CONFLICT" }` on DELETE;
assert event channel emits `ShowError` and `itemDao.deleteById` is not called.
Priority: MUST pending GAP-002-001.
[PENDING CONFIRMATION]

---

### 1.8 Sync vs Async Batch Operations

**UPG-002-026** — `FilesApiService` exposes four batch endpoints matching
`docs/backend-api/03-items.md`:
- `POST /files/batch-delete` (sync, `204 No Content`)
- `POST /files/batch-move` (sync, `204 No Content`)
- `POST /files/batch-delete-async` (async, `202 Accepted` + `BatchDeleteAcceptedDto`)
- `POST /files/batch-move-async` (async, `202 Accepted` + `BatchMoveAcceptedDto`)

All four use `itemIds` as the request body field name (matches backend API doc; spec §2.4
uses `fileIds` — see GAP-002-003).
Testable: unit test — serialization of the request DTO produces `"itemIds"` in the JSON body.
Priority: MUST

**UPG-002-027** — The batch endpoint routing rule: selections of ≤100 items always use the
sync endpoints (`batch-delete`, `batch-move`); selections approaching or at 100 items should
default to async. Implementation note: since the API cap is 100 for both variants, use async
when `selectedCount > BATCH_SYNC_THRESHOLD` where `BATCH_SYNC_THRESHOLD` is a named constant.
Testable: unit test — verify routing logic dispatches to the correct API method for a given
selection count; the threshold constant is visible in `FileRepository` or the use-case.
Priority: MUST (spec §2.4 explicitly states "Pick by selection size")

**UPG-002-028** — For sync batch ops: the UI shows a loading state until `204` is received,
then re-fetches the affected folder (signals `_refreshSignal`). On API failure an actionable
snackbar is shown and the batch selection is preserved.
Testable: ViewModel unit test — mock sync API returns `204`; assert `_refreshSignal` emits
and selection clears. Mock returns `500`; assert selection preserved and error event emitted.
Priority: MUST

**UPG-002-029** — For async batch ops: the UI transitions to an in-progress state showing
the `operationId` and a progress indicator. The ViewModel subscribes to `OPERATION_PROGRESS`
SSE events and updates the progress count. On `OPERATION_COMPLETED` the list refreshes; on
`OPERATION_FAILED` an error is surfaced with per-item failure detail from `failedItemsDetail`.
Testable: ViewModel unit test with a fake SSE flow — inject `OPERATION_PROGRESS` events,
assert progress state updates; inject `OPERATION_COMPLETED`, assert list refresh triggered.
Priority: MUST

**UPG-002-030** — Poll endpoints (`GET /files/batch-delete-async/{operationId}`,
`GET /files/batch-move-async/{operationId}`) are implemented in `FilesApiService` as a
fallback if the SSE connection drops mid-batch. The ViewModel falls back to polling when SSE
is unavailable.
Testable: integration test — disable fake SSE; verify ViewModel polls the status endpoint
every N seconds until terminal status.
Priority: SHOULD

**UPG-002-031** — Batch requests with `itemIds` exceeding 100 entries are rejected client-side
before reaching the API, with a user-visible error ("Maximum 100 items per operation").
Testable: unit test — attempt to dispatch a batch action with 101 IDs; assert a `ShowError`
event is emitted and no API call is made.
Priority: MUST

---

### 1.9 Recents Endpoint Path

**UPG-002-032** — `GET /api/v1/files/recents` replaces `GET /api/v1/items/recents`.
The route string in `FilesApiService.getRecents` is updated to `/files/recents`.
Testable: unit test verifies the URL contains `/files/recents`.
Priority: MUST

---

## Section 2 — Regression Risk List

All 101 existing ACs from `AC-002-file-management.md` are at risk from R3 because the path
rename, enum rename, and mapper changes touch the entire data layer that every AC exercises.
The table below identifies the ACs with the highest regression surface per R3 change area
and explains what backward-compat the implementation must preserve.

### 2.1 Browse & Navigation (AC-002-001 through AC-002-009)

| AC | Regression surface | What must be preserved |
|---|---|---|
| AC-002-001 | `GET /items` → `GET /files` path rename | Response shape `{ items, nextCursor, hasMore }` unchanged; Room cache population path unchanged |
| AC-002-002 | `ItemDao.pagingSource` ORDER BY relies on `type='FOLDER'` string | After enum rename, `'FOLDER'` is still the correct literal; `'FILE'` rows become `'REGULAR'` rows which still satisfy `ELSE 1` |
| AC-002-003 | `GET /items?parentId={id}` → `GET /files?parentId={id}` | `parentId` query param name is unchanged per API doc |
| AC-002-004 | Room cache serves back-navigation list | `ItemEntity.toDomain()` must not crash on `"REGULAR"` or `"FILE"` strings post-migration |
| AC-002-005 | Cursor pagination append | `nextCursor` field name unchanged in `FileListDto`; no regression risk from path change |
| AC-002-006 | `hasMore` gate | Unchanged |
| AC-002-008 | View mode toggle | Unchanged; sort/filter fields are additive to state |
| AC-002-009 | List/grid same API call | Same data used; adding sort params does not break this |

**Risk: MEDIUM.** The path and enum rename are mechanical but touch `ItemsRemoteMediator`
which drives every paginated list. A wrong route string silently returns 404 at runtime with
Paging 3 showing a load error — no compile failure.

### 2.2 Folder Creation (AC-002-010 through AC-002-015)

| AC | Regression surface | What must be preserved |
|---|---|---|
| AC-002-010 | `POST /api/v1/items` → `POST /api/v1/files`; `type: "FOLDER"` unchanged | `CreateItemRequest.type` for folders must remain `"FOLDER"` |
| AC-002-013 | `FILE_DUPLICATE_NAME` error code (was `DUPLICATE_NAME`) | `parseConflictError` must match the new code string |

**Risk: HIGH for AC-002-013.** Error code strings changed from `DUPLICATE_NAME` to
`FILE_DUPLICATE_NAME` per the updated API doc. If `parseConflictError` is not updated, all
`409 DUPLICATE_NAME` responses silently fall through to `DataError.Remote.CONFLICT`, breaking
the inline-error dialog behavior.

### 2.3 Rename (AC-002-020 through AC-002-026)

| AC | Regression surface | What must be preserved |
|---|---|---|
| AC-002-020 | `PATCH /api/v1/items/{id}` → `PATCH /api/v1/files/{id}` | `baseVersionId` already wired in `UpdateItemRequest`; unchanged |
| AC-002-024 | `FILE_DUPLICATE_NAME` error code | Same risk as folder creation |
| AC-002-025 | `FILE_VERSION_CONFLICT` error code (was `VERSION_CONFLICT`) | `parseConflictError` must parse new code string |
| AC-002-026 | `FILE_ACTIVE_UPLOAD` error code (was `ACTIVE_UPLOAD`) | Same risk |

**Risk: HIGH.** Four error-code string literals must change in `parseConflictError`. All
error-path tests that mock the old strings (`DUPLICATE_NAME`, `VERSION_CONFLICT`,
`ACTIVE_UPLOAD`, `CIRCULAR_MOVE`) must be updated in the same commit as the string change
per Rule 11.

### 2.4 Move (AC-002-030 through AC-002-037)

| AC | Regression surface | What must be preserved |
|---|---|---|
| AC-002-030 | `PATCH /api/v1/items/{id}` → `PATCH /api/v1/files/{id}` | Identical to rename; `baseVersionId` unchanged |
| AC-002-033 | Move picker lazy loads `GET /api/v1/items?parentId` | Path must update to `/files?parentId` in `MovePickerViewModel` or whichever component issues this call |
| AC-002-035 | `FILE_CIRCULAR_MOVE` (was `CIRCULAR_MOVE`) | Must update in `parseConflictError` |
| AC-002-036 | `FILE_VERSION_CONFLICT` on move | Same as rename risk |

**Risk: HIGH for AC-002-033.** `MovePickerViewModel` issues its own `GET /items?parentId`
calls to populate the picker tree. If this VM retains the old path, the picker renders empty
silently while the main browser works correctly — a subtle split regression.

### 2.5 Delete (AC-002-040 through AC-002-045)

| AC | Regression surface | What must be preserved |
|---|---|---|
| AC-002-040 | `DELETE /api/v1/items/{id}` → `DELETE /api/v1/files/{id}` | 204 path; Room delete + remote-keys cleanup unchanged |
| AC-002-044 | 404 `FILE_NOT_FOUND` (was `ITEM_NOT_FOUND`) | Not a `parseConflictError` path; handled as `DataError.Remote.NOT_FOUND` in the status-code switch; no string change needed |
| AC-002-045 | `FILE_ACTIVE_UPLOAD` on DELETE | `parseConflictError` called for 409; must match new code string |

**Risk: MEDIUM.** 404 handling is status-code-based (not error-code-string-based), so
`FILE_NOT_FOUND` vs `ITEM_NOT_FOUND` does not affect the Kotlin code. Only `ACTIVE_UPLOAD`
→ `FILE_ACTIVE_UPLOAD` affects the 409 branch.

### 2.6 Search (AC-002-050 through AC-002-057)

| AC | Regression surface | What must be preserved |
|---|---|---|
| AC-002-051 | `GET /api/v1/search?q=<term>` | Search endpoint path is NOT under `/files` — it stays at `/search` per `07-search.md`. Confirm the search route in `ItemsApiService` is `/search`, not `/items/search`. |
| AC-002-054 | Cursor pagination in search results | `SearchPagingSource` routes to `/search`; no change needed |

**Risk: LOW.** Search path is independent of the `/items` → `/files` rename. However, the
`ContentItemDto` returned by search includes a `type` field that must now deserialize
`"REGULAR"` correctly — covered by UPG-002-006/007.

### 2.7 Recents (AC-002-060 through AC-002-064)

| AC | Regression surface | What must be preserved |
|---|---|---|
| AC-002-060 | `GET /api/v1/items/recents` → `GET /api/v1/files/recents` | Route string in `FilesApiService.getRecents` |
| AC-002-061 | Response is a plain `ContentItemDto[]` array | API doc now documents `FileListDto` (paginated envelope) for recents, but spec §2.4 says plain array — see GAP-002-002. The current `List<ContentItemDto>` deserialization must not break. |

**Risk: MEDIUM.** If the backend actually returns a paginated `FileListDto` for recents (as
the API doc shows), the current `List<ContentItemDto>` deserialization will throw a
`SerializationException` at runtime. This is a latent bug that R3 must resolve by confirming
the actual contract with the backend team.

### 2.8 Storage (AC-002-070 through AC-002-073)

**Risk: NONE.** Storage is under `/api/v1/storage/usage` — no path change in R3.
`StorageApiService` and `StorageUsageDto` are unaffected.

### 2.9 Offline Behavior (AC-002-080 through AC-002-087)

| AC | Regression surface | What must be preserved |
|---|---|---|
| AC-002-084 | Cached items display all fields | After `"FILE"` → `"REGULAR"` migration, `ItemEntity.toDomain()` must resolve the type field without a crash. The dual-read requirement in UPG-002-007 protects items cached before the migration runs but after the app is installed. |
| AC-002-085 | Room-cached items encrypted at rest | `ItemEntity.type` column now stores `"REGULAR"`; SQLCipher encryption is column-level — no behavioral change required. |
| AC-002-087 | Folder navigation from cache | `ItemDao.pagingSource` ORDER BY unchanged for `"FOLDER"` rows |

**Risk: LOW-MEDIUM.** The migration risk is the main concern: if `MigrationTestHelper` tests
are not written and the migration is wrong, `parseItemType` may fall to the catch branch for
unmigrated `"FILE"` rows. The catch branch MUST now return `ItemType.REGULAR` (not
`ItemType.FILE`) per UPG-002-007.

### 2.10 Pull-to-Refresh (AC-002-088 through AC-002-090)

**Risk: LOW.** `Refresh` action triggers `_refreshSignal` and `loadStorageUsage()`. Both
are unaffected by the path rename as long as the mediator receives the updated route. The
mediator's `load(REFRESH)` method calls `itemsApiService.getItems(...)` — this must now
call `filesApiService.getItems(...)`.

### 2.11 Error Handling (AC-002-091 through AC-002-097)

| AC | Regression surface | What must be preserved |
|---|---|---|
| AC-002-091 | All 4xx/5xx mapped to typed `DataError.Remote` | Status-code-based mapping in `deleteItem` switch is unaffected by the rename |
| AC-002-092 | 404 shows "Item not found" copy | Copy may need updating to "File not found" to match renamed type |
| AC-002-093 | `FILE_DUPLICATE_NAME` inline dialog error | High-risk string change |
| AC-002-094 | `FILE_CIRCULAR_MOVE` copy | High-risk string change |
| AC-002-095 | `FILE_VERSION_CONFLICT` message | High-risk string change |
| AC-002-096 | `FILE_ACTIVE_UPLOAD` message | High-risk string change |

**Risk: HIGH.** All four conflict-error display paths depend on `parseConflictError`
matching the correct new error code strings. Regression appears as a generic "Operation
failed" snackbar instead of the specific inline dialog error.

### 2.12 Performance (AC-002-098 through AC-002-101)

**Risk: NONE.** Performance criteria are independent of URL path or enum values.
The `ORDER BY` clause in `ItemDao` retains its folder-first guarantee after the migration.

---

## Section 3 — Agent Scope Declaration

### `shared-dev` — Data layer (all commonMain, no platform actuals)

**Scope:**
- Rename `ItemsApiService` → `FilesApiService`; update all six route strings from `/items` to `/files`
- Update `parseConflictError` with the five new error code strings
- Add `SortBy`, `SortOrder`, `FileKind` domain enums in `filemanagement/domain/`
- Update `FilesApiService.getItems` signature with `sort`, `order`, `kind` params
- Update `FileRepository` interface and `FileRepositoryImpl.pagedItems` signature
- Add `BatchDeleteRequest`, `BatchMoveRequest`, `BatchDeleteAcceptedDto`, `BatchMoveAcceptedDto`,
  `BatchDeleteStatusDto`, `BatchMoveStatusDto` DTOs; add four batch methods to `FilesApiService`
  and `FileRepositoryImpl`
- Rename `ItemType.FILE` → `ItemType.REGULAR` in `Item.kt`
- Update `parseItemType` fallback from `ItemType.FILE` to `ItemType.REGULAR`; add `"FILE"` → `REGULAR` dual-read
- Write Room schema migration (version bump + `ALTER` / `UPDATE` SQL); add migration to `FoldioDatabase`
- Update `ItemDao.pagingSource` signature to accept sort parameters (or create a new overload);
  the ORDER BY must encode the server-sort contract for the offline/cached case
- Update `ItemsRemoteMediator` → `FilesRemoteMediator` (rename + pass sort/kind params to `FilesApiService.getItems`)
- Update DI module registrations (`FilesApiService`, `FileRepositoryImpl`, mediator factory)
- Update all tests that mock `/items` routes or the old error-code strings IN THE SAME COMMIT

**Justification:** All changes are in `commonMain` data/domain layers. No `expect/actual`
required — the path and enum changes have no platform-specific behavior. This agent owns the
data contract surface.

### `presentation-dev` — UI layer (commonMain presentation)

**Scope:**
- Add `sortBy: SortBy`, `sortOrder: SortOrder`, `kindFilter: FileKind?` fields to `FileBrowserState`
- Add `FileBrowserAction.SetSort`, `FileBrowserAction.SetKindFilter` action variants
- Update `FileBrowserViewModel.onAction` to handle the new actions and trigger paging restart
- Wire `pagedItems` to observe `sortBy`/`sortOrder`/`kindFilter` via `combine` or a new `sortFlow`
- Add sort menu and kind-filter chip row to `FileBrowserScreen` top bar (Figma `1139:1595`)
- Update `FileBrowserViewModel.deleteItem` to pass `selectedItem?.currentVersionId` to
  `fileRepository.deleteItem` once GAP-002-001 is resolved
- Update `MovePickerViewModel` (or whichever component issues `GET /items?parentId` for the
  picker tree) to use the renamed `FilesApiService` / `FileRepository` method
- Handle `FileBrowserViewModel` batch-op actions: selection mode toggle, batch-delete trigger,
  batch-move trigger, async progress state management
- Add batch selection UI to `FileBrowserScreen` (checkbox mode, bottom action bar)
- Disable sort/filter controls when `isOffline == true`

**Justification:** All presentation changes are in `commonMain/presentation`; no
platform-specific Compose differences exist between Android and iOS for these controls. This
agent reads the design cache for Figma `1139:1595` before implementing the sort/filter UI.

### `designer` — Phase 6 audit

**Scope:**
- Re-fetch `1139:1595` (Files browsing) via Figma MCP to verify the sort/filter top-bar design
  against the running implementation golden screenshots
- Confirm the chip row layout, sort menu affordance, and sort direction toggle match Figma
- Flag any pixel-level discrepancy to the fix loop before Phase 7 (acceptance-verifier)

**Justification:** Sort/filter UI is new in R3 — no prior golden exists. The designer must
produce a fresh design-cache entry and audit the implemented screen against it. This is a
Phase 6 gate, not Phase 3.

### `android-dev` / `ios-dev` — Not required

R3 introduces no `expect/actual` surface. The renamed service, new enums, Room migration,
and sort/filter ViewModel are all in `commonMain`. The batch-op async flow uses SSE events
already handled by the cross-platform SSE client from Wave 3.

---

## Section 4 — Deviation Resolution

No existing `DEV-NNN` entries in `docs/deviations/wave-1-auth-deviations.md` are closed
by R3. Those deviations (DEV-003, DEV-005, DEV-006, DEV-007) are auth-layer concerns
unrelated to file management.

R3 itself does not introduce a new `DEV-NNN` at this time (per Rule 9 — escalation required
before a new deviation can be registered). If GAP-002-001 (DELETE OCC) remains unresolved
after Phase 3, a deviation `DEV-R3-001` should be raised for explicit approval before the
feature ships. See GAP-002-001 below.

---

## Section 5 — GAPs

> **Resolutions (2026-05-11, user-approved):**
> - **GAP-002-001** → **DEFER + deviation `DEV-R3-001`**. User confirmed against backend main: `DELETE /api/v1/files/{id}` does NOT accept `baseVersionId` — only PATCH enforces OCC (spec 016 scope). Drop UPG-002-024 and UPG-002-025 from PR2 scope. Document deviation in `docs/deviations/DEV-R3-001-delete-no-occ.md`.
> - **GAP-002-002 / GAP-002-003 / GAP-002-004** → **API doc wins**. Update spec 002 in the same PR1 as the code rename (per "fold into R3 PR1"). Code implementation matches API doc on wire-level details:
>   - Recents = paginated `FileListDto` (update `FilesApiService.getRecents` to deserialize the envelope and extract `items`; pagination not exposed to UI unless spec adds it later)
>   - Batch body field = `itemIds`
>   - Sync batch response = `204 No Content` (Unit body)

### GAP-002-001 — DELETE OCC: does `DELETE /files/{id}` accept `baseVersionId`? [RESOLVED — DEFER]

**Severity:** MEDIUM-HIGH (OCC completeness)
**Source:** `docs/spec-sections/002-file-folder-management-spec.md §2.4` states:
> "DELETE `/api/v1/files/{id}` likewise requires `baseVersionId` (R3 — pending backend
> confirmation, see `docs/backend-api/03-items.md` and replan §R3)."

**Observation:** `docs/backend-api/03-items.md` lines 137–149 document `DELETE /files/{id}`
with no mention of a request body, no `baseVersionId` field, and no `409 FILE_VERSION_CONFLICT`
error code in the DELETE error table. The PATCH section (lines 104–133) explicitly documents
`baseVersionId` and `FILE_VERSION_CONFLICT`. DELETE does not.

**Resolution path:**
- (a) Confirm with the backend team whether `DELETE /files/{id}` accepts a request body
  containing `baseVersionId`. REST semantics allow a body on DELETE but it is uncommon and
  some HTTP proxies strip it.
- (b) If confirmed: implement UPG-002-024 and UPG-002-025 in PR2.
- (c) If not confirmed by the time Phase 3 begins: implement PR2 without DELETE OCC; add
  deviation record `docs/deviations/DEV-R3-001-delete-occ-pending.md` documenting that
  delete is not OCC-protected, with the approval record. Do not implement on speculation.

### GAP-002-002 — Recents response shape: plain array vs paginated envelope

**Severity:** HIGH (runtime deserialization failure)
**Source:** `docs/spec-sections/002-file-folder-management-spec.md §2.4` states:
> "`GET /api/v1/files/recents` returns a plain `ContentItemDto[]` array (not a paginated
> envelope). There is no cursor or `hasMore` field."

**Observation:** `docs/backend-api/03-items.md` lines 153–168 document
`GET /files/recents` as returning `FileListDto` — "same shape as `GET /files`" — which
is a paginated envelope `{ items: [...], nextCursor, hasMore }`. This directly contradicts
the spec.

The current implementation in `FilesApiService.getRecents` deserializes to `List<ContentItemDto>`
(matching the spec). If the backend actually returns `FileListDto`, this call will throw a
`SerializationException` at runtime.

**Resolution path:**
- Confirm the actual response shape with the backend team before R3 Phase 3.
- If the backend returns `FileListDto`: update `getRecents` to deserialize `FileListDto`
  and extract `items`; update AC-002-061 to reflect the paginated shape; note whether
  pagination should be implemented for recents.
- If the backend returns a plain array (matching spec): add a note to `03-items.md` that the
  recents response is a plain array (document the discrepancy as a backend doc bug).

### GAP-002-003 — Batch request body field: `fileIds` (spec) vs `itemIds` (API doc)

**Severity:** HIGH (request serialization mismatch)
**Source:** `docs/spec-sections/002-file-folder-management-spec.md §2.4` uses `fileIds`:
> `POST /api/v1/files/batch-delete { fileIds }` → `200 { results }`

**Observation:** `docs/backend-api/03-items.md` lines 182, 199 use `itemIds`:
```json
{ "itemIds": ["uuid-1", "uuid-2"] }
```

**Resolution path:**
- Confirm the actual JSON field name with the backend team.
- The API doc is the more detailed source and was authored alongside the endpoint; `itemIds`
  is the likely correct value. Implement `BatchDeleteRequest(val itemIds: List<String>)` using
  the API-doc field name, and flag the spec wording as a documentation error.
- If the spec is authoritative: use `fileIds`.
- This must be resolved before PR2 is written. UPG-002-026 is written assuming `itemIds` pending confirmation.

### GAP-002-004 — Sync batch response shape: `204 No Content` (API doc) vs `200 { results }` (spec)

**Severity:** MEDIUM
**Source:** `docs/spec-sections/002-file-folder-management-spec.md §2.4` documents sync variants as:
> `POST /api/v1/files/batch-delete { fileIds }` → `200 { results }`

**Observation:** `docs/backend-api/03-items.md` lines 177–203 document sync batch delete as
`204 No Content` with no response body, and sync batch move similarly as `204 No Content`.

**Resolution path:**
- If the backend returns `204`: deserialize as `Unit` / empty body; no `results` map to parse.
  This is what the current `deleteItem` pattern uses and is consistent with the single-delete
  contract.
- Implement assuming `204 No Content` (matches the single-delete convention and is more
  REST-idiomatic). Document the spec wording as a documentation error in the commit message.

---

## Section 6 — Stack Split Recommendation

Per `feedback_stacked_prs.md` the cap is ~400 LOC per reviewable PR. R3 is estimated at
700–900 LOC across the data and presentation layers and must be split.

### PR1 — Data-layer mechanical rename (pure data-layer pass)

**Scope:**
- Rename `ItemsApiService` → `FilesApiService`; update all six route strings
- Rename `ItemType.FILE` → `ItemType.REGULAR`; update `parseItemType` fallback and dual-read
- Update `parseConflictError` with five new error code strings
- Write Room schema migration; increment DB version; add to `FoldioDatabase` builder
- Update `ItemsRemoteMediator` → `FilesRemoteMediator` (rename + method rename)
- Update DI module registrations
- Update all tests that hardcode `/items` route strings or old error-code strings
  (same commit, per Rule 11)

**Build gate:** `./gradlew :composeApp:assembleDebug` passes. All pre-existing tests green.
No new user-visible behavior — the app behaves identically to HEAD; only the wire path changes.

**Estimated LOC:** ~250–300 (route strings, enum rename, error strings, migration, DI update,
test updates are mostly find-and-replace with a small migration class added).

**ACs satisfied:** UPG-002-001 through UPG-002-011, UPG-002-032.

### PR2 — Sort/filter end-to-end + batch ops + DELETE OCC + sort/filter UI

**Scope:**
- Add `SortBy`, `SortOrder`, `FileKind` domain enums
- Extend `FilesApiService.getItems` with `sort`, `order`, `kind` params
- Extend `FileRepository.pagedItems` signature; update `FileRepositoryImpl` and mediator
- Add `FileBrowserState` sort/filter fields; add `FileBrowserAction` sort/filter variants
- Wire sort/filter through `FileBrowserViewModel` (new `sortFlow` + `flatMapLatest`)
- Add sort menu + kind-filter chip row to `FileBrowserScreen` top bar (Figma `1139:1595`)
- Disable sort/filter when offline
- Add four batch service methods + DTOs; add batch routing logic to repository
- Add batch selection UI + ViewModel actions
- Implement DELETE OCC (UPG-002-024, UPG-002-025) if GAP-002-001 resolved before PR2 starts;
  otherwise omit and track as deviation

**Build gate:** `./gradlew :composeApp:assembleDebug` passes. Designer audit of sort/filter
UI against Figma `1139:1595` before merge (Phase 6).

**Estimated LOC:** ~450–550 (new enums ~30, API service extensions ~40, state/action ~50,
VM wiring ~80, UI components ~150, batch DTOs + service + VM ~200).
If LOC approaches 600: split PR2 into PR2a (sort/filter end-to-end, no batch) and PR2b (batch ops).

**ACs satisfied:** UPG-002-012 through UPG-002-031 (minus DELETE OCC ACs if GAP-002-001 unresolved).

---

*Document produced by spec-analyzer on 2026-05-11 from R3 scope in `replan-2026-05-07.md`,
updated spec `002-file-folder-management-spec.md`, API doc `03-items.md`, and
HEAD source at `composeApp/src/commonMain/kotlin/com/plcoding/foldio/filemanagement/`.*
