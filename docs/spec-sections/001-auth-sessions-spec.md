# 1. Authentication & Sessions

## 1.1 Overview

**Problem statement**
Every user's files are private. The app must ensure that only the owner can access their data, that sessions survive app restarts without forcing repeated logins, and that inactive sessions expire automatically to protect users on shared or unattended devices.

**Goals**
- Allow users to register, log in, log out, and reset their password
- Persist sessions across app restarts
- Expire sessions after a defined period of inactivity
- Ensure each user's data is fully isolated from other users
- Present a first-launch onboarding experience to new users

**Out of scope**
- Social login (Google, Apple, etc.)
- Two-factor authentication
- Admin or role-based access control

---

## 1.2 Behavioral Requirements

> **Why this matters:** Every user's files are private to them. Sessions that never expire leave accounts open on lost or unattended devices, and a missing auth layer means any user can access any other user's data.

- The system must allow a new user to register using an email address and password
- The system must allow a registered user to log in and log out
- The system must allow a user to reset their password via a link sent to their registered email address
- The system must keep each user's files fully isolated — one user must never be able to access another user's data under any circumstance
- The system must persist the session across app restarts so the user is not forced to re-authenticate on every launch
- The system must expire sessions after a defined period of inactivity to protect user data
- The system must present an onboarding flow on the very first launch after a new registration, introducing the core features of the app to the user
- A returning user must never see the onboarding flow again after their first completed session

---

## 1.3 Acceptance Checklist

**Registration**
- [ ] A user can register with a valid email and password and reach the main screen
- [ ] A newly registered user is shown the onboarding flow before the main screen
- [ ] A returning user does not see the onboarding flow after their first completed session

**Session persistence and expiry**
- [ ] A user with an active session is not asked to log in again after closing and relaunching the app
- [ ] After the configured inactivity period elapses, the user is taken to the login screen and must re-authenticate

**Logout**
- [ ] After logout, the user is returned to the login screen
- [ ] After logout, the session is invalidated on the server
- [ ] After logout, reopening the app does not restore the session

**Password reset**
- [ ] A user who requests a password reset receives a reset email at their registered address
- [ ] Following the reset link and setting a new password allows the user to log in with the new password
- [ ] The old password no longer works after a successful reset

**Invalid credentials**
- [ ] Submitting incorrect credentials shows a clear error message
- [ ] The error message does not reveal whether the email or the password was wrong
- [ ] No session is created on a failed login attempt

**Data isolation**
- [ ] A logged-in user cannot access, view, or modify any other user's files or folders
- [ ] No other user's data is visible at any point in the session

---

## 1.4 Implementation Notes

**Onboarding — device-local, not server-gated**

The onboarding flow MUST appear on every fresh installation. Use a device-local flag (DataStore on Android / NSUserDefaults on iOS) to track whether the current installation has completed onboarding. Do NOT use the `onboardingCompleted` field returned by the server in auth responses to gate the flow — that field exists for analytics purposes only and will be `true` for any returning user, which would incorrectly suppress onboarding on a new device.

Correct behaviour:
- Fresh install, any user → flag absent → show onboarding
- Same device, returning session → flag present → skip onboarding
- New install on second device, existing user → flag absent → show onboarding

**Token rotation**

Every call to `POST /api/v1/auth/refresh` returns a **new** refresh token. The previous token is consumed server-side. The client interceptor that handles 401s MUST:
1. Call `/api/v1/auth/refresh` with the current stored refresh token
2. Persist the **new** `refreshToken` from the response before retrying the original request
3. Never retry the refresh call with the same token — doing so triggers reuse detection and wipes all sessions

---

---

---
