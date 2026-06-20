# A04 — Version Endpoints

All paths under `/api/v1`; all require auth. Version routes are under `/content-items/{fileId}/versions`. *(Feature context: F05.)*

| Method | Path | Purpose | Success / SSE |
|---|---|---|---|
| GET | `/content-items/{fileId}/versions` | List versions (page-based) | 200 `FileVersionListDto` |
| GET | `/content-items/{fileId}/versions/{versionId}/download-url` | Presigned URL for a version | 200 |
| POST | `/content-items/{fileId}/versions/{versionId}/restore` | Restore as new current | 200; `ITEM_UPDATED` |
| PATCH | `/content-items/{fileId}/versions/{versionId}` | Pin / unpin | 200 `FileVersionDto` |
| DELETE | `/content-items/{fileId}/versions/{versionId}` | Delete a version | 204 |
| POST | `/content-items/{fileId}/versions/cleanup` | Delete all non-current, non-pinned | 200 |

## Details
- **GET …/versions** — query `page` (default 0), `limit` (default 50). Resp `{ items: FileVersionDto[], page, hasMore }`.
  - **FileVersionDto:** `versionId`, `versionNumber` (1,2,3…), `sizeBytes` (envelope), `deviceName?`, `isPinned`, `isCurrent`, `createdAt`, `plaintextSize`, `chunkSize`, `chunkCount`, `wrappedDek` (base64, always present).
- **GET …/{versionId}/download-url** — resp `{ signedUrl, expiresAt, wrappedDek, chunkSize, chunkCount }`. URL TTL ~15 min; supports ranged fetch.
- **POST …/{versionId}/restore** — creates a new version that byte-copies the source ciphertext + wrapped key (non-destructive; no client re-encryption). Resp `{ newVersionId, restoredAt }`. No conflict event fires.
- **PATCH …/{versionId}** — req `{ isPinned }`; resp `FileVersionDto`. A pinned version is skipped by cleanup.
- **DELETE …/{versionId}** — cannot delete the current or a pinned version. Errors `404 FILE_NOT_FOUND`, `409 VERSION_IS_CURRENT`, `409 VERSION_IS_PINNED`.
- **POST …/cleanup** — resp `{ deletedCount }`. Removes all non-current, non-pinned versions in one call.

> File copy lives under `/files/{id}/copy` — see A02.

## Examples

### GET /content-items/{fileId}/versions

**Request** (query string)
```
GET /api/v1/content-items/{fileId}/versions?page=0&limit=50
```

**Response `200`**
```json
{
  "items": [
    {
      "versionId": "uuid", "versionNumber": 3, "sizeBytes": 52428872, "deviceName": "iPhone 15",
      "isPinned": false, "isCurrent": true, "createdAt": "2026-05-07T10:00:00Z",
      "plaintextSize": 52428800, "chunkSize": 5242880, "chunkCount": 10, "wrappedDek": "<base64>"
    }
  ],
  "page": 0,
  "hasMore": false
}
```

**Error `404`**
```json
{ "code": "FILE_NOT_FOUND", "message": "Item missing or not owned by the user", "details": null }
```

### GET /content-items/{fileId}/versions/{versionId}/download-url

**Response `200`**
```json
{ "signedUrl": "https://s3.example.com/signed-url...", "expiresAt": "2026-05-07T10:15:00Z", "wrappedDek": "<base64>", "chunkSize": 5242880, "chunkCount": 10 }
```

**Error `404`**
```json
{ "code": "FILE_NOT_FOUND", "message": "Version missing or not owned by the user", "details": null }
```

### POST /content-items/{fileId}/versions/{versionId}/restore

**Response `200`**
```json
{ "newVersionId": "uuid", "restoredAt": "2026-05-07T10:00:00Z" }
```

**Error `404`**
```json
{ "code": "FILE_NOT_FOUND", "message": "Version missing or not owned by the user", "details": null }
```

### PATCH /content-items/{fileId}/versions/{versionId}

**Request**
```json
{ "isPinned": true }
```

**Response `200`**
```json
{
  "versionId": "uuid", "versionNumber": 3, "sizeBytes": 52428872, "deviceName": "iPhone 15",
  "isPinned": true, "isCurrent": false, "createdAt": "2026-05-07T10:00:00Z",
  "plaintextSize": 52428800, "chunkSize": 5242880, "chunkCount": 10, "wrappedDek": "<base64>"
}
```

**Error `404`**
```json
{ "code": "FILE_NOT_FOUND", "message": "Version missing or not owned by the user", "details": null }
```

### DELETE /content-items/{fileId}/versions/{versionId}

**Response `204`** — No Content

**Error `409`**
```json
{ "code": "VERSION_IS_CURRENT", "message": "Cannot delete the current version", "details": null }
```

### POST /content-items/{fileId}/versions/cleanup

**Response `200`**
```json
{ "deletedCount": 5 }
```

**Error `404`**
```json
{ "code": "FILE_NOT_FOUND", "message": "Item missing or not owned by the user", "details": null }
```
