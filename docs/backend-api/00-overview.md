# API Overview

## Base URL

All endpoints are prefixed with `/api/v1`.

## Authentication

Most endpoints require a JWT Bearer access token in the `Authorization` header:

```
Authorization: Bearer <access_token>
```

**Public endpoints** (no token required):

- `POST /api/v1/auth/params`
- `POST /api/v1/auth/register`
- `GET  /api/v1/auth/verify`
- `POST /api/v1/auth/verify/resend`
- `POST /api/v1/auth/login`
- `POST /api/v1/auth/refresh`
- `POST /api/v1/auth/password-change/confirm` (token-gated; no bearer)

**Token lifecycle:**

- Access token TTL: **2 hours**
- Refresh token TTL: **7 days**
- Inactivity timeout (refresh): **30 days** since `lastUsedAt`

Refresh tokens are single-use; the server rotates them on every `/auth/refresh`. If a previously consumed refresh token is presented again, the server treats it as theft and revokes every refresh token for that user (see [Authentication](01-authentication.md)).

When a resource exists but does not belong to the requesting user, the API returns **404** (never 403) to avoid confirming the resource's existence.

## Error Response Format

Every error returns the same JSON envelope (`ErrorResponse`):

```json
{
  "code": "ERROR_CODE_STRING",
  "message": "Human-readable error message",
  "details": null
}
```

- `code` — Machine-readable identifier (e.g., `VALIDATION_ERROR`, `FILE_VERSION_CONFLICT`).
- `message` — Human-readable description.
- `details` — Optional. Field-level validation errors, conflict details, retry hints, etc. May be `null`.

See [Error Reference](09-errors.md) for the full code table.

### Rate limiting (HTTP 429)

Auth-related endpoints (`/auth/params`, `/auth/register`, `/auth/login`, `/auth/verify/resend`, `/auth/password-change`, `/auth/password-change/confirm`) are rate limited. On excess, the server returns:

```http
HTTP/1.1 429 Too Many Requests
Retry-After: 30
```
```json
{
  "code": "RATE_LIMITED",
  "message": "Rate limit exceeded",
  "details": { "retryAfterMillis": 30000 }
}
```

The `Retry-After` header value is in seconds; `details.retryAfterMillis` is the precise backoff. Buckets, thresholds, and decay times are documented per-endpoint in [Authentication](01-authentication.md).

## Pagination

### Cursor-based (Files, Search, Recents, Operations)

Used by `GET /files`, `GET /files/recents`, `GET /search`, `GET /operations`:

```json
{
  "items": [/* … */],
  "nextCursor": "opaque-cursor-string",
  "hasMore": true
}
```

Query parameters:

- `cursor` (optional) — Opaque cursor from the previous response's `nextCursor`.
- `limit` (optional) — Page size; default varies by endpoint.

The cursor is opaque; clients must not parse it. It encodes the sort key plus a tiebreaker (e.g., `(createdAt, id)` for operations).

### Page-based (Versions only)

Used by `GET /content-items/{fileId}/versions`:

```json
{
  "items": [/* … */],
  "page": 0,
  "hasMore": true
}
```

Query parameters: `page` (default 0) and `limit` (default 50).

## Common Enums

### FileType

```
FOLDER | REGULAR
```

> Spec 012 renamed the regular-file value `FILE` → `REGULAR`. The enum value is the JSON wire form.

### FileKind

Wire-only enum used by `StorageUsageDto.breakdown` and the `kind` query parameter on `/files`. Computed from `mimeType`; never persisted.

```
IMAGE | VIDEO | AUDIO | DOCUMENT | ARCHIVE | OTHER
```

### UploadStatus

```
INITIATED | IN_PROGRESS | COMPLETED | FAILED | CANCELLED
```

### AsyncOperationStatus

```
IN_PROGRESS | COMPLETED | FAILED
```

> No `PENDING` value — async operations transition straight from creation into `IN_PROGRESS`.

### SyncEventType (13 values)

```
ITEM_CREATED                   ITEM_UPDATED                ITEM_DELETED
ITEM_OPERATION_FAILED          UPLOAD_PROGRESS             OPERATION_PROGRESS
OPERATION_COMPLETED            OPERATION_FAILED            FULL_SYNC_REQUIRED
SESSION_REVOKED                FILE_VERSION_CONFLICT_DETECTED
FILE_VERSION_CONFLICT_RESOLVED UPLOAD_CANCELLED
```

`ITEM_OPERATION_FAILED` was added by spec 010, `FILE_VERSION_CONFLICT_*` by spec 016, and `UPLOAD_CANCELLED` by the parent-deletion race fix. See [SSE Events](05-sse-events.md).

### ConflictResolutionKind

```
KEEP_MINE | KEEP_THEIRS | KEEP_BOTH | RESTORE
```

Carried in resolution-success responses and on `FILE_VERSION_CONFLICT_RESOLVED` payloads. (`RESTORE` is reserved and never appears on a `ConflictResolvedPayload` — restore does not produce a conflict record.)

## Common Response Types

### FileDto

Returned by every files endpoint that exposes a single item or a list of items.

```json
{
  "id": "uuid",
  "type": "REGULAR",
  "name": "document.pdf",
  "parentId": "uuid-or-null",
  "mimeType": "application/pdf",
  "sizeBytes": 52428872,
  "currentVersionId": "uuid-or-null",
  "createdAt": "2026-05-07T10:00:00Z",
  "updatedAt": "2026-05-07T10:00:00Z",
  "plaintextSize": 52428800,
  "chunkSize": 5242880,
  "chunkCount": 10
}
```

| Field | Type | Notes |
|------|------|-------|
| `id` | UUID | |
| `type` | `FOLDER` \| `REGULAR` | |
| `name` | String | |
| `parentId` | UUID? | `null` for root-level items |
| `mimeType` | String? | `null` for folders |
| `sizeBytes` | Long? | **Encrypted-envelope size** on the wire (`plaintextSize + chunkCount * 28`). `null` for folders. |
| `currentVersionId` | UUID? | `null` for folders |
| `createdAt` | Instant | |
| `updatedAt` | Instant | |
| `plaintextSize` | Long? | Spec 011. Original cleartext byte count. `null` for folders. |
| `chunkSize` | Int? | Spec 011. Plaintext chunk size used for encryption. `null` for folders. |
| `chunkCount` | Int? | Spec 011. Total encrypted chunks. `null` for folders. |

> The single-item endpoint `GET /files/{id}` populates the ZK fields from the current version. List endpoints may omit them — check each section.

### LoginResponseDto

Returned by `POST /auth/login` only.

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

The KDF parameters and salt are echoed back so the client can derive the master-key wrapping key without an extra round trip.

### TokenDto

Returned by `POST /auth/refresh` only.

```json
{
  "userId": "uuid",
  "accessToken": "eyJhbGciOi…",
  "refreshToken": "opaque-jwt"
}
```

`/auth/refresh` does **not** re-emit the wrapped master key — the client already has it from login.

### ErrorResponse

See [Error Response Format](#error-response-format) above.
