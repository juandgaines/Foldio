# Async Operations

`/api/v1/operations` is a unified discovery endpoint for the user's async batch operations (move, delete, and folder-copy). Useful for showing a "background tasks" UI, reconciling state after `FULL_SYNC_REQUIRED`, or surfacing failures that happened while the client was offline.

> Per-item failure detail (`failedItemsDetail`) is **durable** (spec 010): it survives the 5-minute SSE retention window, persisted in `async_operation_failed_items`. Use this endpoint when you need to recover failure context the client missed over SSE.

## GET `/operations`

List async operations on the authenticated user's account, newest first.

- **Auth:** Required
- **Status:** `200 OK`

**Query parameters:**

| Param | Type | Default | Description |
|-------|------|---------|-------------|
| `status` | String | — | Comma-separated list of `AsyncOperationStatus` values: `IN_PROGRESS`, `COMPLETED`, `FAILED`. Combine: `?status=IN_PROGRESS,FAILED`. Omit for all. |
| `since` | Instant (ISO-8601) | — | Filter to operations created after this timestamp. |
| `cursor` | String | — | Opaque keyset cursor from the previous response's `nextCursor`. |
| `limit` | Int | `50` | Page size. |

**Response:** `OperationListDto`

```json
{
  "items": [
    {
      "operationId": "uuid",
      "operationType": "MOVE",
      "status": "FAILED",
      "totalItems": 50,
      "processedItems": 30,
      "failedItems": 20,
      "createdAt": "2026-05-07T10:00:00Z",
      "completedAt": "2026-05-07T10:05:00Z"
    }
  ],
  "nextCursor": "opaque-cursor",
  "hasMore": true
}
```

### OperationSummaryDto

| Field | Type | Notes |
|------|------|-------|
| `operationId` | UUID | |
| `operationType` | `MOVE` \| `DELETE` \| `COPY` | `COPY` is the async branch of `POST /files/{id}/copy` (folder source). |
| `status` | `IN_PROGRESS` \| `COMPLETED` \| `FAILED` | |
| `totalItems` | Int | |
| `processedItems` | Int | Successes during the per-item loop. |
| `failedItems` | Int | Failures during the per-item loop. |
| `createdAt` | Instant | |
| `completedAt` | Instant? | `null` until the operation reaches a terminal state. |

The summary intentionally **does not** include the per-item failure list — fetch it through the corresponding `GET /files/batch-{move,delete}-async/{operationId}` endpoint (or `GET /files/copy-async/{operationId}` for COPY operations), which returns `failedItemsDetail` plus the typed `failureKind` and (for `PRECONDITION` failures) `errorCode`.

### Pagination

Cursor-based, keyset-style. The cursor encodes `(createdAt, operationId)` of the last item; pass it as `?cursor=…` to continue. The server returns `nextCursor = null` when `hasMore = false`.

**Errors:**

- `400 VALIDATION_ERROR` — invalid `status` value or unparseable `since`.

---

## When to use which endpoint

| Need | Use |
|------|-----|
| Discover all of a user's async operations | `GET /operations` |
| Poll a specific operation's progress + per-item failures | `GET /files/batch-delete-async/{operationId}`, `GET /files/batch-move-async/{operationId}`, or `GET /files/copy-async/{operationId}` |
| React to live progress / completion | SSE `OPERATION_PROGRESS`, `OPERATION_COMPLETED`, `OPERATION_FAILED`, per-item `ITEM_OPERATION_FAILED` (each carries `operationType`: `MOVE`, `DELETE`, or `COPY`) |

`GET /operations` is the recovery path: if the user starts an async batch on phone and inspects status from desktop, this endpoint surfaces it; if the client missed `OPERATION_FAILED` over SSE, this endpoint plus the per-operation poll surfaces the same data with the same durability guarantee.
