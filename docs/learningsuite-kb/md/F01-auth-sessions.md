# F01 — Authentication, Sessions & App Lock

**Purpose.** Ensure only the owner can access their files, using a zero-knowledge identity model where the server never learns the password. Sessions persist across app restarts but expire on inactivity, and the app can be locked behind biometrics. *(API: see A01.)*

## Registration & email verification
- Users register with an email and password. Email format is validated and password strength is enforced.
- Registration creates a **pending** account and triggers a verification email. **Login is rejected until the email is verified.** A pending-verification screen lets the user resend the email; the verification result surfaces back on the login screen.
- Verification links are single-use and time-limited; requesting a new email invalidates the prior link. Unverified accounts are purged automatically after a window.
- **Zero-knowledge:** the plaintext password is never sent to or stored by the server. The client derives an authentication key locally using server-dictated parameters; the server stores only a hash of that key plus the user's *wrapped* (encrypted) master key. The master key is generated on the client and is never recoverable by the server.

## No account recovery
- There is **no password reset / "forgot password"** flow. A forgotten password permanently and irrecoverably destroys access to the account and all encrypted data. The app warns the user of this at registration and requires explicit acknowledgement.

## Login & sessions
- After verification the user logs in once and stays logged in across app restarts.
- Login returns a short-lived **access token** and a long-lived **refresh token**, plus the wrapped master key so the client can unwrap it locally. New access tokens are obtained silently via the refresh token.
- The session auto-expires after an inactivity period, returning the user to login.
- **Refresh-token rotation:** each refresh consumes the old token and issues a new one; reusing a consumed token is treated as theft and invalidates all of the user's sessions.

## App lock (biometric / password re-lock)
- The app can re-lock itself (on cold start when enrolled, and after an **auto-lock timeout**) and require the user to unlock before reaching their files.
- Two unlock paths: **password** (re-derives the wrapping key and unwraps the cached master key, works offline) and **biometric** (a system biometric prompt unwraps a key protected by the device's secure hardware).
- Biometric unlock and the auto-lock timeout are toggled in Settings. An option to "sign in to a different account" wipes the locally cached keys.

## Password change
- Changing the password is a **two-phase, email-confirmed** flow: the user requests the change in-app (verifying the current password), receives a confirmation email, and the change takes effect only after following the confirmation deep link (which requires no active session).
- The master key is *re-wrapped* under the new password, never regenerated — existing files stay accessible. A successful change logs the user out of **all** devices.

## Security & isolation
- Each user's data is fully isolated; every request is scoped to the authenticated user.
- Failed logins return a single generic error that does not reveal whether the email exists or the password was wrong; no session is created on failure. Auth endpoints are rate-limited with backoff.
- First-launch onboarding is shown once per fresh install (tracked on the device, not the server).
