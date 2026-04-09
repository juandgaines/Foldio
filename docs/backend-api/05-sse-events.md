# Server-Sent Events (SSE)

Foldio uses SSE for real-time sync. When a file is created, updated, deleted, or an upload progresses, the server pushes events to all connected clients for that user.

## Connecting

### GET `/sync/events`

- **Auth:** Required (JWT Bearer)
- **Content-Type:** `text/event-stream`

```
GET /api/v1/sync/events HTTP/1.1
Authorization: Bearer <access_token>
```

The server returns an SSE stream that stays open indefinitely. Multiple concurrent connections per user are supported (e.g., phone + desktop).

### Reconnecting with Last-Event-ID

To resume after a disconnect without missing events:

```
GET /api/v1/sync/events HTTP/1.1
Authorization: Bearer <access_token>
Last-Event-ID: 12345
```

**Server behavior:**
1. If `Last-Event-ID` is found in the event store: replays all events after that ID
2. If `Last-Event-ID` is not found (event expired or invalid): sends a `FULL_SYNC_REQUIRED` event
3. If header is omitted: starts fresh, no replay

**Event retention:** Events are stored for **5 minutes**. After that, they are cleaned up and `Last-Event-ID` replay will trigger `FULL_SYNC_REQUIRED`.

---

## SSE Wire Format

Each event follows the standard SSE format:

```
event: ITEM_CREATED
id: 12345
data: {"eventId":12345,"eventType":"ITEM_CREATED","itemId":"uuid","operationId":null,"payload":null,"timestamp":"2024-01-01T00:00:00Z"}

```

- `event:` — The event type name (from `SyncEventType` enum)
- `id:` — Sequential event ID (use as `Last-Event-ID` for reconnection)
- `data:` — JSON-encoded `SyncEventDto`

### SyncEventDto

```json
{
  "eventId": 12345,
  "eventType": "ITEM_CREATED",
  "itemId": "uuid-or-null",
  "operationId": "uuid-or-null",
  "payload": "json-string-or-null",
  "timestamp": "2024-01-01T00:00:00Z"
}
```

| Field | Type | Description |
|-------|------|-------------|
| `eventId` | Long | Sequential event ID (same as SSE `id:` field) |
| `eventType` | String | One of the 9 `SyncEventType` values |
| `itemId` | UUID? | ID of the affected file/folder (null for some events) |
| `operationId` | UUID? | ID of the async operation (for batch operation events) |
| `payload` | String? | JSON string with event-specific data (see below) |
| `timestamp` | Instant | When the event was created |

---

## Heartbeat

The server sends a heartbeat comment every **30 seconds** to keep the connection alive:

```
: heartbeat

```

This is an SSE comment (starts with `:`). Clients should ignore it — most SSE libraries handle this automatically.

---

## Event Types

### ITEM_CREATED

Fired when a new file or folder is created.

- `itemId` — The new item's UUID
- `payload` — `null`

**Triggered by:**
- `POST /items` (create folder/file entry)
- `POST /uploads/{id}/complete` (new file upload)
- `POST /content-items/{id}/versions/{vId}/fork` (fork version as new file)

**Client action:** Fetch the new item via `GET /items/{id}` or refresh the parent folder listing.

---

### ITEM_UPDATED

Fired when a file or folder is renamed, moved, or gets a new current version.

- `itemId` — The updated item's UUID
- `payload` — `null`

**Triggered by:**
- `PATCH /items/{id}` (rename/move)
- `POST /items/batch-move-async` (batch move)
- `POST /content-items/{id}/versions/{vId}/restore` (version restore)

**Client action:** Re-fetch the item via `GET /items/{id}` to get the latest state.

---

### ITEM_DELETED

Fired when a file or folder is deleted.

- `itemId` — The deleted item's UUID
- `payload` — `null`

**Triggered by:**
- `DELETE /items/{id}`
- `POST /items/batch-delete-async`

**Client action:** Remove the item from local state/cache.

---

### UPLOAD_PROGRESS

Fired after each chunk is successfully uploaded. Useful for showing upload progress on other connected devices.

- `itemId` — `null`
- `payload` — JSON string:

```json
{
  "uploadId": "uuid",
  "chunkIndex": 5,
  "totalChunks": 10,
  "fileName": "document.pdf"
}
```

**Triggered by:** `PUT /uploads/{id}/chunks/{chunkIndex}`

**Client action:** Update upload progress UI. Calculate percentage as `(chunkIndex + 1) / totalChunks * 100`.

---

### OPERATION_PROGRESS

Fired periodically during async batch operations (move/delete).

- `operationId` — The async operation UUID
- `payload` — JSON string:

```json
{
  "processed": 5,
  "failed": 0,
  "total": 10
}
```

**Triggered by:** Async batch move or batch delete in progress.

**Client action:** Update progress bar. Calculate percentage as `processed / total * 100`.

---

### OPERATION_COMPLETED

Fired when an async batch operation finishes successfully.

- `operationId` — The async operation UUID
- `payload` — JSON string:

```json
{
  "processed": 10,
  "total": 10
}
```

**Triggered by:** Successful completion of async batch move or delete.

**Client action:** Dismiss progress UI, refresh affected folder listings.

---

### OPERATION_FAILED

Fired when an async batch operation fails (partially or fully).

- `operationId` — The async operation UUID
- `payload` — JSON string:

```json
{
  "processed": 5,
  "failed": 5,
  "total": 10,
  "error": "5 items failed"
}
```

**Triggered by:** Failure during async batch move or delete.

**Client action:** Show error, optionally poll `GET /items/batch-{op}-async/{operationId}` for details.

---

### FULL_SYNC_REQUIRED

Sent when the server cannot replay missed events (e.g., events expired from the 5-minute retention window).

- `itemId` — `null`
- `operationId` — `null`
- `payload` — `{}`

**Client action:**
1. Call `GET /sync/status` to get the latest event ID
2. Fetch the full item tree via `GET /items` (paginate through all folders)
3. Use the latest event ID as `Last-Event-ID` for subsequent reconnections

---

### SESSION_REVOKED

Sent when the user logs out. The server sends this event and then closes the SSE connection.

- `itemId` — `null`
- `operationId` — `null`
- `payload` — `null`

**Triggered by:** `POST /auth/logout`

**Client action:** Clear local auth state and redirect to login screen.

---

## Sync Status

### GET `/sync/status`

Check how many events are pending and the latest event ID. Useful to determine if a full sync is needed.

- **Auth:** Required
- **Status:** `200 OK`

**Query Parameters:**

| Param | Type | Required | Description |
|-------|------|----------|-------------|
| `afterEventId` | Long | No | Count events after this ID. Omit for full window stats. |

**Response:**

```json
{
  "pendingEventCount": 5,
  "latestEventTimestamp": "2024-01-01T00:00:00Z",
  "latestEventId": 12345
}
```

---

## Event Triggering Map

| User Action | SSE Event(s) |
|------------|--------------|
| Create folder/file entry | `ITEM_CREATED` |
| Upload chunk | `UPLOAD_PROGRESS` |
| Complete upload (new file) | `ITEM_CREATED` |
| Complete upload (new version) | `ITEM_UPDATED` |
| Rename/move item | `ITEM_UPDATED` |
| Delete item | `ITEM_DELETED` |
| Batch move (sync) | `ITEM_UPDATED` per item |
| Batch delete (sync) | `ITEM_DELETED` per item |
| Batch move (async) | `ITEM_UPDATED` per item + `OPERATION_PROGRESS` + `OPERATION_COMPLETED`/`OPERATION_FAILED` |
| Batch delete (async) | `ITEM_DELETED` per item + `OPERATION_PROGRESS` + `OPERATION_COMPLETED`/`OPERATION_FAILED` |
| Restore version | `ITEM_UPDATED` |
| Fork version | `ITEM_CREATED` |
| Logout | `SESSION_REVOKED` + connection closed |

---

## Client Implementation Guide

1. **Connect** on app launch: `GET /api/v1/sync/events` with JWT
2. **Store** the last received `eventId` locally (persist across app restarts)
3. **Reconnect** with `Last-Event-ID` header when connection drops
4. **Handle `FULL_SYNC_REQUIRED`** by fetching the full item tree
5. **Ignore** heartbeat comments (`: heartbeat`)
6. **Refresh token** before the access token expires (2h TTL) — SSE connections authenticate once at connect time
7. **Handle `SESSION_REVOKED`** by clearing auth state and navigating to login
8. **No event filtering** — all event types for the user are sent. Filter client-side if needed.
