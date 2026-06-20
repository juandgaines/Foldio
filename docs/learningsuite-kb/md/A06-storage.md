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
