# A03 — Upload Endpoints

All paths under `/api/v1`; all require auth. Upload is chunked, resumable, and end-to-end encrypted on the client (fresh per-version DEK; each wire chunk = `nonce ‖ ciphertext ‖ tag` under AES-256-GCM, with a random per-chunk nonce and position-only authenticated data — neither the chunk nor the DEK wrap binds file/version id, which is what enables server-side byte-copy for restore/copy). *(Feature context: F03, F10. File content is **downloaded** via the per-version download URL — see A04.)*

| Method | Path | Purpose | Success |
|---|---|---|---|
| POST | `/uploads/initiate` | Create upload session | 200 |
| PUT | `/uploads/{uploadId}/chunks/{chunkIndex}` | Upload one encrypted chunk | 200 |
| GET | `/uploads/{uploadId}/status` | Progress poll (resume) | 200 |
| POST | `/uploads/{uploadId}/complete` | Finalize | 200 |
| DELETE | `/uploads/{uploadId}` | Cancel session | 204 |
| GET | `/uploads` | List in-flight sessions across devices | 200 |

## Initiate
**POST /uploads/initiate** — req: `fileName`, `fileSize` (encrypted-envelope bytes, 1B–1GB), `mimeType`, `parentId?`, `checksum` (`sha256:<hex>` of ciphertext), `plaintextSize`, `chunkSize` (must equal server's value), `chunkCount`, `expectedCiphertextSha256`, `wrappedDek` (base64, required), `baseVersionId?` (OCC at initiate), `overwrite?` (default false — skips OCC), `deviceName?` (optional, human-readable, ≤255 chars). Resp `{ uploadId, chunkSize, totalChunks, expiresAt }`. Errors: `400 VALIDATION_ERROR`, `400 FILE_TOO_LARGE (details:{maxBytes})`, `409 FILE_VERSION_CONFLICT (details:{currentVersionId, conflictDetected})`, `404 FILE_NOT_FOUND` (target deleted elsewhere when `baseVersionId` set), `409 STORAGE_QUOTA_EXCEEDED (details:{quotaBytes, storedBytes, reservedBytes, requestedBytes, reclaimableBytes})`.

> **`deviceName` semantics (precise).** The field is optional on **both** `/initiate` and `/complete` (nullable; ≤255 chars). The value sent on **`/initiate`** is stored on the upload *session* — it appears in the active-uploads list (`GET /uploads`) and as `mine.deviceName` in an initiate-time conflict payload. **The version's device label comes from the value sent on `/complete`**, which is stamped on the created version and shown in version history (`FileVersionDto.deviceName`, see A04) and complete-time conflict payloads. To get a correct "uploaded from <device>" label in version history, send `deviceName` on `/complete` (the client sends it on both). If omitted, the stored value is `null`.

## Chunk
**PUT /uploads/{uploadId}/chunks/{chunkIndex}** — binary body `application/octet-stream` = `nonce ‖ ciphertext ‖ tag`; header `X-Chunk-Checksum` (SHA-256 of body). Chunks must be strictly sequential (`lastSuccessfulChunk + 1`); re-posting the same chunk byte-identically is idempotent. Resp `{ chunkIndex, nextExpectedChunk, lastSuccessfulChunk }`; emits `UPLOAD_PROGRESS`. Errors: `400 CHUNK_CHECKSUM_MISMATCH | INVALID_CHUNK_SIZE | CHUNK_INDEX_OUT_OF_RANGE`, `409 WRONG_CHUNK_INDEX | SESSION_ALREADY_COMPLETED`, `410 UPLOAD_SESSION_EXPIRED`.

## Status / Complete / Cancel
- **GET /uploads/{uploadId}/status** — resp `{ uploadId, status(UploadStatus), lastSuccessfulChunk, totalChunks, expiresAt }`. Resume from `lastSuccessfulChunk + 1`.
- **POST /uploads/{uploadId}/complete** — req `{ totalChunks, fileChecksum, deviceName?, baseVersionId? }` (`deviceName?` optional — this is the value stamped on the new version's device label). Server reassembles, verifies ciphertext checksum, creates/updates the item. Resp `{ fileId, fileName, sizeBytes, currentVersionId, versionNumber, downloadUrl, downloadUrlExpiresAt, plaintextSize, chunkSize, chunkCount }`; emits `ITEM_CREATED` (new file) or `ITEM_UPDATED` (new version). Errors: `400 CIPHERTEXT_CHECKSUM_MISMATCH | INVALID_COMPLETE_REQUEST`, `409 FILE_CHECKSUM_MISMATCH | FILE_VERSION_CONFLICT` (uploaded bytes saved as non-current) `| SESSION_ALREADY_COMPLETED`, `410 UPLOAD_SESSION_EXPIRED`.
- **DELETE /uploads/{uploadId}** — cancels and frees reserved quota; emits `UPLOAD_CANCELLED (reason:"USER_CANCELLED")`.
- **GET /uploads** — resp `ActiveUploadDto[]`: `{ uploadId, fileName, deviceName?, plaintextSize, reservedBytes, status, parentId?, lastSuccessfulChunk, totalChunks, createdAt, expiresAt }` (for quota recovery across devices).

> **Omitted (not used by the client):** `GET /files/{id}/download`. The client downloads file content through the per-version download URL (`GET …/versions/{versionId}/download-url` — see A04); the upload-complete response also returns a one-off `downloadUrl` for the version just created.

## Examples

### POST /uploads/initiate

**Request**
```json
{
  "fileName": "report.pdf",
  "fileSize": 52428872,
  "mimeType": "application/pdf",
  "parentId": "uuid-or-null",
  "checksum": "sha256:abcdef1234567890…",
  "plaintextSize": 52428800,
  "chunkSize": 5242880,
  "chunkCount": 10,
  "expectedCiphertextSha256": "abcdef1234567890…",
  "wrappedDek": "<base64>",
  "baseVersionId": null,
  "overwrite": false,
  "deviceName": "iPhone 15"
}
```

**Response `200`**
```json
{ "uploadId": "uuid", "chunkSize": 5242880, "totalChunks": 10, "expiresAt": "2026-05-08T10:00:00Z" }
```

**Error `409`**
```json
{
  "code": "STORAGE_QUOTA_EXCEEDED",
  "message": "Upload would exceed the per-user quota",
  "details": { "quotaBytes": 10737418240, "storedBytes": 6442450944, "reservedBytes": 524288000, "requestedBytes": 52428872, "reclaimableBytes": 524288000 }
}
```

### PUT /uploads/{uploadId}/chunks/{chunkIndex}

**Request** — raw binary body (`application/octet-stream`), header `X-Chunk-Checksum: sha256:…`; body = 12-byte nonce ‖ ciphertext ‖ 16-byte tag (`chunkSize + 28` bytes for non-final chunks).

**Response `200`**
```json
{ "chunkIndex": 0, "nextExpectedChunk": 1, "lastSuccessfulChunk": 0 }
```

**Error `409`**
```json
{ "code": "WRONG_CHUNK_INDEX", "message": "Chunks must be sent in order", "details": { "expectedChunkIndex": 1, "receivedChunkIndex": 3 } }
```

### GET /uploads/{uploadId}/status

**Response `200`**
```json
{ "uploadId": "uuid", "status": "IN_PROGRESS", "lastSuccessfulChunk": 5, "totalChunks": 10, "expiresAt": "2026-05-08T10:00:00Z" }
```

**Error `410`**
```json
{ "code": "UPLOAD_SESSION_EXPIRED", "message": "Upload session expired (past 24h)", "details": { "uploadId": "uuid" } }
```

### POST /uploads/{uploadId}/complete

**Request**
```json
{ "totalChunks": 10, "fileChecksum": "sha256:abcdef1234567890…", "deviceName": "iPhone 15", "baseVersionId": "previous-version-uuid" }
```

**Response `200`**
```json
{
  "fileId": "uuid", "fileName": "report.pdf", "sizeBytes": 52428872,
  "currentVersionId": "uuid", "versionNumber": 1,
  "downloadUrl": "https://s3.example.com/signed-url...", "downloadUrlExpiresAt": "2026-05-07T10:15:00Z",
  "plaintextSize": 52428800, "chunkSize": 5242880, "chunkCount": 10
}
```

**Error `409`**
```json
{
  "code": "FILE_VERSION_CONFLICT",
  "message": "File was modified by another device",
  "details": {
    "currentVersionId": "uuid-server-current",
    "conflictVersionId": "uuid-client-tried",
    "conflictDetected": {
      "_type": "ConflictDetected", "fileId": "uuid",
      "mine": { "versionId": "uuid", "deviceName": "iPhone 15", "modifiedAt": "2026-05-07T10:00:00Z", "sizeBytes": 52428872 },
      "theirs": { "versionId": "uuid", "deviceName": "MacBook", "modifiedAt": "2026-05-07T10:01:00Z", "sizeBytes": 52428872 }
    }
  }
}
```

### DELETE /uploads/{uploadId}

**Response `204`** — No Content (frees reserved quota, emits `UPLOAD_CANCELLED` with `reason: "USER_CANCELLED"`)

**Error `404`**
```json
{ "code": "FILE_NOT_FOUND", "message": "Upload session not found", "details": null }
```

### GET /uploads

**Response `200`**
```json
[
  {
    "uploadId": "uuid", "fileName": "report.pdf", "deviceName": "MacBook Pro",
    "plaintextSize": 52428800, "reservedBytes": 52428872, "status": "IN_PROGRESS",
    "parentId": "uuid-or-null", "lastSuccessfulChunk": 6, "totalChunks": 10,
    "createdAt": "2026-06-14T10:00:00Z", "expiresAt": "2026-06-14T11:00:00Z"
  }
]
```

**Error `401`**
```json
{ "code": "AUTH_INVALID_CREDENTIALS", "message": "Bearer token invalid", "details": null }
```
