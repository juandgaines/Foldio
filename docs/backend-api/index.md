# Foldio API Documentation

> Base URL: `/api/v1`
> Auth: JWT Bearer token in `Authorization` header (except public auth endpoints)
> Last updated: 2026-06-01 (per-version DEK + file/folder copy — spec 019 / ADR-023)

## Table of Contents

| # | Section | File | Description |
|---|---------|------|-------------|
| 0 | [API Overview](00-overview.md) | `00-overview.md` | Base URL, auth scheme, error envelope, enums, pagination, common DTOs |
| 1 | [Authentication](01-authentication.md) | `01-authentication.md` | Zero-knowledge auth: params, register, verify, login, refresh, logout, password change (10 endpoints) |
| 2 | [Account](02-account.md) | `02-account.md` | Get account; legacy update endpoint (2 endpoints) |
| 3 | [Files & Folders](03-items.md) | `03-items.md` | List/create/get/update/delete, recents, sync + async batch ops, file/folder copy, download (15 endpoints) |
| 4 | [File Upload Flow](04-upload-flow.md) | `04-upload-flow.md` | Chunked encrypted upload walkthrough (5 endpoints) |
| 5 | [SSE Events](05-sse-events.md) | `05-sse-events.md` | Real-time sync, all 13 event types, typed payloads, reconnection (2 endpoints) |
| 6 | [Version Management](06-versions.md) | `06-versions.md` | Version history, restore, pin, cleanup (6 endpoints) |
| 7 | [Search](07-search.md) | `07-search.md` | Full-text item search (1 endpoint) |
| 8 | [Storage](08-storage.md) | `08-storage.md` | Storage quota usage with breakdown by FileKind (1 endpoint) |
| 9 | [Error Reference](09-errors.md) | `09-errors.md` | All error codes, HTTP statuses, error envelope shape |
| 10 | [Conflict Resolution](10-conflict-resolution.md) | `10-conflict-resolution.md` | Stateless KEEP_MINE / KEEP_THEIRS / KEEP_BOTH (3 endpoints) |
| 11 | [Async Operations](11-operations.md) | `11-operations.md` | Discovery endpoint for batch operations (1 endpoint) |

## Quick Reference: All Endpoints

| Method | Path | Auth | Section |
|--------|------|------|---------|
| POST | `/auth/params` | No | [Auth](01-authentication.md) |
| POST | `/auth/register` | No | [Auth](01-authentication.md) |
| GET  | `/auth/verify` | No | [Auth](01-authentication.md) |
| POST | `/auth/verify/resend` | No | [Auth](01-authentication.md) |
| POST | `/auth/login` | No | [Auth](01-authentication.md) |
| POST | `/auth/refresh` | No | [Auth](01-authentication.md) |
| POST | `/auth/logout` | Yes | [Auth](01-authentication.md) |
| POST | `/auth/password-change` | Yes | [Auth](01-authentication.md) |
| POST | `/auth/password-change/confirm` | No | [Auth](01-authentication.md) |
| GET  | `/account` | Yes | [Account](02-account.md) |
| PATCH | `/account` | Yes | [Account](02-account.md) |
| GET  | `/files` | Yes | [Files](03-items.md) |
| POST | `/files` | Yes | [Files](03-items.md) |
| GET  | `/files/{id}` | Yes | [Files](03-items.md) |
| PATCH | `/files/{id}` | Yes | [Files](03-items.md) |
| DELETE | `/files/{id}` | Yes | [Files](03-items.md) |
| GET  | `/files/recents` | Yes | [Files](03-items.md) |
| POST | `/files/batch-delete` | Yes | [Files](03-items.md) |
| POST | `/files/batch-move` | Yes | [Files](03-items.md) |
| POST | `/files/batch-delete-async` | Yes | [Files](03-items.md) |
| POST | `/files/batch-move-async` | Yes | [Files](03-items.md) |
| GET  | `/files/batch-delete-async/{operationId}` | Yes | [Files](03-items.md) |
| GET  | `/files/batch-move-async/{operationId}` | Yes | [Files](03-items.md) |
| POST | `/files/{id}/copy` | Yes | [Files](03-items.md) |
| GET  | `/files/copy-async/{operationId}` | Yes | [Files](03-items.md) |
| GET  | `/files/{id}/download` | Yes | [Files](03-items.md) |
| POST | `/uploads/initiate` | Yes | [Upload](04-upload-flow.md) |
| PUT  | `/uploads/{uploadId}/chunks/{chunkIndex}` | Yes | [Upload](04-upload-flow.md) |
| GET  | `/uploads/{uploadId}/status` | Yes | [Upload](04-upload-flow.md) |
| POST | `/uploads/{uploadId}/complete` | Yes | [Upload](04-upload-flow.md) |
| DELETE | `/uploads/{uploadId}` | Yes | [Upload](04-upload-flow.md) |
| GET  | `/sync/events` | Yes | [SSE](05-sse-events.md) |
| GET  | `/sync/status` | Yes | [SSE](05-sse-events.md) |
| GET  | `/content-items/{fileId}/versions` | Yes | [Versions](06-versions.md) |
| GET  | `/content-items/{fileId}/versions/{versionId}/download-url` | Yes | [Versions](06-versions.md) |
| POST | `/content-items/{fileId}/versions/{versionId}/restore` | Yes | [Versions](06-versions.md) |
| PATCH | `/content-items/{fileId}/versions/{versionId}` | Yes | [Versions](06-versions.md) |
| DELETE | `/content-items/{fileId}/versions/{versionId}` | Yes | [Versions](06-versions.md) |
| POST | `/content-items/{fileId}/versions/cleanup` | Yes | [Versions](06-versions.md) |
| POST | `/files/{fileId}/versions/resolve/keep-mine` | Yes | [Conflicts](10-conflict-resolution.md) |
| POST | `/files/{fileId}/versions/resolve/keep-theirs` | Yes | [Conflicts](10-conflict-resolution.md) |
| POST | `/files/{fileId}/versions/resolve/keep-both` | Yes | [Conflicts](10-conflict-resolution.md) |
| GET  | `/operations` | Yes | [Operations](11-operations.md) |
| GET  | `/search` | Yes | [Search](07-search.md) |
| GET  | `/storage/usage` | Yes | [Storage](08-storage.md) |

## What changed since the April 2026 docs

- **Per-version DEK (spec 019 / [ADR-023](../decisions/023-per-version-dek-envelope-encryption.md)).** Uploads now require a `wrappedDek` field on `/uploads/initiate` (base64 AES-GCM wrap of a fresh per-version data-encryption key under the user's masterKey). Every read endpoint that returns version info now includes `wrappedDek` + chunk geometry — see [`GET /files/{id}/download`](03-items.md#get-filesiddownload), [`FileVersionDto`](06-versions.md#fileversiondto), [`VersionDownloadUrlDto`](06-versions.md#get-content-itemsfileidversionsversioniddownload-url). New endpoint [`POST /files/{id}/copy`](03-items.md#post-filessourcefileidcopy) duplicates files (sync 200) or folders (async 202) by server-side byte-copy of ciphertext + `wrappedDek` — no client re-encryption. New [`GET /files/copy-async/{operationId}`](03-items.md#get-filescopy-asyncoperationid) polls folder-copy progress; SSE `OPERATION_*` events gain `operationType: "COPY"` alongside `MOVE`/`DELETE`. The previously-broken [`POST /content-items/{fileId}/versions/{versionId}/restore`](06-versions.md#post-content-itemsfileidversionsversionidrestore) is now correct under ZK because ciphertext + `wrappedDek` are byte-copied together. See [zero-knowledge-auth-guide-v5 §14](../zero-knowledge-auth-guide-v5.md) for the rationale.
- **Zero-knowledge auth (specs 007 + 008).** Login no longer takes a plaintext password. The client derives an `authKey` from the password using Argon2id parameters fetched via `/auth/params`. Registration is two-phase (register → email verify) and password reset has been replaced by a token-gated `/auth/password-change` flow. See [Authentication](01-authentication.md).
- **`/items` is now `/files`.** Every items endpoint moved. The `type` enum value `FILE` was renamed to `REGULAR`. See [Files](03-items.md).
- **Zero-knowledge content encryption (spec 011).** Uploads carry encrypted chunks; the request DTO gained `plaintextSize`, `chunkSize`, `chunkCount`, `expectedCiphertextSha256`. See [Upload](04-upload-flow.md).
- **Stateless conflict resolution (spec 016).** New endpoints under `/files/{fileId}/versions/resolve/...` plus two new SSE events (`FILE_VERSION_CONFLICT_DETECTED`, `FILE_VERSION_CONFLICT_RESOLVED`). The `/fork` endpoint was removed. See [Conflict Resolution](10-conflict-resolution.md).
- **Storage breakdown (spec 012).** `GET /storage/usage` now returns a per-`FileKind` breakdown.
- **Files filters & sort (spec 014).** `GET /files` now accepts `sort`, `order`, `kind`.
- **Async operation discovery (spec 010).** New `GET /operations` endpoint. Async batch operations now expose durable `failedItemsDetail` and a typed `ITEM_OPERATION_FAILED` SSE event.
- **`SyncEventType` grew from 9 to 13 values**, and event payloads gained a typed `typedPayload` field alongside the legacy `payload` string. The latest addition is `UPLOAD_CANCELLED`, fired when an in-flight upload's destination folder is deleted. See [SSE Events](05-sse-events.md).
