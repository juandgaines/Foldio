# File Upload Flow

Foldio uses a **chunked, resumable, end-to-end-encrypted upload** protocol. Files are split into fixed-size plaintext chunks on the client, each chunk is sealed with AES-256-GCM under a **per-version data-encryption key (DEK)** generated fresh by the client at upload time, and the resulting ciphertext (nonce ‖ ciphertext ‖ tag, 28 bytes overhead per chunk) is uploaded to the server. The DEK is wrapped under the user's master key into a small opaque blob (`wrappedDek`) and sent with `/uploads/initiate`; the server persists it on the resulting `file_versions` row but never sees the unwrapped DEK or the plaintext. The server verifies the assembled-ciphertext SHA-256 against the value the client declared at initiation. See [zero-knowledge-auth-guide-v5 §14](../zero-knowledge-auth-guide-v5.md) for the per-version DEK rationale (spec 019 / ADR-023).

All upload endpoints live under `/api/v1/uploads` and require authentication.

## Flow overview

```
client                                  server                    S3
  │                                       │                        │
  │  1. POST /uploads/initiate            │                        │
  │     { fileName, fileSize,             │                        │
  │       mimeType, parentId?,            │                        │
  │       checksum,                       │                        │
  │       plaintextSize,                  │  CreateMultipartUpload │
  │       chunkSize, chunkCount,          │───────────────────────▶│
  │       expectedCiphertextSha256,       │                        │
  │       wrappedDek,                     │                        │
  │       baseVersionId?,                 │                        │
  │       overwrite? }                    │                        │
  │──────────────────────────────────────▶│                        │
  │◀── 200 { uploadId, chunkSize,        │                        │
  │           totalChunks, expiresAt } ──│                        │
  │                                       │                        │
  │  2. PUT /uploads/{id}/chunks/0        │                        │
  │     X-Chunk-Checksum: sha256:…        │     UploadPart         │
  │     [encrypted bytes]                 │───────────────────────▶│
  │──────────────────────────────────────▶│                        │
  │◀── 200 { chunkIndex,                 │                        │
  │           nextExpectedChunk,         │                        │
  │           lastSuccessfulChunk } ────│                        │
  │                                       │                        │
  │  …repeat for chunks 1..N-1…           │                        │
  │                                       │                        │
  │  3. GET /uploads/{id}/status          │                        │
  │     (optional progress poll)          │                        │
  │──────────────────────────────────────▶│                        │
  │◀── 200 { status,                     │                        │
  │           lastSuccessfulChunk,       │                        │
  │           totalChunks,               │                        │
  │           expiresAt } ──────────────│                        │
  │                                       │                        │
  │  4. POST /uploads/{id}/complete       │                        │
  │     { totalChunks, fileChecksum,      │   CompleteMultipart    │
  │       deviceName?, baseVersionId? }   │───────────────────────▶│
  │──────────────────────────────────────▶│                        │
  │                                       │ verify ciphertextSha256│
  │◀── 200 { fileId, fileName,           │                        │
  │           sizeBytes, currentVersionId,│                        │
  │           versionNumber,              │                        │
  │           downloadUrl,                │                        │
  │           downloadUrlExpiresAt,       │                        │
  │           plaintextSize, chunkSize,   │                        │
  │           chunkCount } ──────────────│                        │
```

---

## Step 1: Initiate

### POST `/uploads/initiate`

Create an upload session. The client commits to the chunk plan (`chunkSize`, `chunkCount`) and the assembled-ciphertext digest up front; the server then validates each chunk against this plan and verifies the digest at completion.

- **Auth:** Required
- **Status:** `200 OK`

**Request:**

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
  "wrappedDek": "<base64 AES-GCM wrap of the per-version DEK under the user's masterKey>",
  "baseVersionId": null,
  "overwrite": false,
  "deviceName": "iPhone 15"
}
```

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| `fileName` | String | Yes | |
| `fileSize` | Long | Yes | **Encrypted-envelope size** on the wire (`= plaintextSize + chunkCount * 28`). 1 byte–1 GB. |
| `mimeType` | String | Yes | |
| `parentId` | UUID | No | `null` ⇒ root. |
| `checksum` | String | Yes | `sha256:<64 lowercase hex>` of the assembled ciphertext (matches `expectedCiphertextSha256` after the prefix). |
| `plaintextSize` | Long | Yes | Original cleartext byte count, ≥ 1. |
| `chunkSize` | Int | Yes | Plaintext chunk size in bytes; **must equal the server's `foldio.upload.chunk-size-bytes` (currently 5,242,880)**. |
| `chunkCount` | Int | Yes | `ceil(plaintextSize / chunkSize)`. |
| `expectedCiphertextSha256` | String | Yes | 64 lowercase hex chars; SHA-256 over the assembled ciphertext (no `sha256:` prefix). |
| `wrappedDek` | String | **Yes** | Base64-encoded AES-GCM ciphertext (`nonce ‖ ct ‖ tag`) of the per-version DEK under the user's masterKey. Regex `^[A-Za-z0-9+/]+={0,2}$`, ≤ 512 chars (~80 typical). Server stores opaquely; never decrypts. Spec 019 / ADR-023. See [Versions](06-versions.md) for how readers consume it. |
| `baseVersionId` | UUID | No | If set and the target file already has a current version that doesn't match, returns `409 FILE_VERSION_CONFLICT` **before** any S3 work begins (zero-bandwidth conflict check). Ignored when `overwrite` is `true`. |
| `overwrite` | Boolean | No | Default `false`. When `true`, the server skips OCC checks at **both** initiate and complete and unconditionally advances the file's `currentVersionId` on completion. Use this when the client has detected a conflict and the user explicitly chose to keep their local edits. The client UI should warn before sending — there is no after-the-fact race auditing, so a newer version uploaded by another device between the user's decision and this upload's completion will be silently demoted. See [Conflict Resolution → Resolving a conflict](10-conflict-resolution.md#resolving-a-conflict). |
| `deviceName` | String | No | Friendly device label (same value sent on `/complete`). Stored on the `upload_sessions` row so `GET /uploads` can show which device started each in-flight upload. Send it so the quota-recovery flow can attribute reserved quota per device. |

#### Per-version DEK note

The chunk-encryption key is **not** the masterKey directly. For each upload (each new version) the client:

1. Generates a fresh random 32-byte DEK,
2. Encrypts chunks under that DEK (AES-256-GCM; AAD = chunk position only — `chunkIndex`, `chunkCount`, `isLastChunk`; no `fileId`/`versionId`),
3. AES-GCM-wraps the DEK under the masterKey → base64 → sends as `wrappedDek`.

Server persists `wrappedDek` on the eventual `file_versions` row at `/complete`. On read, the version-list, the `/files/{id}/download`, and the `/versions/{vId}/download-url` endpoints all return `wrappedDek` so the client can unwrap with the masterKey and decrypt. This is what makes server-side **byte-copy** of ciphertext (restore + copy endpoints) safe under zero-knowledge — envelope identity rides in the wrap, not in the chunk AAD.

**Response:** `InitiateUploadDto`

```json
{
  "uploadId": "uuid",
  "chunkSize": 5242880,
  "totalChunks": 10,
  "expiresAt": "2026-05-08T10:00:00Z"
}
```

**Errors:**

- `400 VALIDATION_ERROR` — missing/invalid request fields. Includes `wrappedDek` missing, non-base64, or > 512 chars.
- `400 FILE_TOO_LARGE` — `fileSize > 1 GB`. `details: { "maxBytes": 1073741824 }`.
- `409 FILE_VERSION_CONFLICT` — initiate-time OCC failed. `details: { "currentVersionId", "conflictDetected": ConflictDetectedPayload }`. See [Conflict Resolution](10-conflict-resolution.md#conflict-payload).
- `404 FILE_NOT_FOUND` — `baseVersionId` was supplied (update intent) **and** no file with this `owner + parentId + fileName` exists anymore — i.e. it was **deleted on another device** while this upload was queued. Surfaces the "Deleted Elsewhere" race; the client uses it as a secondary trigger for that conflict. A plain initiate **without** `baseVersionId` is treated as a brand-new file and succeeds (200) instead. See [Conflict Resolution → Deleted Elsewhere](10-conflict-resolution.md#deleted-elsewhere-d2).
- `409 STORAGE_QUOTA_EXCEEDED` — the upload would exceed the per-user quota. Carries a breakdown so the client can decide *why* it is blocked:
  `details: { "quotaBytes", "storedBytes", "reservedBytes", "requestedBytes", "reclaimableBytes" }`.
  - Quota usage = `storedBytes + reservedBytes`, where `reservedBytes` is quota held by **in-flight uploads** (this and other devices). `GET /storage` reports `storedBytes` only, so this 409 body is the authoritative "what's reserved right now."
  - **Branch on it:** `storedBytes >= quotaBytes` → genuinely full → the user must delete files/versions. Otherwise `reclaimableBytes > 0` → blocked by other in-flight uploads → cancel some (`GET /uploads` → `DELETE /uploads/{id}`) to free space, then retry initiate. See [List active uploads](#list-active-uploads).

---

## Step 2: Send chunks

### PUT `/uploads/{uploadId}/chunks/{chunkIndex}`

Upload a single encrypted chunk as raw binary. Chunks must be sent in order (0, 1, 2, …).

- **Auth:** Required
- **Status:** `200 OK`
- **Content-Type:** `application/octet-stream`

**Headers:**

| Header | Required | Description |
|------|----------|-------------|
| `X-Chunk-Checksum` | Yes | SHA-256 of the chunk body (the encrypted bytes). |

**Body:** raw encrypted chunk = 12-byte nonce ‖ ciphertext ‖ 16-byte AEAD tag.

For non-final chunks the body MUST be exactly `chunkSize + 28` bytes (5,242,908 with the default 5 MiB plaintext chunk). The final chunk MAY be shorter.

**Response:** `ChunkDto`

```json
{
  "chunkIndex": 0,
  "nextExpectedChunk": 1,
  "lastSuccessfulChunk": 0
}
```

**Errors:**

- `400 CHUNK_CHECKSUM_MISMATCH` — body SHA-256 ≠ `X-Chunk-Checksum`.
- `400 INVALID_CHUNK_SIZE` — body length doesn't match the configured size. `details: { "expectedSize", "receivedSize", "isFinalChunk" }`.
- `400 CHUNK_INDEX_OUT_OF_RANGE` — index ≥ `totalChunks`. `details: { "totalChunks", "receivedChunkIndex" }`.
- `409 WRONG_CHUNK_INDEX` — chunks out of order. `details: { "expectedChunkIndex", "receivedChunkIndex" }`.
- `409 SESSION_ALREADY_COMPLETED`.
- `410 UPLOAD_SESSION_EXPIRED` — past 24h. `details: { "uploadId" }`.

**Resumability:** if a chunk fails, re-upload the same `chunkIndex`. The server tracks the last successful chunk, so reposting an already-successful chunk with a matching checksum is idempotent.

**SSE event:** `UPLOAD_PROGRESS` — emitted after each successful chunk so other devices observe progress.

---

## Step 3: Status (optional)

### GET `/uploads/{uploadId}/status`

Inspect upload progress. Useful when resuming after a disconnect.

- **Auth:** Required
- **Status:** `200 OK`

**Response:** `UploadStatusDto`

```json
{
  "uploadId": "uuid",
  "status": "IN_PROGRESS",
  "lastSuccessfulChunk": 5,
  "totalChunks": 10,
  "expiresAt": "2026-05-08T10:00:00Z"
}
```

`status` is one of `INITIATED | IN_PROGRESS | COMPLETED | FAILED | CANCELLED`. Resume from `lastSuccessfulChunk + 1`.

---

## Step 4: Complete

### POST `/uploads/{uploadId}/complete`

Finalize the upload. The server completes the S3 multipart upload, recomputes SHA-256 over the assembled ciphertext, and verifies it against the `expectedCiphertextSha256` from initiate.

- **Auth:** Required
- **Status:** `200 OK`

**Request:**

```json
{
  "totalChunks": 10,
  "fileChecksum": "sha256:abcdef1234567890…",
  "deviceName": "iPhone 15",
  "baseVersionId": "previous-version-uuid"
}
```

| Field | Required | Notes |
|------|----------|-------|
| `totalChunks` | Yes | Must match the value the server allocated at initiate. |
| `fileChecksum` | Yes | SHA-256 of the assembled file (`sha256:` prefix + 64 lowercase hex). |
| `deviceName` | No | Stored on the resulting `FileVersion`. |
| `baseVersionId` | No | OCC: when uploading a new version of an existing file, supply the version ID the client last saw. Mismatch ⇒ `409 FILE_VERSION_CONFLICT`. |

**Response:** `CompleteUploadDto`

```json
{
  "fileId": "uuid",
  "fileName": "report.pdf",
  "sizeBytes": 52428872,
  "currentVersionId": "uuid",
  "versionNumber": 1,
  "downloadUrl": "https://s3.example.com/signed-url...",
  "downloadUrlExpiresAt": "2026-05-07T10:15:00Z",
  "plaintextSize": 52428800,
  "chunkSize": 5242880,
  "chunkCount": 10
}
```

`sizeBytes` here is the encrypted-envelope size. For the original cleartext size, use `plaintextSize`.

**Errors:**

- `400 VALIDATION_ERROR` — missing fields.
- `400 INVALID_COMPLETE_REQUEST` — e.g. `totalChunks` doesn't match the session.
- `400 CIPHERTEXT_CHECKSUM_MISMATCH` — assembled-ciphertext SHA-256 ≠ `expectedCiphertextSha256` from initiate.
- `409 FILE_CHECKSUM_MISMATCH` — declared `fileChecksum` ≠ assembled-ciphertext SHA-256.
- `409 FILE_VERSION_CONFLICT` — `baseVersionId` mismatch. The uploaded version is **still saved** in S3; the file's `currentVersionId` is unchanged. `details: { "currentVersionId", "conflictVersionId", "conflictDetected": ConflictDetectedPayload }`.
- `409 SESSION_ALREADY_COMPLETED`.
- `410 UPLOAD_SESSION_EXPIRED`.

**SSE event:** `ITEM_CREATED` (new file) or `ITEM_UPDATED` (new version of existing file). On version conflict, `FILE_VERSION_CONFLICT_DETECTED` is emitted in addition to the 409.

### Parent-deletion race

If the destination folder (`parentId` at `/initiate`) is deleted while chunks are being uploaded, the server cancels the session before the client reaches `/complete`. The flow:

1. The delete fires `UPLOAD_CANCELLED` over SSE with `{ uploadId, parentId, fileName, reason: "PARENT_DELETED" }` — see [SSE events](05-sse-events.md#upload_cancelled).
2. The in-progress S3 multipart upload is aborted post-commit.
3. The `upload_sessions` row is removed via FK CASCADE.
4. The subsequent `POST /uploads/{id}/complete` returns `404 NOT_FOUND` (session no longer exists).

**Client guidance:** treat `UPLOAD_CANCELLED` as authoritative when present — do not retry the upload to the same `parentId`. If you only see the 404 on `/complete` (e.g., SSE missed during reconnect), check `GET /sync/status` and consult retained `UPLOAD_CANCELLED` events to distinguish this case from a generic session-expired 404.

---

## Step 5: Cancel (optional)

### DELETE `/uploads/{uploadId}`

Cancel an in-progress session. Aborts the S3 multipart upload, **frees the quota its chunks were reserving immediately**, and emits an `UPLOAD_CANCELLED` SSE event (`reason: "USER_CANCELLED"`) so a different device that started the upload stops cleanly. There is no bulk-cancel endpoint — loop this single `DELETE` to cancel several.

- **Auth:** Required
- **Status:** `204 No Content`

---

## List active uploads

### GET `/uploads`

List the caller's in-flight upload sessions across all their devices. Used by the quota-recovery flow to let the user reclaim reserved quota when an initiate hits `409 STORAGE_QUOTA_EXCEEDED` with `reclaimableBytes > 0`.

- **Auth:** Required
- **Status:** `200 OK`

**Response:** `ActiveUploadDto[]`

```json
[
  {
    "uploadId": "uuid",
    "fileName": "report.pdf",
    "deviceName": "MacBook Pro",
    "plaintextSize": 52428800,
    "reservedBytes": 52428872,
    "status": "IN_PROGRESS",
    "parentId": "uuid-or-null",
    "lastSuccessfulChunk": 6,
    "totalChunks": 10,
    "createdAt": "2026-06-14T10:00:00Z",
    "expiresAt": "2026-06-14T11:00:00Z"
  }
]
```

| Field | Type | Description |
|-------|------|-------------|
| `uploadId` | UUID | Session id; pass to `DELETE /uploads/{id}` to cancel. |
| `fileName` | String | |
| `deviceName` | String? | Friendly label sent on `/initiate`; `null` for sessions started before this field existed. |
| `plaintextSize` | Long | Original cleartext byte count. |
| `reservedBytes` | Long | Quota this session is currently holding (encrypted-envelope size). |
| `status` | String | `INITIATED` (queued) \| `IN_PROGRESS`. |
| `parentId` | UUID? | Destination folder; `null` ⇒ root. |
| `lastSuccessfulChunk` | Int | Highest chunk index the server has accepted (`-1` when none yet). Progress ≈ `(lastSuccessfulChunk + 1) / totalChunks`. |
| `totalChunks` | Int | |
| `createdAt` / `expiresAt` | ISO-8601 | |

Clients group rows by `deviceName` for display. The server never auto-cancels — the choice is always the user's.

---

## Resumable upload strategy

```
1. GET /uploads/{uploadId}/status
2. If status is INITIATED or IN_PROGRESS:
     resume from chunk (lastSuccessfulChunk + 1)
3. If status is COMPLETED: done
4. If status is FAILED or CANCELLED, or you got 410 GONE:
     start a new upload session
```

## Optimistic concurrency on uploads

Two layers exist:

1. **Initiate-time** (`baseVersionId` on `/uploads/initiate`, spec 016): cheap, fails before any S3 work. Recommended for the common case where the client knows the current version ID.
2. **Complete-time** (`baseVersionId` on `/uploads/{id}/complete`): catches races that occurred during the upload. The uploaded ciphertext is preserved as a non-current version even on conflict, so the user can later recover it via [Conflict Resolution](10-conflict-resolution.md).

Both layers return the same `409 FILE_VERSION_CONFLICT` envelope and emit `FILE_VERSION_CONFLICT_DETECTED` over SSE.

## Limits

| Constraint | Value |
|-----------|-------|
| Max file size | 1 GB (1,073,741,824 bytes, encrypted-envelope) |
| Plaintext chunk size | 5 MiB (5,242,880 bytes) — fixed by `foldio.upload.chunk-size-bytes` |
| Encrypted chunk size | 5,242,908 bytes for non-final; ≤ that for the final chunk |
| Per-chunk AEAD overhead | 28 bytes (12-byte nonce + 16-byte tag) |
| Session TTL | 24 hours |
| Per-user storage quota | 10 GB (10,737,418,240 bytes) |
| Signed download URL TTL | 15 minutes |
