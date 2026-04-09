# 11. User Settings

## 11.1 Overview

**Problem statement**
Users need control over how the app behaves — specifically around account information, network usage, local storage, and sync preferences. Settings is the control panel for the app's configurable behavior.

**Goals**
- Allow account information to be viewed and edited
- Allow the user to control sync connectivity preferences
- Allow manual sync trigger
- Allow manual cache clearing
- Allow logout

**Out of scope**
- Upload quality configuration — quality is fixed by the app
- Push notification configuration
- Theme or appearance settings

---

## 11.2 Behavioral Requirements

> **Why this matters:** Sync over mobile data has a real cost for users on metered plans. The Wi-Fi-only setting exists because users need to control when that cost is incurred, and the app cannot make that decision for them.

- The system must allow users to view their current account information
- The system must allow users to edit their account information
- The system must allow users to configure whether sync is permitted over mobile data or restricted to Wi-Fi only
- The system must allow users to manually trigger a sync at any time
- The system must allow users to clear the local cache from settings without affecting their cloud data
- The system must allow users to log out from settings

---

## 11.3 Acceptance Checklist

**Account information**
- [ ] The user's current email address is visible in settings
- [ ] The user can update their account information and the change is reflected immediately
- [ ] The updated information is persisted on the server
- [ ] Updating email or password requires the user to enter their current password for verification (the UI includes a "current password" confirmation field)
- [ ] If the current password is omitted or incorrect, the API returns `403 INVALID_CURRENT_PASSWORD` and the UI shows a clear error message

**Sync connectivity setting**
- [ ] Enabling the Wi-Fi-only sync toggle pauses sync immediately when the device is on mobile data
- [ ] A "waiting for Wi-Fi" indicator is shown when sync is paused due to the Wi-Fi-only setting
- [ ] When the device connects to Wi-Fi, sync resumes automatically
- [ ] Disabling the Wi-Fi-only sync toggle while on mobile data resumes sync immediately

**Manual sync**
- [ ] Triggering a manual sync shows a visible progress indicator while sync runs
- [ ] The completed state is shown when sync finishes
- [ ] **Implementation note:** There is no dedicated `POST /sync/trigger` endpoint. "Manual sync" is implemented client-side as: (a) call `GET /sync/status` to check pending events, (b) disconnect and reconnect the SSE stream (`GET /sync/events`) to force re-sync via `Last-Event-ID` replay, or (c) if `FULL_SYNC_REQUIRED` is received, re-fetch the full item tree via `GET /items`. The progress indicator reflects the SSE reconnection and data re-fetch progress, not a server-side sync job.

**Cache clearing**
- [ ] Tapping "clear cache" in settings shows a confirmation step before any data is removed
- [ ] After confirming, all local cached data is cleared
- [ ] Cloud data is completely unaffected after clearing the local cache

**Logout**
- [ ] Tapping logout returns the user to the login screen
- [ ] The session is invalidated on the server after logout
- [ ] Reopening the app after logout does not restore the session

---

## 11.4 Implementation Notes

### Account API

Account endpoints are under `/api/v1/account`. See `docs/backend-api/02-account.md` for full request/response details.

| Endpoint | Method | Purpose |
|---|---|---|
| `/account` | GET | Get current account info (email, createdAt) |
| `/account` | PATCH | Update email or password. Requires `currentPassword` field for verification |

**PATCH /account request fields:**
- `email` (optional) — new email, must be valid format
- `newPassword` (optional) — new password, same rules as registration (min 9 chars, uppercase, lowercase, digit, special char)
- `currentPassword` (required) — current password for verification

At least one of `email` or `newPassword` must be provided alongside `currentPassword`.

**Error codes:** `403 INVALID_CURRENT_PASSWORD`, `400 NO_FIELDS_TO_UPDATE`, `400 EMAIL_ALREADY_IN_USE`, `400 VALIDATION_ERROR`.

### Manual Sync Mechanism

There is no server-side sync trigger endpoint. The client implements manual sync by:

1. **Check status:** `GET /sync/status` (optionally with `afterEventId` query param) to see if events are pending
2. **Reconnect SSE:** Disconnect the existing SSE connection and reconnect to `GET /sync/events` with the `Last-Event-ID` header set to the last processed event ID. The server replays missed events.
3. **Handle full sync:** If the server responds with a `FULL_SYNC_REQUIRED` event (events expired from the 5-minute retention window), fetch the full item tree via paginated `GET /items` calls.

The progress indicator in the UI reflects steps 2 and 3 — SSE reconnection and data re-fetch — not a server-side job.

See `docs/backend-api/05-sse-events.md` for SSE connection details, reconnection protocol, and event types.

---
