# 6. Multi-Device Sync

## 6.1 Overview

**Problem statement**
A cloud storage app that requires manual refresh to see changes from another device is broken by definition. Sync must be automatic, invisible when healthy, and transparent when it is not. The user should never wonder whether what they see is current.

**Goals**
- Automatically propagate all file and folder changes across all logged-in devices
- Communicate sync state at all times: initializing, in progress, paused, completed, failed, and conflict detected
- Respect the user's connectivity preferences (Wi-Fi-only setting)

**Out of scope**
- Real-time collaborative editing
- Conflict-free replicated data types (CRDT)
- Offline write queue — sync requires an active connection in v1

---

## 6.2 Behavioral Requirements

> **Why this matters:** Users expect that what they see on one device reflects what they did on another. If they upload a file on their phone and it is not visible on their tablet five minutes later, something is broken — regardless of whether the system is technically correct underneath.

- Changes made on one device — uploads, renames, moves, deletes — must be automatically reflected on all other devices logged in to the same account
- Sync must happen in the background without requiring any action from the user
- The system must communicate the sync state clearly at all times, covering: initializing, in progress with visible progress, paused, resumed, completed, failed, and conflict detected
- Sync must respect the user's connectivity setting — if Wi-Fi-only is enabled, sync must not proceed over mobile data

---

## 6.3 Acceptance Checklist

**Change propagation**
- [ ] A file uploaded on one device appears on all other logged-in devices automatically
- [ ] A file renamed on one device shows the updated name on all other devices automatically
- [ ] A file moved on one device reflects the new location on all other devices automatically
- [ ] A file deleted on one device is removed from all other devices automatically

**Sync state communication**
- [ ] The sync state is visible to the user while the app is open
- [ ] A progress indicator is visible while a sync operation is in progress (per-transfer progress in the app-global sync pill / Sync screen; there is no single overall "N% of tree synced" bar — sync state is communicated via connection status + active-transfer progress)
- [ ] The completed state is shown when sync finishes

**Connectivity handling**
- [ ] When the network drops, sync transitions to a paused state and the user is informed
- [ ] When connectivity returns, sync resumes automatically and the resumed state is communicated
- [ ] When Wi-Fi-only sync is enabled and the device is on mobile data, the sync state shows "waiting for Wi-Fi" and no sync operations proceed
- [ ] When the device connects to Wi-Fi, sync resumes automatically

**Failure**
- [ ] When a sync operation fails after retries, the sync state transitions to failed with a clear error message
- [ ] A manual retry option is presented when sync has failed

---

## 6.4 Implementation Notes

**SSE endpoint**

```
GET /api/v1/sync/events
Headers: Authorization: Bearer {accessToken}
         Last-Event-ID: {lastEventId}   ← include on reconnect
Produces: text/event-stream
```

Authentication is validated once at connection time. The stream stays open regardless of
access token expiry — no per-event re-auth. Reconnection after a disconnect requires a
fresh valid access token.

**SSE event catalogue**

| Event type | When emitted | Key payload fields |
|---|---|---|
| `ITEM_CREATED` | File or folder created (upload complete or folder POST) | `itemId`, `timestamp` |
| `ITEM_UPDATED` | Rename, move, restore, pin change | `itemId`, `timestamp` |
| `ITEM_DELETED` | Single or batch delete | `itemId`, `timestamp` |
| `UPLOAD_PROGRESS` | After each chunk accepted by the server | `uploadId`, `chunkIndex`, `totalChunks`, `fileName` |
| `OPERATION_PROGRESS` | During async batch move / batch delete | `operationId`, `processed`, `failed`, `total` |
| `OPERATION_COMPLETED` | Async batch operation finished successfully | `operationId`, `processed`, `total` |
| `OPERATION_FAILED` | Async batch operation failed (partial or full) | `operationId`, `processed`, `failed`, `total`, `error` |
| `FULL_SYNC_REQUIRED` | Client reconnected with an expired/unknown Last-Event-ID | — |
| `SESSION_REVOKED` | User logged out (from any device) | — |

**`UPLOAD_PROGRESS` note**: emitted on every device watching the account, not just
the uploading device. Use it to show a real-time progress bar for uploads initiated
on other devices. These events are informational — clients may skip them during replay.

**Reconnect replay**

On reconnect, include `Last-Event-ID` header with the last received numeric event ID.
The server replays all persisted events after that ID (default retention: 5 minutes).
If the ID is expired or unknown, `FULL_SYNC_REQUIRED` is sent — the client must then
call `GET /api/v1/items` to rebuild its local state.

**Session revocation**

When `SESSION_REVOKED` is received, the client must immediately clear local auth state
(tokens, session storage) and navigate to the login screen. The server closes the SSE
connection after sending this event. This is triggered by `POST /auth/logout` from any
device on the same account.

**Sync status endpoint**

```
GET /api/v1/sync/status?afterEventId={lastEventId}
→ { pendingEventCount, latestEventTimestamp, latestEventId }
```

- `afterEventId` (optional query param) — count events after this ID; omit for full window stats
- `pendingEventCount` — number of events pending since the given ID
- `latestEventTimestamp` — ISO 8601 timestamp of the most recent event
- `latestEventId` — the highest sequential event ID in the server's event store

---

---

---
