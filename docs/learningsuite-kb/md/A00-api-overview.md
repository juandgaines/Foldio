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
