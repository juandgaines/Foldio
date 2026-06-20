# F06 — Multi-Device Sync

**Purpose.** Keep every logged-in device current automatically and invisibly, with transparent sync state. *(API: see A05.)*

## Real-time propagation
- Changes made on one device — upload, rename, move, delete, version restore, version delete — propagate automatically to all of the user's other logged-in devices, in the background, with no user action.
- Propagation is delivered over a persistent real-time event stream. Each change produces an event delivered to **all** of the user's active connections (including the device that made the change).
- Each event carries enough information for a device to update its local state without an extra fetch.

## Sync state visibility
- Sync state is always communicated to the user: initializing, in progress (with visible progress), paused, resumed, completed, failed, and conflict-detected.
- A network drop moves sync to a **paused** state and informs the user; reconnection auto-resumes and the resumed state is shown.
- With **Wi-Fi-only** enabled on mobile data, sync does not proceed and shows "waiting for Wi-Fi"; it resumes on Wi-Fi.
- A sync failure after retries shows a failed state with a clear error and a manual retry option.

## Reconnection & catch-up
- On reconnect, a device resumes from where it left off: it replays the events it missed if they are still within the retention window, or is told to perform a full resync if it has fallen too far behind.
- The most recent event is always available, so a device that is already up to date reconnects with no replay and no full resync.
- A device can query how many events have occurred since a given checkpoint to gauge how far behind it is.

## Progress for long-running work
- Uploads emit per-chunk progress events.
- Asynchronous batch operations (large moves/deletes, folder copy) report progress and a single terminal completed/failed result over the stream, rather than blocking an HTTP response.

## Session revoke
- Logging out (or confirming a password change) on any device emits a **session-revoke** event that logs the other affected devices out.
