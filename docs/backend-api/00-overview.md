# API Overview

## Base URL

All endpoints are prefixed with `/api/v1`.

## Authentication

Most endpoints require a JWT Bearer token in the `Authorization` header:

```
Authorization: Bearer <access_token>
```

**Public endpoints** (no token required):
- `POST /api/v1/auth/register`
- `POST /api/v1/auth/login`
- `POST /api/v1/auth/refresh`
- `POST /api/v1/auth/password-reset/request`
- `POST /api/v1/auth/password-reset/confirm`

**Token lifecycle:**
- Access token TTL: 2 hours
- Refresh token TTL: 7 days
- Inactivity timeout: 30 days

When a resource exists but does not belong to the requesting user, the API returns **404** (never 403) to avoid confirming the resource's existence.

## Error Response Format

All errors return the same JSON envelope:

```json
{
  "code": "ERROR_CODE_STRING",
  "message": "Human-readable error message",
  "details": {}
}
```

- `code` — Machine-readable error identifier (e.g., `VALIDATION_ERROR`, `FILE_TOO_LARGE`)
- `message` — Human-readable description
- `details` — Optional object with additional context (e.g., field-level validation errors, conflict details)

See [Error Reference](09-errors.md) for the full error code table.

## Pagination

### Cursor-based (Items, Search)

Used by `GET /items` and `GET /search`:

```json
{
  "items": [...],
  "nextCursor": "opaque-cursor-string",
  "hasMore": true
}
```

Query parameters:
- `cursor` (optional) — Opaque cursor from previous response's `nextCursor`
- `limit` (optional) — Page size (default varies by endpoint)

### Page-based (Versions)

Used by `GET /content-items/{id}/versions`:

```json
{
  "items": [...],
  "page": 0,
  "hasMore": true
}
```

Query parameters:
- `page` (optional, default: 0)
- `limit` (optional, default: 50)

## Common Enums

### ContentItemType

```
FOLDER | FILE
```

### UploadStatus

```
INITIATED | IN_PROGRESS | COMPLETED | FAILED | CANCELLED
```

### AsyncOperationStatus

```
IN_PROGRESS | COMPLETED | FAILED
```

### SyncEventType

```
ITEM_CREATED | ITEM_UPDATED | ITEM_DELETED | UPLOAD_PROGRESS |
OPERATION_PROGRESS | OPERATION_COMPLETED | OPERATION_FAILED |
FULL_SYNC_REQUIRED | SESSION_REVOKED
```

## Common Response Types

### ContentItemDto

Returned by most item endpoints:

```json
{
  "id": "uuid",
  "type": "FILE",
  "name": "document.pdf",
  "parentId": "uuid | null",
  "mimeType": "application/pdf | null",
  "sizeBytes": 52428800,
  "currentVersionId": "uuid | null",
  "createdAt": "2024-01-01T00:00:00Z",
  "updatedAt": "2024-01-01T00:00:00Z"
}
```

- `parentId` — `null` for root-level items
- `mimeType`, `sizeBytes`, `currentVersionId` — `null` for folders

### TokenDto

Returned by register, login, and refresh:

```json
{
  "userId": "uuid",
  "accessToken": "jwt-string",
  "refreshToken": "opaque-string",
  "onboardingCompleted": false
}
```
