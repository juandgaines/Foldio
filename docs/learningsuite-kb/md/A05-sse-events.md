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
