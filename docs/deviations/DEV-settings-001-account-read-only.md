# DEV-settings-001: Account is read-only — no client `PATCH /account`

**Date:** 2026-06-19
**Spec:** `docs/spec-sections/011-user-settings-spec.md` §11.2 / §11.3 "Account information", §11.4 "Account API"
**Severity:** Moderate
**Timeline:** Accepted (product decision — email editing out of scope for v1)

## Spec Says

Spec 011 originally listed account editing as a goal and requirement:

> - Allow account information to be **viewed and edited**
> - The system must allow users to **edit** their account information
> - [ ] The user can update their account information and the change is reflected immediately
> - [ ] Updating email or password requires the user to enter their current password…

and documented `PATCH /account` (update email / password) as a client-used endpoint.

## Implementation Does

The client account API is **read-only**. `settings/data/AccountApiService.kt` exposes only
`getAccount()` (`GET /account`); `PATCH /account` is intentionally not wired. There is no
account-edit UI in Settings (`SettingsScreen` shows email + created-date as read-only rows).
The file header documents this:

> `// Read-only — the legacy PATCH /account is intentionally not exposed; password
> //  changes go through the auth password-change flow.`

Password changes are handled entirely by the auth feature's zero-knowledge password-change
flow (`/auth/password-change` + `/auth/password-change/confirm`, see spec 001), which carries
its own current-password verification. Email editing is not implemented anywhere.

## Reason

- Email change has no product driver for v1 and adds backend/identity surface (re-verification,
  uniqueness, session implications) disproportionate to its value.
- Password change is already fully covered by the ZK auth flow; duplicating it in Settings via
  `PATCH /account` would be a second, weaker path.
- Keeping `AccountApiService` read-only removes a mutation endpoint from the client's attack
  surface (consistent with spec 015 minimalism).

Related: `docs/pending/figma-impl-gaps.md` records the parallel "Delete account DISCARDED"
decision from the Settings/Storage redesign (#320).

## Resolution Plan

No action planned. If email editing is later requested:

1. Add a `PATCH /account` call to `AccountApiService` (contract already in spec 011 §11.4 and
   `docs/backend-api/02-account.md`).
2. Add an edit screen with a current-password confirmation field and `403
   INVALID_CURRENT_PASSWORD` handling.
3. Un-strike the §11.2 / §11.3 account-edit requirements in spec 011.

Until then, Settings account info is view-only and this deviation is the source of truth.
