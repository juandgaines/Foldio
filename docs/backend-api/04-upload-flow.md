# File Upload Flow

Foldio uses a **chunked, resumable upload** protocol. Files are split into chunks on the client, uploaded individually with per-chunk integrity checks, and assembled on the server using S3 multipart upload.

All upload endpoints are under `/api/v1/uploads` and require authentication.

## Flow Overview

```
Client                                  Server                    S3
  |                                       |                        |
  |  1. POST /uploads/initiate            |                        |
  |-------------------------------------->|                        |
  |  { fileName, fileSize, mimeType,      |  Create multipart      |
  |    parentId?, checksum }              |----------------------->|
  |<--------------------------------------|                        |
  |  { uploadId, chunkSize, totalChunks,  |                        |
  |    expiresAt }                        |                        |
  |                                       |                        |
  |  2. PUT /uploads/{id}/chunks/0        |                        |
  |-------------------------------------->|  Upload part            |
  |  [binary] + X-Chunk-Checksum header   |----------------------->|
  |<--------------------------------------|                        |
  |  { chunkIndex, nextExpectedChunk,     |                        |
  |    lastSuccessfulChunk }              |                        |
  |                                       |                        |
  |  ... repeat for chunks 1..N-1 ...     |                        |
  |                                       |                        |
  |  3. GET /uploads/{id}/status          |                        |
  |-------------------------------------->|  (optional progress)    |
  |<--------------------------------------|                        |
  |  { status, lastSuccessfulChunk,       |                        |
  |    totalChunks }                      |                        |
  |                                       |                        |
  |  4. POST /uploads/{id}/complete       |                        |
  |-------------------------------------->|  Complete multipart     |
  |  { totalChunks, fileChecksum,         |----------------------->|
  |    deviceName?, baseVersionId? }      |                        |
  |<--------------------------------------|                        |
  |  { contentItemId, fileName,           |                        |
  |    sizeBytes, currentVersionId,       |                        |
  |    versionNumber, downloadUrl,        |                        |
  |    downloadUrlExpiresAt }             |                        |
```

## Step 1: Initiate Upload

### POST `/uploads/initiate`

Creates an upload session. The server determines chunk size and count.

**Request:**

```json
{
  "fileName": "document.pdf",
  "fileSize": 52428800,
  "mimeType": "application/pdf",
  "parentId": "folder-uuid-or-null",
  "checksum": "sha256:abcdef1234567890..."
}
```

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| `fileName` | String | Yes | File name |
| `fileSize` | Long | Yes | Total file size in bytes (1 byte to 1 GB) |
| `mimeType` | String | Yes | MIME type (e.g., `application/pdf`) |
| `parentId` | UUID | No | Target folder. `null` = root |
| `checksum` | String | Yes | SHA-256 of the entire file (hex string) |

**Response:** `200 OK`

```json
{
  "uploadId": "uuid",
  "chunkSize": 5242880,
  "totalChunks": 10,
  "expiresAt": "2024-01-02T00:00:00Z"
}
```

| Field | Type | Description |
|-------|------|-------------|
| `uploadId` | UUID | Use this ID for all subsequent upload calls |
| `chunkSize` | Long | Server-determined chunk size in bytes (default: 5 MB) |
| `totalChunks` | Int | Number of chunks to upload |
| `expiresAt` | Instant | Session expires after 24 hours |

**Errors:**
- `400` — File too large (`FILE_TOO_LARGE`) — max 1 GB. Details: `{ maxSize, requestedSize }`
- `409` — Storage quota exceeded (`STORAGE_QUOTA_EXCEEDED`)
- `400` — Validation failed (`VALIDATION_ERROR`)

---

## Step 2: Upload Chunks

### PUT `/uploads/{uploadId}/chunks/{chunkIndex}`

Upload a single chunk as raw binary. Chunks must be uploaded **in order** (0, 1, 2, ...).

**Path Parameters:**
- `uploadId` — Upload session ID from Step 1
- `chunkIndex` — Zero-based chunk index

**Headers:**

```
Content-Type: application/octet-stream
X-Chunk-Checksum: sha256:xyz789...
```

| Header | Required | Description |
|--------|----------|-------------|
| `X-Chunk-Checksum` | Yes | SHA-256 of this chunk's binary data |

**Body:** Raw binary data of the chunk

**Response:** `200 OK`

```json
{
  "chunkIndex": 0,
  "nextExpectedChunk": 1,
  "lastSuccessfulChunk": 0
}
```

**Chunk size rules:**
- Minimum: 5 MB (except the last chunk, which can be smaller)
- Maximum: 10 MB
- The server specifies the exact chunk size in the initiate response

**Resumability:** If a chunk upload fails, re-upload the same chunk index. The server tracks the last successful chunk. Re-uploading an already-successful chunk with a matching checksum is idempotent.

**Errors:**
- `400` — Checksum mismatch (`CHUNK_CHECKSUM_MISMATCH`)
- `409` — Wrong chunk index (`WRONG_CHUNK_INDEX`) — details: `{ expected, received }`
- `400` — Chunk index out of range (`CHUNK_INDEX_OUT_OF_RANGE`) — details: `{ max, received }`
- `410` — Session expired (`UPLOAD_SESSION_EXPIRED`)
- `409` — Session already completed (`SESSION_ALREADY_COMPLETED`)

**SSE event:** `UPLOAD_PROGRESS` with payload:

```json
{
  "uploadId": "uuid",
  "chunkIndex": 5,
  "totalChunks": 10,
  "fileName": "document.pdf"
}
```

---

## Step 3: Check Progress (Optional)

### GET `/uploads/{uploadId}/status`

Check the current upload progress. Useful for resuming after a disconnect.

**Response:** `200 OK`

```json
{
  "uploadId": "uuid",
  "status": "IN_PROGRESS",
  "lastSuccessfulChunk": 5,
  "totalChunks": 10,
  "expiresAt": "2024-01-02T00:00:00Z"
}
```

| Status | Meaning |
|--------|---------|
| `INITIATED` | Session created, no chunks uploaded yet |
| `IN_PROGRESS` | At least one chunk uploaded |
| `COMPLETED` | Upload finalized |
| `FAILED` | Server-side error during completion |
| `CANCELLED` | Client cancelled the upload |

**Resume strategy:** Read `lastSuccessfulChunk`, then continue uploading from `lastSuccessfulChunk + 1`.

---

## Step 4: Complete Upload

### POST `/uploads/{uploadId}/complete`

Finalize the upload after all chunks are sent. The server verifies the full-file checksum and creates the content item.

**Request:**

```json
{
  "totalChunks": 10,
  "fileChecksum": "sha256:abcdef1234567890...",
  "deviceName": "iPhone 15",
  "baseVersionId": "previous-version-uuid"
}
```

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| `totalChunks` | Int | Yes | Must match the server's `totalChunks` from initiate |
| `fileChecksum` | String | Yes | SHA-256 of the entire file — server verifies against the assembled file |
| `deviceName` | String | No | Source device name (stored in version metadata) |
| `baseVersionId` | String | No | For optimistic concurrency when uploading a new version of an existing file |

**Response:** `200 OK`

```json
{
  "contentItemId": "uuid",
  "fileName": "document.pdf",
  "sizeBytes": 52428800,
  "currentVersionId": "uuid",
  "versionNumber": 1,
  "downloadUrl": "https://s3.example.com/signed-url...",
  "downloadUrlExpiresAt": "2024-01-01T00:15:00Z"
}
```

**Errors:**
- `409` — File checksum mismatch (`FILE_CHECKSUM_MISMATCH`) — assembled file doesn't match
- `400` — Invalid complete request (`INVALID_COMPLETE_REQUEST`) — e.g., wrong `totalChunks`
- `409` — Version conflict (`VERSION_CONFLICT`) — `baseVersionId` doesn't match current version. The version is still saved in S3 but `currentVersionId` is not updated. Details include `currentVersionId`.
- `409` — Session already completed (`SESSION_ALREADY_COMPLETED`)
- `410` — Session expired (`UPLOAD_SESSION_EXPIRED`)

**SSE event:** `ITEM_CREATED` (for new files) or `ITEM_UPDATED` (for new versions)

---

## Step 5: Cancel Upload (Optional)

### DELETE `/uploads/{uploadId}`

Cancel an in-progress upload. Cleans up the S3 multipart upload.

- **Status:** `204 No Content`

---

## Resumable Upload Strategy

```
1. Call GET /uploads/{uploadId}/status
2. If status is IN_PROGRESS or INITIATED:
   a. Read lastSuccessfulChunk
   b. Resume uploading from chunk (lastSuccessfulChunk + 1)
3. If status is COMPLETED: upload already finished
4. If status is FAILED or CANCELLED: initiate a new upload
5. If 410 Gone: session expired, initiate a new upload
```

## Optimistic Concurrency (Versioning)

When uploading a **new version** of an existing file:

1. Pass `baseVersionId` in the complete request (the version ID the client last saw)
2. If another device uploaded a version between client's read and upload completion, the server returns `409 VERSION_CONFLICT`
3. The uploaded data is **still stored** as a version in S3 — it's not lost
4. The `currentVersionId` is not updated to the conflicting version
5. Client can resolve by:
   - **Keep mine:** Call restore on the new version
   - **Keep theirs:** Discard the new version
   - **Keep both:** Call fork to create a separate file from the conflicting version

## Limits

| Constraint | Value |
|-----------|-------|
| Max file size | 1 GB (1,073,741,824 bytes) |
| Default chunk size | 5 MB (5,242,880 bytes) |
| Min chunk size | 5 MB (except last chunk) |
| Max chunk size | 10 MB (10,485,760 bytes) |
| Session TTL | 24 hours |
| Per-user storage quota | 10 GB (10,737,418,240 bytes) |
| Signed download URL TTL | 15 minutes |
