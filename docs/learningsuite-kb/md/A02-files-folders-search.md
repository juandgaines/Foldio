# A02 — Files, Folders & Search Endpoints

All paths under `/api/v1`; all require auth. *(Feature context: F02. Item routes use `/files`.)*

| Method | Path | Purpose | Success / SSE |
|---|---|---|---|
| GET | `/files` | List items in a folder/root (cursor) | 200 `FileListDto` |
| POST | `/files` | Create file entry or folder | 201 `FileDto`; `ITEM_CREATED` |
| GET | `/files/{id}` | Get one item (populates ZK fields) | 200 `FileDto` |
| PATCH | `/files/{id}` | Rename/move (OCC) | 200 `FileDto`; `ITEM_UPDATED` |
| DELETE | `/files/{id}` | Delete item / subtree | 204; `ITEM_DELETED` |
| GET | `/files/recents` | Recently modified items (cursor) | 200 `FileListDto` |
| POST | `/files/batch-delete-async` | Async batch delete | 202 accepted DTO |
| POST | `/files/batch-move-async` | Async batch move | 202 accepted DTO |
| POST | `/files/{id}/copy` | Copy file (sync) or folder (async) | 200 or 202 |
| GET | `/search` | Search items by name (cursor) | 200 `FileListDto` |

## Key requests/responses
- **GET /files** — query `parentId?` (omit=root), `cursor`, `limit`, `sort` (`name|date|size|type`; folders always first), `order` (`asc|desc`), `kind` (FileKind filter; excludes folders). `sort=type` orders by kind Image→Video→Audio→Document→Archive→Other then alpha. Bad param → `400 INVALID_LIST_PARAM` (`details:{parameter}`); a cursor used with a mismatched sort/order/kind → `400` naming `cursor`.
- **POST /files** — req `{ name, type(FOLDER|REGULAR), parentId }`. Error `409 FILE_DUPLICATE_NAME`.
- **PATCH /files/{id}** — req `{ name?, parentId?, baseVersionId? }` (OCC validated for REGULAR only). Errors `409 FILE_DUPLICATE_NAME | FILE_CIRCULAR_MOVE | FILE_VERSION_CONFLICT (details:{currentVersionId}) | FILE_ACTIVE_UPLOAD`, `404 FILE_NOT_FOUND`.
- **DELETE /files/{id}** — folder delete removes the whole subtree + all versions; emits one `ITEM_DELETED` per file (+ `UPLOAD_CANCELLED` per in-flight upload). Error `409 FILE_ACTIVE_UPLOAD`.
- **GET /files/recents** — query `cursor`, `limit`; resp `FileListDto`.
- **Async batch** — `itemIds[]` capped at 100. `batch-delete-async` / `batch-move-async` return `{ operationId, status:"IN_PROGRESS", totalItems, createdAt }` (move adds `targetParentId`). **Progress and final results are delivered over SSE** (`OPERATION_PROGRESS`, per-item `ITEM_DELETED`/`ITEM_UPDATED` or `ITEM_OPERATION_FAILED`, then a terminal `OPERATION_COMPLETED`/`OPERATION_FAILED`) — the client does not poll a status endpoint. See A05.
- **POST /files/{id}/copy** — req `{ sourceVersionId?, parentId?, name?(default "Copy of <name>"), deviceName? }`. FILE source → 200 `{ fileId, versionId, createdAt }` + `ITEM_CREATED`. FOLDER source → 202 `{ operationId, status, totalItems, parentId, createdAt }` + operation events over SSE (`operationType:"COPY"`). Server byte-copies ciphertext + wrapped key (no re-encryption). Errors `404 FILE_NOT_FOUND`, `409 FILE_DUPLICATE_NAME`, `409 STORAGE_QUOTA_EXCEEDED` (file) / per-item `FILE_QUOTA_EXCEEDED` (folder).
- **GET /search** — query `q` (default ""), `cursor`, `limit`, `parentId?` (omit=whole tree; provided=recursive subtree, root excluded; cross-user/non-folder id → empty result, no error). Resp same shape as `GET /files`.

**FileListDto** = `{ items: FileDto[] (no ZK fields), nextCursor, hasMore }`.

> **Omitted (not used by the client):** the synchronous batch endpoints `POST /files/batch-delete` and `POST /files/batch-move` (the client always uses the async variants); the async **poll** endpoints `GET /files/batch-delete-async/{id}`, `GET /files/batch-move-async/{id}`, and `GET /files/copy-async/{id}` (results come via SSE, not polling); and `GET /files/{id}/download` (file content is fetched via the per-version download URL — see A04).

## Examples

### GET /files

**Request** (query string)
```
GET /api/v1/files?parentId=8b1f…&sort=name&order=asc&limit=50
```

**Response `200`**
```json
{
  "items": [
    {
      "id": "uuid", "type": "REGULAR", "name": "report.pdf", "parentId": "uuid",
      "mimeType": "application/pdf", "sizeBytes": 52428872, "currentVersionId": "uuid",
      "createdAt": "2026-05-07T10:00:00Z", "updatedAt": "2026-05-07T10:00:00Z"
    }
  ],
  "nextCursor": "opaque-cursor",
  "hasMore": true
}
```

**Error `400`**
```json
{ "code": "INVALID_LIST_PARAM", "message": "Invalid list parameter", "details": { "parameter": "sort" } }
```

### POST /files

**Request**
```json
{ "name": "My Folder", "type": "FOLDER", "parentId": null }
```

**Response `201`**
```json
{
  "id": "uuid", "type": "FOLDER", "name": "My Folder", "parentId": null,
  "mimeType": null, "sizeBytes": null, "currentVersionId": null,
  "createdAt": "2026-05-07T10:00:00Z", "updatedAt": "2026-05-07T10:00:00Z"
}
```

**Error `409`**
```json
{ "code": "FILE_DUPLICATE_NAME", "message": "An item with this name exists in the target folder", "details": null }
```

### GET /files/{id}

**Response `200`**
```json
{
  "id": "uuid", "type": "REGULAR", "name": "document.pdf", "parentId": "uuid",
  "mimeType": "application/pdf", "sizeBytes": 52428872, "currentVersionId": "uuid",
  "createdAt": "2026-05-07T10:00:00Z", "updatedAt": "2026-05-07T10:00:00Z",
  "plaintextSize": 52428800, "chunkSize": 5242880, "chunkCount": 10
}
```

**Error `404`**
```json
{ "code": "FILE_NOT_FOUND", "message": "Item missing or not owned by the user", "details": null }
```

### PATCH /files/{id}

**Request**
```json
{ "name": "Renamed.pdf", "parentId": "new-folder-uuid", "baseVersionId": "version-uuid-for-occ" }
```

**Response `200`**
```json
{
  "id": "uuid", "type": "REGULAR", "name": "Renamed.pdf", "parentId": "new-folder-uuid",
  "mimeType": "application/pdf", "sizeBytes": 52428872, "currentVersionId": "uuid",
  "createdAt": "2026-05-07T10:00:00Z", "updatedAt": "2026-05-07T11:00:00Z"
}
```

**Error `409`**
```json
{ "code": "FILE_VERSION_CONFLICT", "message": "File was modified by another device", "details": { "currentVersionId": "uuid-server-current" } }
```

### DELETE /files/{id}

**Response `204`** — No Content (emits `ITEM_DELETED` per affected file)

**Error `409`**
```json
{ "code": "FILE_ACTIVE_UPLOAD", "message": "Folder contains an active upload session", "details": null }
```

### GET /files/recents

**Request** (query string)
```
GET /api/v1/files/recents?limit=20
```

**Response `200`**
```json
{
  "items": [
    {
      "id": "uuid", "type": "REGULAR", "name": "report.pdf", "parentId": "uuid",
      "mimeType": "application/pdf", "sizeBytes": 52428872, "currentVersionId": "uuid",
      "createdAt": "2026-05-07T10:00:00Z", "updatedAt": "2026-05-07T10:00:00Z"
    }
  ],
  "nextCursor": null,
  "hasMore": false
}
```

**Error `401`**
```json
{ "code": "AUTH_INVALID_CREDENTIALS", "message": "Bearer token invalid", "details": null }
```

### POST /files/batch-delete-async

**Request**
```json
{ "itemIds": ["uuid-1", "uuid-2"] }
```

**Response `202`**
```json
{ "operationId": "uuid", "status": "IN_PROGRESS", "totalItems": 50, "createdAt": "2026-05-07T10:00:00Z" }
```

**Error `400`**
```json
{ "code": "VALIDATION_ERROR", "message": "Validation failed", "details": { "itemIds": "must contain at most 100 entries" } }
```

### POST /files/batch-move-async

**Request**
```json
{ "itemIds": ["uuid-1"], "targetParentId": "uuid-or-null" }
```

**Response `202`**
```json
{ "operationId": "uuid", "status": "IN_PROGRESS", "totalItems": 50, "targetParentId": "uuid-or-null", "createdAt": "2026-05-07T10:00:00Z" }
```

**Error `400`**
```json
{ "code": "VALIDATION_ERROR", "message": "Validation failed", "details": { "itemIds": "must contain at most 100 entries" } }
```

### POST /files/{sourceFileId}/copy

**Request**
```json
{ "sourceVersionId": null, "parentId": null, "name": "Copy of report.pdf", "deviceName": "iPhone 15" }
```

**Response `200`** (FILE source)
```json
{ "fileId": "uuid", "versionId": "uuid", "createdAt": "2026-05-07T10:00:00Z" }
```

**Error `409`**
```json
{
  "code": "STORAGE_QUOTA_EXCEEDED",
  "message": "Upload would exceed the per-user quota",
  "details": { "quotaBytes": 10737418240, "storedBytes": 10200000000, "reservedBytes": 0, "requestedBytes": 52428872, "reclaimableBytes": 0 }
}
```

### GET /search

**Request** (query string)
```
GET /api/v1/search?q=report&parentId=8b1f…&limit=30
```

**Response `200`**
```json
{
  "items": [
    {
      "id": "uuid", "type": "REGULAR", "name": "report.pdf", "parentId": "uuid",
      "mimeType": "application/pdf", "sizeBytes": 52428872, "currentVersionId": "uuid",
      "createdAt": "2026-05-07T10:00:00Z", "updatedAt": "2026-05-07T10:00:00Z"
    }
  ],
  "nextCursor": null,
  "hasMore": false
}
```

**Error `401`**
```json
{ "code": "AUTH_INVALID_CREDENTIALS", "message": "Bearer token invalid", "details": null }
```
