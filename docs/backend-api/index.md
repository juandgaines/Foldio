# Foldio API Documentation

> Base URL: `/api/v1`
> Auth: JWT Bearer token in `Authorization` header (except public auth endpoints)

## Table of Contents

| # | Section | File | Description |
|---|---------|------|-------------|
| 0 | [API Overview](00-overview.md) | `00-overview.md` | Base URL, auth scheme, error format, enums, pagination |
| 1 | [Authentication](01-authentication.md) | `01-authentication.md` | Register, login, refresh, logout, password reset (6 endpoints) |
| 2 | [Account](02-account.md) | `02-account.md` | Get and update account (2 endpoints) |
| 3 | [Items (Files & Folders)](03-items.md) | `03-items.md` | CRUD, recents, batch ops, download (12 endpoints) |
| 4 | [File Upload Flow](04-upload-flow.md) | `04-upload-flow.md` | Chunked upload walkthrough with sequence diagram (5 endpoints) |
| 5 | [SSE Events](05-sse-events.md) | `05-sse-events.md` | Real-time sync events, all 9 event types, reconnection (2 endpoints) |
| 6 | [Version Management](06-versions.md) | `06-versions.md` | Version history, restore, pin, fork, cleanup (7 endpoints) |
| 7 | [Search](07-search.md) | `07-search.md` | Full-text item search (1 endpoint) |
| 8 | [Storage](08-storage.md) | `08-storage.md` | Storage quota usage (1 endpoint) |
| 9 | [Error Reference](09-errors.md) | `09-errors.md` | All error codes, HTTP statuses, and error response format |

## Quick Reference: All Endpoints

| Method | Path | Auth | Section |
|--------|------|------|---------|
| POST | `/auth/register` | No | [Auth](01-authentication.md) |
| POST | `/auth/login` | No | [Auth](01-authentication.md) |
| POST | `/auth/refresh` | No | [Auth](01-authentication.md) |
| POST | `/auth/logout` | Yes | [Auth](01-authentication.md) |
| POST | `/auth/password-reset/request` | No | [Auth](01-authentication.md) |
| POST | `/auth/password-reset/confirm` | No | [Auth](01-authentication.md) |
| GET | `/account` | Yes | [Account](02-account.md) |
| PATCH | `/account` | Yes | [Account](02-account.md) |
| GET | `/items` | Yes | [Items](03-items.md) |
| POST | `/items` | Yes | [Items](03-items.md) |
| GET | `/items/{id}` | Yes | [Items](03-items.md) |
| PATCH | `/items/{id}` | Yes | [Items](03-items.md) |
| DELETE | `/items/{id}` | Yes | [Items](03-items.md) |
| GET | `/items/recents` | Yes | [Items](03-items.md) |
| POST | `/items/batch-delete` | Yes | [Items](03-items.md) |
| POST | `/items/batch-move` | Yes | [Items](03-items.md) |
| POST | `/items/batch-delete-async` | Yes | [Items](03-items.md) |
| POST | `/items/batch-move-async` | Yes | [Items](03-items.md) |
| GET | `/items/batch-delete-async/{operationId}` | Yes | [Items](03-items.md) |
| GET | `/items/batch-move-async/{operationId}` | Yes | [Items](03-items.md) |
| GET | `/items/{id}/download` | Yes | [Items](03-items.md) |
| POST | `/uploads/initiate` | Yes | [Upload](04-upload-flow.md) |
| PUT | `/uploads/{uploadId}/chunks/{chunkIndex}` | Yes | [Upload](04-upload-flow.md) |
| GET | `/uploads/{uploadId}/status` | Yes | [Upload](04-upload-flow.md) |
| POST | `/uploads/{uploadId}/complete` | Yes | [Upload](04-upload-flow.md) |
| DELETE | `/uploads/{uploadId}` | Yes | [Upload](04-upload-flow.md) |
| GET | `/sync/events` | Yes | [SSE](05-sse-events.md) |
| GET | `/sync/status` | Yes | [SSE](05-sse-events.md) |
| GET | `/content-items/{id}/versions` | Yes | [Versions](06-versions.md) |
| GET | `/content-items/{id}/versions/{vId}/download-url` | Yes | [Versions](06-versions.md) |
| POST | `/content-items/{id}/versions/{vId}/restore` | Yes | [Versions](06-versions.md) |
| PATCH | `/content-items/{id}/versions/{vId}` | Yes | [Versions](06-versions.md) |
| DELETE | `/content-items/{id}/versions/{vId}` | Yes | [Versions](06-versions.md) |
| POST | `/content-items/{id}/versions/{vId}/fork` | Yes | [Versions](06-versions.md) |
| POST | `/content-items/{id}/versions/cleanup` | Yes | [Versions](06-versions.md) |
| GET | `/search` | Yes | [Search](07-search.md) |
| GET | `/storage/usage` | Yes | [Storage](08-storage.md) |
