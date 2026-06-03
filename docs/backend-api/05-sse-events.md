# Server-Sent Events (SSE)

Foldio pushes real-time sync events over SSE. When a file is created, updated, deleted, or an async batch operation makes progress, the server fans the event out to every active SSE emitter for that user.

## Connecting

### GET `/sync/events`

- **Auth:** Required (Bearer)
- **Content-Type:** `text/event-stream`

```
GET /api/v1/sync/events HTTP/1.1
Authorization: Bearer <access_token>
```

The connection stays open indefinitely. Multiple concurrent connections per user are supported (phone + desktop). The access token is checked at connect time only; you do not need to refresh on the SSE socket itself, but you must refresh on the HTTP API.

### Reconnecting with `Last-Event-ID`

To resume after a disconnect:

```
GET /api/v1/sync/events HTTP/1.1
Authorization: Bearer <access_token>
Last-Event-ID: 12345
```

**Server behaviour:**

1. If `Last-Event-ID` parses as a Long and the event is in the retention window: replays every event with `id > Last-Event-ID`.
2. If the value is unparseable, or the referenced event has fallen out of retention: emits a single `FULL_SYNC_REQUIRED` event and continues with live events.
3. If the header is omitted: starts fresh, no replay.

**Event retention:** sync events are kept for **5 minutes**. After that, a reconnect with `Last-Event-ID` triggers `FULL_SYNC_REQUIRED`.

---

## SSE wire format

Each event:

```
event: ITEM_CREATED
id: 12345
data: {"eventId":12345,"eventType":"ITEM_CREATED","itemId":"uuid","operationId":null,"payload":null,"typedPayload":null,"timestamp":"2026-05-07T10:00:00Z"}

```

- `event:` — value from the `SyncEventType` enum.
- `id:` — sequential event ID (use as `Last-Event-ID` for reconnects). The same value also lives inside `data.eventId`.
- `data:` — JSON-encoded `SyncEventDto`.

### SyncEventDto

```json
{
  "eventId": 12345,
  "eventType": "ITEM_CREATED",
  "itemId": "uuid-or-null",
  "operationId": "uuid-or-null",
  "payload": "json-string-or-null",
  "typedPayload": null,
  "timestamp": "2026-05-07T10:00:00Z"
}
```

| Field | Type | Description |
|------|------|-------------|
| `eventId` | Long | Sequential per user. Persistent until retention expires. |
| `eventType` | `SyncEventType` | One of the 13 enum values below. |
| `itemId` | UUID? | The affected file/folder, when applicable. |
| `operationId` | UUID? | The async batch operation, when applicable. |
| `payload` | String? | **Legacy** wire field. JSON-encoded string for events introduced before spec 015. |
| `typedPayload` | object? | Structured payload for events introduced in spec 015+ (the two `FILE_VERSION_CONFLICT_*` types). For pre-015 events this is `null`; for spec-015+ events it carries the structured form. |
| `timestamp` | Instant | When the event was created. |

> Spec 015 introduced `typedPayload`. During the alias window, conflict events populate **both** `payload` (JSON string) and `typedPayload` (structured) with the same content. The next sync-touching spec will drop `payload`.

---

## Heartbeat

Every 30 seconds the server sends a comment line to keep intermediaries from timing out the connection:

```
: heartbeat

```

Most SSE clients silently discard comments. If you've written your own parser, ignore lines beginning with `:`.

---

## Event types (13)

### ITEM_CREATED

A new file or folder was created.

- `itemId` — the new item.
- `payload` — `null`.

**Triggered by:**

- `POST /files` (folder/file entry).
- `POST /uploads/{id}/complete` (new file uploaded).

**Client action:** fetch via `GET /files/{id}` or refresh the parent listing.

### ITEM_UPDATED

A file or folder was renamed, moved, or got a new current version.

- `itemId` — the updated item.
- `payload` — `null`.

**Triggered by:**

- `PATCH /files/{id}`.
- `POST /files/batch-move`, `POST /files/batch-move-async` (one per success in the batch).
- `POST /uploads/{id}/complete` for new versions.
- `POST /content-items/{id}/versions/{vId}/restore`.

### ITEM_DELETED

A file or folder was deleted.

- `itemId` — the deleted item (the `fileId`).
- `timestamp` — the deletion time (deletedAt).
- `payload` — `null`. There is no `deletedByDeviceId`; the originating device id is never put on the wire (it stays in server logs). Fanned out to **all** of the user's sessions, including the device that issued the delete.

**Triggered by:**

- `DELETE /files/{id}`.
- `POST /files/batch-delete`, `POST /files/batch-delete-async` (one per success).

> **"Deleted Elsewhere" (D2):** join `ITEM_DELETED` for a `fileId` with a local pending upload for that same `fileId` to surface the delete-vs-pending-upload race. If the event was missed (offline past the replay window), the queued upload's `/uploads/initiate` returns `404 FILE_NOT_FOUND` as a secondary trigger. See [Conflict Resolution → Deleted Elsewhere](10-conflict-resolution.md#deleted-elsewhere-d2).

### ITEM_OPERATION_FAILED *(spec 010)*

A specific item in a batch operation failed.

- `itemId` — the item that failed.
- `operationId` — the parent batch operation.
- `payload` — JSON of `ItemOperationFailedPayload`:

```json
{
  "errorCode": "FILE_VERSION_CONFLICT",
  "name": "Q3-report.pdf"
}
```

`errorCode` is one of: `FILE_NOT_FOUND`, `FILE_DUPLICATE_NAME`, `FILE_CIRCULAR_MOVE`, `FILE_ACTIVE_UPLOAD`, `FILE_VERSION_CONFLICT`, `FILE_QUOTA_EXCEEDED` (folder-copy only — per-file quota check during async copy), `GENERIC`.

`operationType` on the parent `OPERATION_*` events may be `MOVE`, `DELETE`, or `COPY`. The per-item failure shape is identical across operation types.

Per-item failures are durable (persisted in `async_operation_failed_items`) and remain readable through the operation status endpoints even after SSE retention has expired.

### UPLOAD_PROGRESS

A chunk was successfully received.

- `itemId` — `null`.
- `payload` — JSON:

```json
{
  "uploadId": "uuid",
  "chunkIndex": 5,
  "totalChunks": 10,
  "fileName": "report.pdf"
}
```

### OPERATION_PROGRESS

Periodic batch progress.

- `operationId` — the async operation.
- `payload` — JSON of `OperationProgressPayload`:

```json
{
  "processed": 5,
  "failed": 1,
  "total": 10,
  "operationType": "MOVE"
}
```

`operationType` is `MOVE`, `DELETE`, or `COPY`.

### OPERATION_COMPLETED

Async batch finished with zero failures.

- `operationId`.
- `payload` — JSON of `OperationCompletedPayload`:

```json
{
  "processed": 10,
  "total": 10,
  "operationType": "MOVE"
}
```

### OPERATION_FAILED

Async batch finished with failures **or** was rejected before the per-item loop.

- `operationId`.
- `payload` — JSON of `OperationFailedPayload`:

```json
{
  "processed": 5,
  "failed": 5,
  "total": 10,
  "operationType": "MOVE",
  "failureKind": "PARTIAL",
  "errorCode": null
}
```

| `failureKind` | When | `processed`/`failed` | `errorCode` |
|---|---|---|---|
| `PRECONDITION` | Rejected before the loop (e.g., target folder vanished). | `0`/`0` | typed `BatchErrorCode` |
| `PARTIAL` | Loop ran; some items failed. | `processed + failed = total`, `failed ≥ 1` | `null` (per-item codes via `ITEM_OPERATION_FAILED`) |

### FULL_SYNC_REQUIRED

The server cannot replay missed events.

- `itemId` — `null`.
- `operationId` — `null`.
- `payload` — `"{}"`.

**Client action:**

1. Call `GET /sync/status` to learn the latest event ID.
2. Refresh local state from `GET /files`, `GET /operations`, etc.
3. Use the latest event ID as `Last-Event-ID` next time.

### SESSION_REVOKED

The user logged out (or had all sessions revoked). After this event the server closes the SSE connection.

- `itemId`/`operationId`/`payload` — all `null`.

**Triggered by:**

- `POST /auth/logout`.
- `POST /auth/password-change/confirm` (invalidates all refresh tokens).

**Client action:** clear local auth state, navigate to login.

### FILE_VERSION_CONFLICT_DETECTED *(spec 016)*

A conflict was detected — either at upload-initiate, upload-complete, or while resolving an existing conflict.

- `itemId` — the file in conflict.
- `typedPayload` — `ConflictDetectedPayload`:

```json
{
  "_type": "ConflictDetected",
  "fileId": "uuid",
  "mine": {
    "versionId": "uuid-or-null",
    "deviceName": "iPhone 15",
    "modifiedAt": "2026-05-07T10:00:00Z",
    "sizeBytes": 52428872
  },
  "theirs": {
    "versionId": "uuid",
    "deviceName": "MacBook",
    "modifiedAt": "2026-05-07T10:01:00Z",
    "sizeBytes": 52428872
  }
}
```

`mine.versionId` is `null` for initiate-time conflicts (no `FileVersion` was allocated yet). The same payload is **also** embedded in the 409 response body's `details.conflictDetected` for the request that triggered it.

### UPLOAD_CANCELLED

The server cancelled an in-flight upload session because its destination folder was deleted. Without this event the uploader would only see a generic 404 on their next `POST /uploads/{id}/complete` and have no way to tell apart "session expired" from "your destination is gone."

- `itemId` — the cancelled upload session's `uploadId` (NOT a `content_items` id).
- `operationId` — `null`.
- `typedPayload` — `UploadCancelledPayload`:

```json
{
  "_type": "UploadCancelled",
  "uploadId": "uuid",
  "parentId": "uuid",
  "fileName": "report.pdf",
  "reason": "PARENT_DELETED"
}
```

`reason` is currently always `PARENT_DELETED`. The field is an enum, so additional causes (e.g. `SESSION_EXPIRED`) can be added later without breaking the wire contract.

**Triggered by:**

- `DELETE /files/{id}` where `{id}` is the destination folder of an active upload.
- `POST /files/batch-delete` / `batch-delete-async` where the batch contains such a folder.
- Recursive case: deleting an ancestor folder also fires the event for each in-flight session in the subtree.

**Server-side guarantees:**

- The associated S3 multipart upload is aborted post-commit (best-effort) — if the surrounding delete transaction rolls back, the upload is left intact.
- The `upload_sessions` row is removed via the existing `parent_id` FK CASCADE; no extra cleanup is needed.
- One `UPLOAD_CANCELLED` event is emitted per session, in addition to the `ITEM_DELETED` event for the folder itself.

**Client action:** clear the local upload UI for `uploadId`, surface a "destination removed" error, and (optionally) prompt the user to retarget the upload to a different folder via a fresh `/uploads/initiate`.

### FILE_VERSION_CONFLICT_RESOLVED *(spec 016)*

A conflict-resolution endpoint succeeded. Cross-device fan-out so other devices clear their conflict UI.

- `itemId` — the file.
- `typedPayload` — `ConflictResolvedPayload`:

```json
{
  "_type": "ConflictResolved",
  "fileId": "uuid",
  "kind": "KEEP_MINE",
  "keepBothState": null,
  "newFileId": null
}
```

For `kind = KEEP_BOTH`:
- `keepBothState = "PENDING"` immediately after `POST /resolve/keep-both`.
- `keepBothState = "FINALIZED"`, `newFileId = "<uuid>"` once the orchestrated re-upload completes.

`kind = RESTORE` never appears here — the existing `restoreVersion` flow does not emit conflict events.

---

## GET `/sync/status`

Snapshot of pending events. Useful after `FULL_SYNC_REQUIRED`.

- **Auth:** Required
- **Status:** `200 OK`

**Query:**

| Param | Type | Notes |
|------|------|-------|
| `afterEventId` | Long? | Counts events with `id > afterEventId`. Omit for total. |

**Response:**

```json
{
  "pendingEventCount": 5,
  "latestEventTimestamp": "2026-05-07T10:00:00Z",
  "latestEventId": 12345
}
```

Both `latestEventTimestamp` and `latestEventId` are `null` if there are no events for this user in the retention window.

---

## Trigger map

| User action | SSE event(s) |
|------------|--------------|
| Create file/folder entry | `ITEM_CREATED` |
| Upload chunk | `UPLOAD_PROGRESS` |
| Complete upload (new file) | `ITEM_CREATED` |
| Complete upload (new version) | `ITEM_UPDATED` |
| Complete upload (conflict) | `FILE_VERSION_CONFLICT_DETECTED` |
| Initiate upload (`baseVersionId` mismatch) | `FILE_VERSION_CONFLICT_DETECTED` |
| Rename / move single item | `ITEM_UPDATED` |
| Delete single item | `ITEM_DELETED` (+ `UPLOAD_CANCELLED` per in-flight upload in the deleted subtree) |
| `POST /files/batch-delete` (sync) | `ITEM_DELETED` per item (+ `UPLOAD_CANCELLED` per in-flight upload in the deleted subtree) |
| `POST /files/batch-move` (sync) | `ITEM_UPDATED` per item |
| `POST /files/batch-delete-async` | `OPERATION_PROGRESS`, `ITEM_DELETED` per success (+ `UPLOAD_CANCELLED` per in-flight upload), `ITEM_OPERATION_FAILED` per failure, terminal `OPERATION_COMPLETED` or `OPERATION_FAILED` |
| `POST /files/batch-move-async` | same with `ITEM_UPDATED` per success |
| `POST /files/{id}/copy` (FILE source, sync 200) | `ITEM_CREATED` for the new file |
| `POST /files/{id}/copy` (FOLDER source, async 202) | `OPERATION_PROGRESS`, `ITEM_CREATED` per successfully copied file, `ITEM_OPERATION_FAILED` per failure (`operationType: "COPY"`), terminal `OPERATION_COMPLETED` or `OPERATION_FAILED` |
| `POST /resolve/keep-mine` (success) | `FILE_VERSION_CONFLICT_RESOLVED` (`kind=KEEP_MINE`) |
| `POST /resolve/keep-mine` (stale base) | `FILE_VERSION_CONFLICT_DETECTED` (and 409) |
| `POST /resolve/keep-theirs` (success) | `FILE_VERSION_CONFLICT_RESOLVED` (`kind=KEEP_THEIRS`) |
| `POST /resolve/keep-theirs` (stale base) | `FILE_VERSION_CONFLICT_DETECTED` (and 409) |
| `POST /resolve/keep-both` | `FILE_VERSION_CONFLICT_RESOLVED` (`kind=KEEP_BOTH, keepBothState=PENDING`) |
| KEEP_BOTH orchestrated re-upload completes | `FILE_VERSION_CONFLICT_RESOLVED` (`kind=KEEP_BOTH, keepBothState=FINALIZED, newFileId=<uuid>`) |
| Restore version | `ITEM_UPDATED` |
| Logout / password-change confirm | `SESSION_REVOKED` + connection closed |

---

## Client implementation guide

1. **Connect** on app launch: `GET /api/v1/sync/events` with the access JWT.
2. **Persist** the most recent `eventId` across restarts.
3. **Reconnect** with `Last-Event-ID` after any disconnect.
4. **Handle `FULL_SYNC_REQUIRED`** by re-fetching the relevant resource trees and resyncing.
5. **Ignore** heartbeat comments (`: heartbeat`).
6. **Refresh tokens** on the HTTP API before access expires; the SSE socket isn't re-authenticated mid-stream.
7. **On `SESSION_REVOKED`** clear local auth and navigate to login.
8. **Prefer `typedPayload`** when present; fall back to parsing `payload` only for older event types.
