# 11. User Settings

## 11.1 Overview

**Problem statement**
Users need control over how the app behaves — specifically around account information, network usage, local storage, and sync preferences. Settings is the control panel for the app's configurable behavior.

**Goals**
- Allow account information to be **viewed** (email, created date). Account editing is not a v1 goal — see §11.2; password changes are handled by the auth password-change flow, not Settings.
- Allow the user to control sync connectivity preferences
- Allow manual sync trigger _(⚠ not implemented — sync is automatic/continuous via SSE; no "Sync now" affordance ships. Reconciliation decision pending — see §11.3 Manual sync.)_
- Allow manual cache clearing
- Allow logout

**Out of scope**
- Upload quality configuration — quality is fixed by the app
- Push notification configuration
- Theme or appearance settings

---

## 11.2 Behavioral Requirements

> **Why this matters:** Sync over mobile data has a real cost for users on metered plans. The Wi-Fi-only setting exists because users need to control when that cost is incurred, and the app cannot make that decision for them.

- The system must allow users to view their current account information (email, created date)
- ~~The system must allow users to edit their account information~~ — **superseded:** the client account API is read-only (`PATCH /account` is intentionally not exposed; `settings/data/AccountApiService.kt`). Email editing is out of scope for v1; password changes go through the auth password-change flow (`/auth/password-change`, see spec 001), not Settings. See `docs/deviations/DEV-settings-001-account-read-only.md`.
- The system must allow users to configure whether sync is permitted over mobile data or restricted to Wi-Fi only
- The system must allow users to manually trigger a sync at any time _(⚠ not implemented — no manual-trigger UI ships; sync runs automatically via the SSE stream. Reconciliation decision pending.)_
- The system must allow users to clear the local cache from settings without affecting their cloud data
- The system must allow users to log out from settings

---

## 11.3 Acceptance Checklist

**Account information** *(view-only in v1 — see §11.2)*
- [ ] The user's current email address is visible in settings
- [ ] The user's account created-date is visible in settings
- ~~The user can update their account information and the change is reflected immediately~~ — superseded (read-only)
- ~~The updated information is persisted on the server~~ — superseded (no client `PATCH /account`)
- ~~Updating email or password requires the current password…~~ — superseded; password change is handled by the auth password-change flow (spec 001), which carries its own current-password verification

**Sync connectivity setting**
- [ ] Enabling the Wi-Fi-only sync toggle pauses sync immediately when the device is on mobile data
- [ ] A "waiting for Wi-Fi" indicator is shown when sync is paused due to the Wi-Fi-only setting
- [ ] When the device connects to Wi-Fi, sync resumes automatically
- [ ] Disabling the Wi-Fi-only sync toggle while on mobile data resumes sync immediately

**Manual sync** _(⚠ not implemented — no manual-trigger UI ships; sync is automatic/continuous via the SSE stream. Reconciliation decision pending: build a "Sync now" affordance, or drop this requirement. The mechanism below is still accurate for if/when it is built.)_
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

| Endpoint | Method | Client usage |
|---|---|---|
| `/account` | GET | **Used** — `AccountApiService.getAccount()` reads current account info (email, createdAt) |
| `/account` | PATCH | **Not used by the client.** `PATCH /account` is intentionally not wired (`AccountApiService` is read-only). Email editing is out of scope for v1; password changes go through `/auth/password-change` (spec 001). The PATCH contract below is retained for reference only. |

**PATCH /account request fields _(backend contract — not exercised by the v1 client)_:**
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
