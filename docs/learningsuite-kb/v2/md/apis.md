# Foldio API Reference (v2)

The server wire contract a client developer integrates against. Lists only the endpoints the client actually calls; a few existing-but-uncalled endpoints are noted as such. Each section ends with Swagger-style request/response/error examples. For product behavior see the **Product Specs** document. For section descriptions see the **Index**.

## Contents

- A00 — API Overview & Conventions
- A01 — Auth & Account Endpoints
- A02 — Files, Folders & Search Endpoints
- A03 — Upload Endpoints
- A04 — Version Endpoints
- A05 — SSE Events
- A06 — Storage
- A07 — Conflict Resolution Model
- A08 — Error Reference


<div class="pagebreak"></div>

# A00 — API Overview & Conventions

**Base URL.** All paths are relative to `/api/v1`.

**Auth scheme.** JWT Bearer: `Authorization: Bearer <access_token>`. Access token TTL ~2h; refresh token TTL ~7d; inactivity timeout ~30d since last use. Refresh tokens are single-use and rotated on every `/auth/refresh`; replaying a consumed refresh token revokes all of the user's refresh tokens. Public auth endpoints need no token.

**Ownership masking.** A resource that exists but isn't owned by the caller returns **404** (never 403). Cross-user collection queries return empty pages.

**Error envelope.** Every error returns:
```json
{ "code": "ERROR_CODE_STRING", "message": "Human-readable", "details": null }
```
`details` may be null or carry structured info (validation field maps, conflict payloads, retry hints). See A08 for codes.

**Rate limiting.** `429 RATE_LIMITED` with header `Retry-After: <seconds>` and `details: { retryAfterMillis }`. Applies to auth endpoints.

## Pagination
- **Cursor-based** (files, recents, search, operations): response `{ items, nextCursor, hasMore }`; query `cursor` (opaque — do not parse) + `limit`. `nextCursor` is null when `hasMore=false`.
- **Page-based** (versions only): response `{ items, page, hasMore }`; query `page` (default 0) + `limit`.

## Shared enums
- **FileType:** `FOLDER | REGULAR`. (The old value `FILE` was renamed to `REGULAR`.)
- **FileKind** (derived from `mimeType`, never persisted): `IMAGE | VIDEO | AUDIO | DOCUMENT | ARCHIVE | OTHER`.
- **UploadStatus:** `INITIATED | IN_PROGRESS | COMPLETED | FAILED | CANCELLED`.
- **AsyncOperationStatus:** `IN_PROGRESS | COMPLETED | FAILED`.
- **operationType:** `MOVE | DELETE | COPY`.
- **SyncEventType (13):** `ITEM_CREATED, ITEM_UPDATED, ITEM_DELETED, ITEM_OPERATION_FAILED, UPLOAD_PROGRESS, OPERATION_PROGRESS, OPERATION_COMPLETED, OPERATION_FAILED, FULL_SYNC_REQUIRED, SESSION_REVOKED, FILE_VERSION_CONFLICT_DETECTED, UPLOAD_CANCELLED` (+ a reserved value). See A05.

## Core DTO: FileDto
| Field | Type | Notes |
|---|---|---|
| `id` | UUID | |
| `type` | FileType | `FOLDER` or `REGULAR` |
| `name` | String | |
| `parentId` | UUID? | null = root |
| `mimeType` | String? | null for folders |
| `sizeBytes` | Long? | encrypted-envelope size; null for folders |
| `currentVersionId` | UUID? | |
| `createdAt`/`updatedAt` | Instant | |
| `plaintextSize`,`chunkSize`,`chunkCount` | Long?/Int?/Int? | populated only by `GET /files/{id}`; omitted in list responses |

**Limits (typical):** max file size 1 GB; per-user storage quota ~10 GB; signed download URL TTL ~15 min; upload session TTL ~24h.


<div class="pagebreak"></div>

# A01 — Auth & Account Endpoints

All paths under `/api/v1`. *(Feature context: F01, F10.)*

## Authentication (`/auth`)

| Method | Path | Auth | Purpose |
|---|---|---|---|
| POST | `/auth/params` | No | Fetch salt + KDF params for an email |
| POST | `/auth/register` | No | Create pending account + send verification email (→202) |
| GET | `/auth/verify` | No | Email verification link (→204) |
| POST | `/auth/verify/resend` | No | Resend verification email (always →204) |
| POST | `/auth/login` | No | Exchange auth key for tokens + wrapped master key |
| POST | `/auth/refresh` | No* | Rotate access + refresh tokens |
| POST | `/auth/logout` | Yes | Revoke refresh token + close SSE (→204) |
| POST | `/auth/password-change` | Yes | Phase 1: stage new credential, email confirm (→202) |
| POST | `/auth/password-change/confirm` | No* | Phase 2: promote staged credential (→204) |

\* the token/refresh-token in the body is the credential.

- **POST /auth/params** — req `{ email }`; resp `{ salt, kdfFunction:"argon2id", kdfMemoryKb, kdfIterations, kdfParallelism, outputBytes }`. Unknown emails get a deterministic synthetic salt (no enumeration).
- **POST /auth/register** — req `{ email, authKey, salt, kdfFunction, kdfMemoryKb, kdfIterations, kdfParallelism, wrappedMasterKey }`; resp `{ status:"PENDING_VERIFICATION" }`. Errors: `400 VALIDATION_ERROR`, `400 AUTH_KDF_MISMATCH`, `409 AUTH_EMAIL_CONFLICT`.
- **GET /auth/verify** — query `token`; →204. Error `400 AUTH_VERIFICATION_TOKEN_INVALID`.
- **POST /auth/verify/resend** — req `{ email }`; always →204 (no enumeration).
- **POST /auth/login** — req `{ email, authKey }`; resp `{ userId, accessToken, refreshToken, wrappedMasterKey, salt, kdfFunction, kdfMemoryKb, kdfIterations, kdfParallelism }`. Error `401 AUTH_INVALID_CREDENTIALS` (single generic code for unknown email / unverified / wrong key).
- **POST /auth/refresh** — req `{ refreshToken }`; resp `{ userId, accessToken, refreshToken }` (no master key re-emitted). Errors `401 AUTH_TOKEN_INVALID | AUTH_TOKEN_EXPIRED | AUTH_INACTIVITY_EXPIRED | AUTH_TOKEN_REUSE` (reuse revokes all refresh tokens).
- **POST /auth/logout** — req `{ refreshToken }`; emits `SESSION_REVOKED` to the user's SSE connections.
- **POST /auth/password-change** (phase 1) — req `{ oldAuthKey, newAuthKey, newSalt, newKdfFunction, newKdfMemoryKb, newKdfIterations, newKdfParallelism, newWrappedMasterKey }` (re-wraps the *same* master key); →202, no body. Errors `400 VALIDATION_ERROR`, `400 AUTH_KDF_MISMATCH`, `401 AUTH_INVALID_CREDENTIALS`.
- **POST /auth/password-change/confirm** (phase 2) — req `{ token }`; →204; invalidates all refresh tokens and emits `SESSION_REVOKED`. Error `401 INVALID_PASSWORD_CHANGE_TOKEN` (generic).

There is **no** password-reset / forgot-password endpoint.

## Account (`/account`)

| Method | Path | Auth | Purpose |
|---|---|---|---|
| GET | `/account` | Yes | Get profile → `{ email, createdAt }` |

- **GET /account** — returns the authenticated user's email and account creation date. Account info is read-only.

> **Not called by the client:** `PATCH /account` (email/password update) — password changes go through the two-phase `/auth/password-change` flow, and there is no in-app email change.

## Examples

### POST /auth/params

**Request**
```json
{ "email": "user@example.com" }
```

**Response `200`**
```json
{
  "salt": "base64-16-bytes",
  "kdfFunction": "argon2id",
  "kdfMemoryKb": 65536,
  "kdfIterations": 3,
  "kdfParallelism": 1,
  "outputBytes": 32
}
```

**Error `429`**
```json
{ "code": "RATE_LIMITED", "message": "Rate limit exceeded", "details": { "retryAfterMillis": 30000 } }
```

### POST /auth/register

**Request**
```json
{
  "email": "user@example.com",
  "authKey": "base64-32-bytes",
  "salt": "base64-16-bytes",
  "kdfFunction": "argon2id",
  "kdfMemoryKb": 65536,
  "kdfIterations": 3,
  "kdfParallelism": 1,
  "wrappedMasterKey": "base64-60-bytes"
}
```

**Response `202`**
```json
{ "status": "PENDING_VERIFICATION" }
```

**Error `409`**
```json
{ "code": "AUTH_EMAIL_CONFLICT", "message": "Email already registered", "details": null }
```

### GET /auth/verify

**Request** (query string)
```
GET /api/v1/auth/verify?token=550e8400-e29b-41d4-a716-446655440000
```

**Response `204`** — No Content (empty body)

**Error `400`**
```json
{ "code": "AUTH_VERIFICATION_TOKEN_INVALID", "message": "Verification token is unknown, expired, or already consumed", "details": null }
```

### POST /auth/verify/resend

**Request**
```json
{ "email": "user@example.com" }
```

**Response `204`** — No Content (always, to preserve no-enumeration)

**Error `429`**
```json
{ "code": "RATE_LIMITED", "message": "Rate limit exceeded", "details": { "retryAfterMillis": 30000 } }
```

### POST /auth/login

**Request**
```json
{ "email": "user@example.com", "authKey": "base64-32-bytes" }
```

**Response `200`**
```json
{
  "userId": "uuid",
  "accessToken": "eyJhbGciOi…",
  "refreshToken": "opaque-jwt",
  "wrappedMasterKey": "base64-60-bytes",
  "salt": "base64-16-bytes",
  "kdfFunction": "argon2id",
  "kdfMemoryKb": 65536,
  "kdfIterations": 3,
  "kdfParallelism": 1
}
```

**Error `401`**
```json
{ "code": "AUTH_INVALID_CREDENTIALS", "message": "Invalid credentials", "details": null }
```

### POST /auth/refresh

**Request**
```json
{ "refreshToken": "opaque-jwt" }
```

**Response `200`**
```json
{ "userId": "uuid", "accessToken": "eyJhbGciOi…", "refreshToken": "opaque-jwt" }
```

**Error `401`**
```json
{ "code": "AUTH_TOKEN_REUSE", "message": "Refresh token already consumed; all sessions revoked", "details": null }
```

### POST /auth/logout

**Request**
```json
{ "refreshToken": "opaque-jwt" }
```

**Response `204`** — No Content (emits `SESSION_REVOKED` over SSE and closes emitters)

**Error `401`**
```json
{ "code": "AUTH_INVALID_CREDENTIALS", "message": "Invalid credentials", "details": null }
```

### POST /auth/password-change

**Request**
```json
{
  "oldAuthKey": "base64-32-bytes",
  "newAuthKey": "base64-32-bytes",
  "newSalt": "base64-16-bytes",
  "newKdfFunction": "argon2id",
  "newKdfMemoryKb": 65536,
  "newKdfIterations": 3,
  "newKdfParallelism": 1,
  "newWrappedMasterKey": "base64-60-bytes"
}
```

**Response `202`** — Accepted (no body; confirmation email enqueued)

**Error `401`**
```json
{ "code": "AUTH_INVALID_CREDENTIALS", "message": "oldAuthKey does not match the current credential", "details": null }
```

### POST /auth/password-change/confirm

**Request**
```json
{ "token": "base64-url-token" }
```

**Response `204`** — No Content (promotes staged bundle; invalidates all refresh tokens)

**Error `401`**
```json
{ "code": "INVALID_PASSWORD_CHANGE_TOKEN", "message": "Token is unknown, expired, or already consumed", "details": null }
```

### GET /account

**Response `200`**
```json
{ "email": "user@example.com", "createdAt": "2026-04-12T08:00:00Z" }
```

**Error `401`**
```json
{ "code": "AUTH_INVALID_CREDENTIALS", "message": "Bearer token invalid", "details": null }
```


<div class="pagebreak"></div>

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


<div class="pagebreak"></div>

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


<div class="pagebreak"></div>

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


<div class="pagebreak"></div>

# A05 — SSE Events

All paths under `/api/v1`; all require auth. *(Feature context: F06.)*

| Method | Path | Purpose |
|---|---|---|
| GET | `/sync/events` | Open the real-time event stream (`text/event-stream`) |
| GET | `/sync/status` | Snapshot of pending events since a checkpoint |

## Which signal is authoritative (HTTP response vs SSE)
- **Synchronous calls** (auth, files CRUD, sync batch, upload initiate/chunk/complete, versions): the **HTTP response — including its status/error code — is the authoritative result for the device that made the call.** Act on it directly; don't wait for an SSE echo. SSE then *fans the resulting change out to all of the user's devices* (including an echo on the originating connection) so every device converges.
- **Asynchronous batch operations** (`batch-delete-async`, `batch-move-async`, folder copy): the HTTP call only returns `202 Accepted` with an `operationId` — it carries **no** per-item result. Here **SSE is the primary path**: progress, per-item success/failure, and the single terminal `OPERATION_COMPLETED`/`OPERATION_FAILED` arrive only over the stream (see A06).
- **Conflicts:** the device that hit the conflict resolves from the **`409 FILE_VERSION_CONFLICT`** on its upload call (see A07). The `FILE_VERSION_CONFLICT_DETECTED` SSE event is the **cross-device fan-out** of that conflict (so the user's *other* devices show it) plus an older-server fallback — it is idempotent with the 409-derived record, not the resolution trigger.

## Stream behavior
- Auth is checked once at connect; the stream stays open past token expiry, but **reconnecting** needs a fresh access token. Multiple concurrent connections per user are allowed and all receive every event (including the originating connection).
- Reconnect with header `Last-Event-ID: <n>`: the server replays events with `id > n` if still within the retention window; if the cursor is unparseable or too old it sends a single `FULL_SYNC_REQUIRED` then resumes live; if omitted, no replay.
- Events are retained for a short window (default ~5 min); additionally each user's single most-recent event is preserved indefinitely so an up-to-date client reconnects with no replay and no full resync.
- Idle connections receive periodic heartbeat comment lines (default ~30s) — lines beginning with `:` are ignored.

## Wire format
Each event has `event:` (the SyncEventType), `id:` (Long; use as `Last-Event-ID`), and `data:` carrying **SyncEventDto**: `{ eventId, eventType, itemId?, operationId?, payload?(JSON string), typedPayload?(structured), timestamp }`. Prefer `typedPayload` when present.

## Event types & payloads
| Event | Carries | Notes |
|---|---|---|
| `ITEM_CREATED` | itemId | new file/folder; from create, upload (new file), file copy |
| `ITEM_UPDATED` | itemId | from rename/move, batch-move, upload (new version), restore, overwrite |
| `ITEM_DELETED` | itemId (deleted), timestamp | fanned to all sessions incl. deleter |
| `ITEM_OPERATION_FAILED` | itemId, operationId, `{errorCode, name}` | per-item async failure (durable) |
| `UPLOAD_PROGRESS` | `{uploadId, chunkIndex, totalChunks, fileName}` | per chunk |
| `OPERATION_PROGRESS` | operationId, `{processed, failed, total, operationType}` | async batch |
| `OPERATION_COMPLETED` | operationId, `{processed, total, operationType}` | zero failures |
| `OPERATION_FAILED` | operationId, `{processed, failed, total, operationType, failureKind, errorCode}` | see A06 |
| `FULL_SYNC_REQUIRED` | (none) | client re-syncs via `/sync/status` + re-list |
| `SESSION_REVOKED` | (none) | from logout / password-change confirm; connection then closes |
| `FILE_VERSION_CONFLICT_DETECTED` | itemId, `ConflictDetectedPayload` | **cross-device fan-out** of a conflict (so the user's *other* devices surface it) + older-server fallback. The device that hit the conflict acts on the `409` from its own upload call (see A07), not on this event; idempotent with the 409-derived record |
| `UPLOAD_CANCELLED` | itemId = uploadId, `{uploadId, parentId?, fileName, reason}` | `reason` ∈ `PARENT_DELETED | USER_CANCELLED` |

## Sync status
**GET /sync/status** — query `afterEventId?` (counts events with `id >` it; omit = total). Resp `{ pendingEventCount, latestEventTimestamp?, latestEventId? }`. Used after `FULL_SYNC_REQUIRED` to gauge catch-up.

Transport is SSE only (no WebSocket).

## Examples

### GET /sync/events

**Request**
```http
GET /api/v1/sync/events HTTP/1.1
Authorization: Bearer <access_token>
Last-Event-ID: 12344
```

**Response `200`** — `Content-Type: text/event-stream`. Each frame is `event:` / `id:` / `data:` lines followed by a blank line:

```http
event: ITEM_CREATED
id: 12345
data: {"eventId":12345,"eventType":"ITEM_CREATED","itemId":"uuid","operationId":null,"payload":null,"typedPayload":null,"timestamp":"2026-05-07T10:00:00Z"}

event: OPERATION_FAILED
id: 12346
data: {"eventId":12346,"eventType":"OPERATION_FAILED","itemId":null,"operationId":"op-uuid","payload":"{\"processed\":5,\"failed\":5,\"total\":10,\"operationType\":\"MOVE\",\"failureKind\":\"PARTIAL\",\"errorCode\":null}","typedPayload":null,"timestamp":"2026-05-07T10:05:00Z"}

event: FILE_VERSION_CONFLICT_DETECTED
id: 12347
data: {"eventId":12347,"eventType":"FILE_VERSION_CONFLICT_DETECTED","itemId":"file-uuid","operationId":null,"payload":"{…}","typedPayload":{"_type":"ConflictDetected","fileId":"file-uuid","mine":{"versionId":null,"deviceName":"iPhone 15","modifiedAt":"2026-05-07T10:00:00Z","sizeBytes":52428872},"theirs":{"versionId":"uuid","deviceName":"MacBook","modifiedAt":"2026-05-07T10:01:00Z","sizeBytes":52428872}},"timestamp":"2026-05-07T10:01:00Z"}

: heartbeat
```

**Error `401`**
```json
{ "code": "AUTH_INVALID_CREDENTIALS", "message": "Bearer token invalid", "details": null }
```

### GET /sync/status

**Request** (query string)
```
GET /api/v1/sync/status?afterEventId=12340
```

**Response `200`**
```json
{ "pendingEventCount": 5, "latestEventTimestamp": "2026-05-07T10:00:00Z", "latestEventId": 12345 }
```

**Error `401`**
```json
{ "code": "AUTH_INVALID_CREDENTIALS", "message": "Bearer token invalid", "details": null }
```


<div class="pagebreak"></div>

# A06 — Storage

All paths under `/api/v1`; require auth. *(Feature context: F09, F02.)*

## Storage usage (`/storage`)
**GET /storage/usage** → `StorageUsageDto`:
| Field | Type | Meaning |
|---|---|---|
| `totalBytes` | Long | quota (~10 GiB) |
| `usedBytes` | Long | all stored bytes (current + non-current versions) |
| `versionHistoryBytes` | Long | bytes of non-current versions only |
| `breakdown` | Map<FileKind,Long> | current-version bytes per kind; **all six keys always present** |
| `reservedBytes` | Long | bytes reserved by in-flight uploads (counts toward quota, not in `usedBytes`) |
| `availableBytes` | Long | `max(0, totalBytes − usedBytes − reservedBytes)` |
| `activeUploadCount` | Int | in-flight uploads |

Invariant: `sum(breakdown.values()) + versionHistoryBytes == usedBytes`. Use `availableBytes` for true free space. MIME→kind mapping: `image/*`→IMAGE, `video/*`→VIDEO, `audio/*`→AUDIO, an explicit document list (Office/OpenDocument/`text/*`/json/rtf/pdf)→DOCUMENT, an explicit archive list (zip/tar/gzip/7z/rar)→ARCHIVE, everything else (incl. null/unknown/`application/octet-stream`)→OTHER.

## Async operation results (delivered via SSE, not polling)
The client **starts** async batch work via `POST /files/batch-delete-async`, `POST /files/batch-move-async`, or a folder `POST /files/{id}/copy` (see A02), then consumes progress and the final outcome entirely over the SSE stream (see A05) — there is no polling. Relevant SSE events:
- `OPERATION_PROGRESS` → `{ processed, failed, total, operationType(MOVE|DELETE|COPY) }`.
- Per-item success → `ITEM_DELETED` / `ITEM_UPDATED` / `ITEM_CREATED`; per-item failure → `ITEM_OPERATION_FAILED` with `{ errorCode, name }`.
- Exactly one terminal event: `OPERATION_COMPLETED` or `OPERATION_FAILED`.
- `OPERATION_FAILED` carries `failureKind`: `PRECONDITION` (rejected before any item processed, with a typed top-level `errorCode`) or `PARTIAL` (the per-item loop ran and ≥1 item failed; per-item codes ride the per-item events).
- Per-item `errorCode` enum: `FILE_NOT_FOUND | FILE_DUPLICATE_NAME | FILE_CIRCULAR_MOVE | FILE_ACTIVE_UPLOAD | FILE_VERSION_CONFLICT | FILE_QUOTA_EXCEEDED | GENERIC`.

> **Omitted (not used by the client):** the operations discovery endpoint `GET /operations` and the per-operation poll endpoints (`GET /files/batch-*-async/{id}`, `GET /files/copy-async/{id}`). Async results are observed via SSE instead.

## Examples

### GET /storage/usage

**Response `200`**
```json
{
  "totalBytes": 10737418240,
  "usedBytes": 6442450944,
  "versionHistoryBytes": 1073741824,
  "breakdown": {
    "IMAGE": 2147483648, "VIDEO": 1610612736, "AUDIO": 268435456,
    "DOCUMENT": 1073741824, "ARCHIVE": 268435456, "OTHER": 0
  },
  "reservedBytes": 524288000,
  "availableBytes": 3770679296,
  "activeUploadCount": 2
}
```

**Error `401`**
```json
{ "code": "AUTH_INVALID_CREDENTIALS", "message": "Bearer token invalid", "details": null }
```


<div class="pagebreak"></div>

# A07 — Conflict Resolution Model

*(Feature context: F07.)* There are **no dedicated `/resolve/*` endpoints** — resolution is a client decision built on the normal upload flow plus an `overwrite` flag.

## Detection (optimistic concurrency)
A conflict is reported to the uploading client as a **`409 FILE_VERSION_CONFLICT`** on the upload call itself, at two points:
1. **`POST /uploads/initiate`** with `baseVersionId` set and stale → zero-bandwidth pre-check; **no session is created and no bytes are sent**.
2. **`POST /uploads/{id}/complete`** (residual race) → the uploaded ciphertext is preserved as a **non-current** version; `currentVersionId` does not advance.

For new files (no `baseVersionId`) the OCC check is skipped.

> **On the device that hit the conflict, the 409 is the authoritative path; the SSE event is for cross-device fan-out.** The 409 response body already carries the full conflict payload, so the uploading device surfaces and resolves the conflict **immediately from the 409** — it does not wait for the SSE round-trip. The `FILE_VERSION_CONFLICT_DETECTED` SSE event exists so the user's **other** devices also see the conflict (cross-device fan-out), and as a fallback for older servers that emit only the event; it is **idempotent** with the 409-derived record (same payload, keyed by `fileId`). It is **not** the resolution trigger — resolution is always **local**, via the upload flow + `overwrite` flag (below). In short: act on the 409 for the acting device; the event is how the conflict propagates to that user's other sessions.

## Conflict payload
The 409 body's `details.conflictDetected` and the SSE `typedPayload` carry the same **ConflictDetectedPayload**:
```
{ _type:"ConflictDetected", fileId,
  mine:   { versionId(null at initiate-time), deviceName, modifiedAt, sizeBytes },
  theirs: { versionId, deviceName, modifiedAt, sizeBytes } }
```
`mine` = the race loser, `theirs` = the race winner. Filenames are omitted (fetch via `GET /files/{id}`).

## The three client-side resolutions
- **Keep mine (overwrite):** retry `POST /uploads/initiate` with `overwrite: true`. The server skips OCC at both initiate and complete and advances `currentVersionId` unconditionally on completion; the previous head becomes non-current history. `baseVersionId` is ignored. No "resolved" event — other devices reconcile from the normal `ITEM_UPDATED`. The UI should warn first (no after-the-fact race auditing).
- **Keep theirs:** no server call — drop the local bytes. Any version saved at complete-time stays in history (can be deleted later).
- **Keep both:** re-encrypt under a fresh `(fileId, versionId)` + wrapped key and `POST /uploads/initiate` with a **different `fileName`**, no `baseVersionId`, no `overwrite` → a new, independent content item.

## "Deleted elsewhere" race
No endpoint; synthesized client-side from (1) an `ITEM_DELETED` SSE joined with a local pending upload, and (2) `404 FILE_NOT_FOUND` at `/uploads/initiate` (only when `baseVersionId` was set). Choices: discard (local only) or save-as-new (`/uploads/initiate` without `baseVersionId`).

## Examples

### POST /uploads/initiate — conflict detected (`409`)

A default (non-overwrite) initiate that fails the zero-bandwidth OCC check. The `details.conflictDetected` carries the `ConflictDetectedPayload` — this 409 is all the acting device needs to surface and resolve. (The server also fans a `FILE_VERSION_CONFLICT_DETECTED` SSE event out to the user's other devices; idempotent with this 409, not a separate resolution step.)

**Request**
```json
{
  "fileName": "report.pdf", "fileSize": 1474616, "mimeType": "application/pdf",
  "checksum": "sha256:…", "plaintextSize": 1474588, "chunkSize": 5242880, "chunkCount": 1,
  "expectedCiphertextSha256": "…", "wrappedDek": "…", "baseVersionId": "uuid-client-last-saw"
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
      "mine": { "versionId": null, "deviceName": "iPhone 15", "modifiedAt": "2026-05-07T10:00:00Z", "sizeBytes": 52428872 },
      "theirs": { "versionId": "uuid", "deviceName": "MacBook", "modifiedAt": "2026-05-07T10:01:00Z", "sizeBytes": 52428872 }
    }
  }
}
```

### POST /uploads/initiate — overwrite retry ("Keep my edits")

Re-send with `overwrite: true`. The server skips OCC at both initiate and complete; `baseVersionId` is ignored.

**Request**
```json
{
  "fileName": "report.pdf", "fileSize": 1474616, "mimeType": "application/pdf",
  "checksum": "sha256:…", "plaintextSize": 1474588, "chunkSize": 5242880, "chunkCount": 1,
  "expectedCiphertextSha256": "…", "wrappedDek": "…", "overwrite": true
}
```

**Response `200`**
```json
{ "uploadId": "uuid", "chunkSize": 5242880, "totalChunks": 1, "expiresAt": "2026-05-08T10:00:00Z" }
```


<div class="pagebreak"></div>

# A08 — Error Reference

Every error uses the envelope `{ code, message, details }` (`details` may be null or structured). A resource that exists but isn't the caller's returns **404**, never 403.

## Authentication
| Code | HTTP | When |
|---|---|---|
| `AUTH_INVALID_CREDENTIALS` | 401 | login failure (generic: unknown / unverified / wrong key); wrong old key on change |
| `AUTH_TOKEN_INVALID` | 401 | bad/garbage refresh token |
| `AUTH_TOKEN_EXPIRED` | 401 | refresh token past TTL |
| `AUTH_INACTIVITY_EXPIRED` | 401 | refresh token inactive too long |
| `AUTH_TOKEN_REUSE` | 401 | consumed refresh token replayed (revokes all) |
| `AUTH_EMAIL_CONFLICT` | 409 | registering an existing email |
| `AUTH_KDF_MISMATCH` | 400 | client KDF params don't match server policy |
| `AUTH_VERIFICATION_TOKEN_INVALID` | 400 | bad/expired verification token |
| `INVALID_PASSWORD_CHANGE_TOKEN` | 401 | bad/expired password-change token (generic) |

## Files & Versions
| Code | HTTP | When |
|---|---|---|
| `FILE_NOT_FOUND` | 404 | missing or not owned |
| `FILE_DUPLICATE_NAME` | 409 | name collision in the same parent |
| `FILE_CIRCULAR_MOVE` | 409 | moving a folder into its own descendant |
| `FILE_ACTIVE_UPLOAD` | 409 | deleting an item with an in-flight upload |
| `FILE_VERSION_CONFLICT` | 409 | OCC mismatch (`details:{currentVersionId,…}`) |
| `FILE_QUOTA_EXCEEDED` | 409 | per-item quota fail in folder copy (delivered via SSE `ITEM_OPERATION_FAILED`) |
| `VERSION_IS_CURRENT` | 409 | deleting the current version |
| `VERSION_IS_PINNED` | 409 | deleting a pinned version |
| `INVALID_LIST_PARAM` | 400 | bad sort/order/kind/cursor (`details:{parameter}`) |

## Upload
| Code | HTTP | When |
|---|---|---|
| `FILE_TOO_LARGE` | 400 | declared size > 1 GB (`details:{maxBytes}`) |
| `CHUNK_CHECKSUM_MISMATCH` | 400 | chunk body checksum mismatch |
| `INVALID_CHUNK_SIZE` | 400 | wrong chunk size (`details:{expectedSize,…}`) |
| `CHUNK_INDEX_OUT_OF_RANGE` | 400 | index ≥ totalChunks |
| `CIPHERTEXT_CHECKSUM_MISMATCH` | 400 | assembled ciphertext hash mismatch |
| `INVALID_COMPLETE_REQUEST` | 400 | malformed complete request |
| `FILE_CHECKSUM_MISMATCH` | 409 | declared vs computed file checksum mismatch |
| `WRONG_CHUNK_INDEX` | 409 | out-of-order chunk (`details:{expectedChunkIndex,…}`) |
| `STORAGE_QUOTA_EXCEEDED` | 409 | upload exceeds quota (`details:{quotaBytes,…}`) |
| `SESSION_ALREADY_COMPLETED` | 409 | chunk/complete after completion |
| `UPLOAD_SESSION_EXPIRED` | 410 | session past TTL |

## Generic
| Code | HTTP | When |
|---|---|---|
| `VALIDATION_ERROR` | 400 | invalid body/params, malformed JSON |
| `RATE_LIMITED` | 429 | throttled (`Retry-After`, `details:{retryAfterMillis}`) |
| `INTERNAL_ERROR` / `S3_ERROR` | 500 | server-side failure |

## Examples

### 401 — AUTH_INVALID_CREDENTIALS
```json
{ "code": "AUTH_INVALID_CREDENTIALS", "message": "Invalid credentials", "details": null }
```

### 409 — FILE_DUPLICATE_NAME
```json
{ "code": "FILE_DUPLICATE_NAME", "message": "An item with this name exists in the target folder", "details": null }
```

### 409 — STORAGE_QUOTA_EXCEEDED (with details)
```json
{
  "code": "STORAGE_QUOTA_EXCEEDED",
  "message": "Upload would exceed the per-user quota",
  "details": { "quotaBytes": 10737418240, "storedBytes": 6442450944, "reservedBytes": 524288000, "requestedBytes": 52428872, "reclaimableBytes": 524288000 }
}
```

### 400 — VALIDATION_ERROR (field map)
```json
{ "code": "VALIDATION_ERROR", "message": "Validation failed", "details": { "email": "Invalid email format", "authKey": "authKey is required" } }
```

### 429 — RATE_LIMITED (`Retry-After: 30`)
```json
{ "code": "RATE_LIMITED", "message": "Rate limit exceeded", "details": { "retryAfterMillis": 30000 } }
```
