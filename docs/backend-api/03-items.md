# Files & Folders

> Note: the API path is `/api/v1/files` — the legacy `/items` path was retired in spec 012. The DTO type discriminator (`FileType`) uses `FOLDER | REGULAR` (was `FOLDER | FILE`).

All endpoints in this section live under `/api/v1/files` and require authentication.

## GET `/files`

List items in a folder (or in root if no `parentId`). Cursor-based pagination.

- **Auth:** Required
- **Status:** `200 OK`

**Query parameters:**

| Param | Type | Default | Description |
|-------|------|---------|-------------|
| `parentId` | UUID | — | Filter by parent folder. Omit for root. |
| `cursor` | String | — | Opaque cursor from a previous response. |
| `limit` | Int | `50` | Page size. |
| `sort` | `name` \| `date` \| `size` \| `type` | `name` | Secondary sort key. **Folders always sort before files**, regardless. |
| `order` | `asc` \| `desc` | varies by `sort` | Defaults: `name=asc`, `date=desc`, `size=desc`, `type=asc`. |
| `kind` | `IMAGE` \| `VIDEO` \| `AUDIO` \| `DOCUMENT` \| `ARCHIVE` \| `OTHER` | — | Filter to a single `FileKind`. Excludes folders by definition. |

`sort=type` groups regular files by `FileKind` (IMAGE → VIDEO → AUDIO → DOCUMENT → ARCHIVE → OTHER) with alphabetical ordering by `name` within each group.

**Response:** `FileListDto`

```json
{
  "items": [
    {
      "id": "uuid",
      "type": "REGULAR",
      "name": "report.pdf",
      "parentId": "uuid",
      "mimeType": "application/pdf",
      "sizeBytes": 52428872,
      "currentVersionId": "uuid",
      "createdAt": "2026-05-07T10:00:00Z",
      "updatedAt": "2026-05-07T10:00:00Z"
    }
  ],
  "nextCursor": "opaque-cursor",
  "hasMore": true
}
```

> List endpoints return `FileDto` without ZK fields (`plaintextSize`, `chunkSize`, `chunkCount`). Use `GET /files/{id}` to fetch them.

**Errors:**

- `400 INVALID_LIST_PARAM` — bad `sort`, `order`, or `kind` value. `details: { "parameter": "<name>" }`.

---

## POST `/files`

Create a new file entry or folder.

- **Auth:** Required
- **Status:** `201 Created`

**Request:**

```json
{
  "name": "My Folder",
  "type": "FOLDER",
  "parentId": null
}
```

| Field | Notes |
|------|------|
| `type` | `FOLDER` or `REGULAR` |
| `parentId` | `null` ⇒ root |

**Response:** [`FileDto`](00-overview.md#filedto)

**Errors:**

- `409 FILE_DUPLICATE_NAME` — name already exists in `parentId`.

**SSE event:** `ITEM_CREATED`

---

## GET `/files/{id}`

Get a single item by ID. **This endpoint populates ZK fields** (`plaintextSize`, `chunkSize`, `chunkCount`) for `REGULAR` items.

- **Auth:** Required
- **Status:** `200 OK`

**Response:** [`FileDto`](00-overview.md#filedto) — full shape with ZK metadata.

**Errors:**

- `404 FILE_NOT_FOUND` — item missing or not owned by user.

---

## PATCH `/files/{id}`

Rename or move an item. Supports optimistic concurrency via `baseVersionId`.

- **Auth:** Required
- **Status:** `200 OK`

**Request:**

```json
{
  "name": "Renamed.pdf",
  "parentId": "new-folder-uuid",
  "baseVersionId": "version-uuid-for-occ"
}
```

All fields are optional. Provide at least one of `name`/`parentId`. If supplied, `baseVersionId` must match the item's current version — on mismatch the server returns `409 FILE_VERSION_CONFLICT`.

**Response:** [`FileDto`](00-overview.md#filedto)

**Errors:**

- `404 FILE_NOT_FOUND`
- `409 FILE_DUPLICATE_NAME`
- `409 FILE_CIRCULAR_MOVE` — moving a folder into its own descendant.
- `409 FILE_VERSION_CONFLICT` — `details: { "currentVersionId": "..." }`.
- `409 FILE_ACTIVE_UPLOAD` — an upload session for this item is in progress.

**SSE event:** `ITEM_UPDATED`

---

## DELETE `/files/{id}`

Delete an item. For folders, the entire subtree (including all files, all versions, all S3 objects) is removed.

- **Auth:** Required
- **Status:** `204 No Content`

**Errors:**

- `404 FILE_NOT_FOUND`
- `409 FILE_ACTIVE_UPLOAD` — folder contains an active upload session.

**SSE event:** `ITEM_DELETED` (one per affected file).

---

## GET `/files/recents`

Recently accessed/modified items. Cursor-based pagination.

- **Auth:** Required
- **Status:** `200 OK`

**Query:**

| Param | Type | Default |
|------|------|---------|
| `cursor` | String | — |
| `limit` | Int | `20` |

**Response:** `FileListDto` (same shape as `GET /files`).

---

## Batch operations

Foldio supports two flavours: **synchronous** (blocking, no operationId) for small batches, and **asynchronous** (returns operationId; status polled separately) for large batches. The async variant emits SSE progress.

`itemIds` is capped at 100 entries per request for both flavours.

### POST `/files/batch-delete` (sync)

- **Auth:** Required
- **Status:** `204 No Content`

**Request:**

```json
{ "itemIds": ["uuid-1", "uuid-2"] }
```

**SSE events:** `ITEM_DELETED` per item.

---

### POST `/files/batch-move` (sync)

- **Auth:** Required
- **Status:** `204 No Content`

**Request:**

```json
{ "itemIds": ["uuid-1"], "targetParentId": "uuid-or-null" }
```

**SSE events:** `ITEM_UPDATED` per item.

---

### POST `/files/batch-delete-async`

Start an async batch delete. Returns an operationId for polling.

- **Auth:** Required
- **Status:** `202 Accepted`

**Request:** same as sync.

**Response:** `BatchDeleteAcceptedDto`

```json
{
  "operationId": "uuid",
  "status": "IN_PROGRESS",
  "totalItems": 50,
  "createdAt": "2026-05-07T10:00:00Z"
}
```

**SSE events:** `OPERATION_PROGRESS` per item; `ITEM_DELETED` per success; `ITEM_OPERATION_FAILED` per failure (with typed `errorCode`); terminates with `OPERATION_COMPLETED` (all succeeded) or `OPERATION_FAILED` (preconditions or partial failures). See [SSE Events](05-sse-events.md).

---

### POST `/files/batch-move-async`

- **Auth:** Required
- **Status:** `202 Accepted`

**Request:** same as sync.

**Response:** `BatchMoveAcceptedDto`

```json
{
  "operationId": "uuid",
  "status": "IN_PROGRESS",
  "totalItems": 50,
  "targetParentId": "uuid-or-null",
  "createdAt": "2026-05-07T10:00:00Z"
}
```

**SSE events:** as for batch-delete-async, with `ITEM_UPDATED` instead of `ITEM_DELETED`.

---

### GET `/files/batch-delete-async/{operationId}`

Poll batch-delete progress.

- **Auth:** Required
- **Status:** `200 OK`

**Response:** `BatchDeleteStatusDto`

```json
{
  "operationId": "uuid",
  "status": "IN_PROGRESS",
  "totalItems": 50,
  "processedItems": 25,
  "failedItems": 0,
  "createdAt": "2026-05-07T10:00:00Z",
  "completedAt": null,
  "failureKind": null,
  "errorCode": null,
  "failedItemsDetail": []
}
```

| Field | Notes |
|------|------|
| `status` | `IN_PROGRESS` \| `COMPLETED` \| `FAILED` |
| `failureKind` | `PRECONDITION` (rejected before the loop) or `PARTIAL` (loop ran, some failed). `null` until terminal. |
| `errorCode` | Set when `failureKind = PRECONDITION`; `null` for partial failures (per-item codes ride on `failedItemsDetail`). |
| `failedItemsDetail` | Per-item failures (durable per spec 010). Each entry: `{ itemId, errorCode, name }`. |

**Errors:** `404 OPERATION_NOT_FOUND`.

---

### GET `/files/batch-move-async/{operationId}`

Same as the delete poll but returns `BatchMoveStatusDto` which includes the `targetParentId` field:

```json
{
  "operationId": "uuid",
  "status": "COMPLETED",
  "totalItems": 50,
  "processedItems": 50,
  "failedItems": 0,
  "targetParentId": "uuid-or-null",
  "createdAt": "2026-05-07T10:00:00Z",
  "completedAt": "2026-05-07T10:05:00Z",
  "failureKind": null,
  "errorCode": null,
  "failedItemsDetail": []
}
```

> A flat list of every async operation (across types) is also available at [`GET /operations`](11-operations.md).

---

## POST `/files/{sourceFileId}/copy`

Duplicate a file or folder. **Dual-mode** under a single endpoint:

- If `{sourceFileId}` is a **FILE**, the server runs synchronously and returns **`200 OK`**.
- If `{sourceFileId}` is a **FOLDER**, the server kicks off an async operation and returns **`202 Accepted`** with an `operationId` for polling.

Under per-version DEK (spec 019 / ADR-023), the server byte-copies ciphertext + `wrappedDek` from the source version into the destination's first version row. No client re-encryption. Plaintext of the copy is bit-identical to the source by construction.

- **Auth:** Required
- **Statuses:** `200 OK` (FILE source) · `202 Accepted` (FOLDER source)

**Request:** `CopyFileRequest`

```json
{
  "sourceVersionId": "uuid | null",
  "parentId": "uuid | null",
  "name": "string | null",
  "deviceName": "string | null"
}
```

| Field | Required | Notes |
|------|----------|-------|
| `sourceVersionId` | No | For FILE sources, defaults to the source's current version. **Ignored** for FOLDER sources — each descendant file copies its own current version. |
| `parentId` | No | Destination folder. `null` ⇒ root. |
| `name` | No | Defaults to `"Copy of <source name>"` if omitted. |
| `deviceName` | No | Stored on the resulting `FileVersion` (FILE source). FOLDER-mode handling is server-defined. |

### Response — FILE source (200, `CopyFileResultDto`)

```json
{
  "fileId": "uuid",
  "versionId": "uuid",
  "createdAt": "2026-05-07T10:00:00Z"
}
```

### Response — FOLDER source (202, `FolderCopyAcceptedDto`)

```json
{
  "operationId": "uuid",
  "status": "IN_PROGRESS",
  "totalItems": 42,
  "parentId": "uuid-or-null",
  "createdAt": "2026-05-07T10:00:00Z"
}
```

Poll with [`GET /files/copy-async/{operationId}`](#get-filescopy-asyncoperationid) or subscribe over SSE to `OPERATION_PROGRESS` / `OPERATION_COMPLETED` / `OPERATION_FAILED` (and per-item `ITEM_OPERATION_FAILED` with `operationType: "COPY"`).

**SSE for FILE-mode sync:** `ITEM_CREATED` for the new file.

**SSE for FOLDER-mode async:** `OPERATION_PROGRESS` → terminal `OPERATION_COMPLETED` / `OPERATION_FAILED`; per-file `ITEM_CREATED` on success; per-file `ITEM_OPERATION_FAILED` (`operationType: "COPY"`) on partial failure (e.g., per-item quota exhaustion → `errorCode: FILE_QUOTA_EXCEEDED`).

**Errors:**

- `404 FILE_NOT_FOUND` — source or destination missing / not owned.
- `409 FILE_DUPLICATE_NAME` — chosen `name` already exists in `parentId`.
- `409 STORAGE_QUOTA_EXCEEDED` — aggregate quota exhausted (FILE source only; folder-copy quota failures surface as per-item `FILE_QUOTA_EXCEEDED` inside `failedItemsDetail`).

---

## GET `/files/copy-async/{operationId}`

Poll a folder-copy operation. Mirrors `GET /files/batch-move-async/{operationId}` / `batch-delete-async/{operationId}`.

- **Auth:** Required
- **Status:** `200 OK`

**Response:** `FolderCopyStatusDto`

```json
{
  "operationId": "uuid",
  "status": "FAILED",
  "totalItems": 42,
  "processedItems": 30,
  "failedItems": 12,
  "parentId": "uuid-or-null",
  "createdAt": "2026-05-07T10:00:00Z",
  "completedAt": "2026-05-07T10:05:22Z",
  "failureKind": "PARTIAL",
  "errorCode": null,
  "failedItemsDetail": [
    { "itemId": "uuid", "errorCode": "FILE_QUOTA_EXCEEDED", "name": "report.pdf" }
  ]
}
```

The example above shows a terminal `FAILED` / `PARTIAL` state (loop ran, 12 of 42 files failed). A live `IN_PROGRESS` poll would show `processedItems + failedItems < totalItems`, `status: "IN_PROGRESS"`, `completedAt: null`, `failureKind: null` — same shape as the in-progress examples in [`/files/batch-delete-async/{operationId}`](#get-filesbatch-delete-asyncoperationid).

| Field | Notes |
|------|-------|
| `status` | `IN_PROGRESS` \| `COMPLETED` \| `FAILED` |
| `failureKind` | `PARTIAL` — loop ran, some files failed; `PRECONDITION` — rejected before the loop (e.g., source not owned, aggregate quota exhausted, destination name collision pre-validated); `null` until terminal. |
| `errorCode` | Set when `failureKind = PRECONDITION` (e.g., `STORAGE_QUOTA_EXCEEDED`); `null` for partial failures (per-item codes ride on `failedItemsDetail`). |
| `failedItemsDetail` | Per-item failures (durable per spec 010). Each entry: `{ itemId, errorCode, name }`. `errorCode` may include `FILE_QUOTA_EXCEEDED` for per-file quota failures during folder copy. |

**Durability:** Per [Async Operations](11-operations.md), `failedItemsDetail` is durable beyond the 5-minute SSE retention window — clients that missed SSE during reconnect can recover full failure context here.

**Errors:** `404 OPERATION_NOT_FOUND`.

---

## GET `/files/{id}/download`

Get a time-limited presigned URL for downloading the **encrypted** ciphertext envelope of the current version, plus the metadata needed to decrypt it.

- **Auth:** Required
- **Status:** `200 OK`

**Response:**

```json
{
  "downloadUrl": "https://s3.example.com/signed-url...",
  "expiresAt": "2026-05-07T10:15:00Z",
  "wrappedDek": "<base64>",
  "chunkSize": 5242880,
  "chunkCount": 10
}
```

The download URL TTL is 15 minutes. The bytes returned are the encrypted ciphertext (12-byte nonce + ciphertext + 16-byte AEAD tag per chunk). The client unwraps `wrappedDek` with the masterKey to derive the per-version DEK, then decrypts each chunk under the DEK with AAD = chunk position (spec 019 / ADR-023). Use `chunkSize` + `chunkCount` to compute Range fetch offsets: `offset_i = i * (chunkSize + 28)`.

**Errors:**

- `404 FILE_NOT_FOUND` — item missing.
- `404 NOT_DOWNLOADABLE` — item is a folder (or the item has no associated content).
