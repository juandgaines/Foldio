# Feature: Authentication & Sessions
## Primary Spec: `docs/spec-sections/001-auth-sessions-spec.md`
## Related Specs:
- `docs/spec-sections/006-multi-device-sync-spec.md` — SESSION_REVOKED SSE event on logout
- `docs/spec-sections/015-security-spec.md` — tokens encrypted at rest, no credentials in code
- `docs/spec-sections/014-reliability-spec.md` — surface failures with actionable recovery
- `docs/spec-sections/008-offline-access-spec.md` — writes blocked when offline

## Wave: 1 — Authentication
## Steps Covered: 1.1, 1.2, 1.3, 1.4, 1.5, 1.R

---

## Acceptance Criteria

### Registration

- [ ] AC-001-001: A user can submit a valid email and a password that meets all rules and receive a 201 response containing `userId`, `accessToken`, `refreshToken`, and `onboardingCompleted` — `01-authentication.md#POST /auth/register`
- [ ] AC-001-002: After successful registration, the user is navigated to the onboarding flow (not directly to the main screen) — `001-auth-sessions-spec.md§1.3`
- [ ] AC-001-003: After successful registration on a new device, the onboarding flow is shown even if the user has previously registered on another device — `001-auth-sessions-spec.md§1.4`
- [ ] AC-001-004: Submitting a password shorter than 9 characters is rejected client-side before the network request is made — `01-authentication.md#password-rules` **[AMBIGUOUS — spec §1.3 does not enumerate password rules; rules are API-doc-only. See gap note below.]**
- [ ] AC-001-005: Submitting a password that lacks an uppercase letter is rejected — `01-authentication.md#password-rules`
- [ ] AC-001-006: Submitting a password that lacks a lowercase letter is rejected — `01-authentication.md#password-rules`
- [ ] AC-001-007: Submitting a password that lacks a digit is rejected — `01-authentication.md#password-rules`
- [ ] AC-001-008: Submitting a password that lacks a special character is rejected — `01-authentication.md#password-rules`
- [ ] AC-001-009: A registration attempt with an already-registered email shows a clear error message indicating the email is taken (`AUTH_CONFLICT` / HTTP 409) — `01-authentication.md#errors`, `09-errors.md`
- [ ] AC-001-010: A registration attempt with a malformed request body shows a validation error that maps field errors to the relevant UI field (`VALIDATION_ERROR` / HTTP 400) — `01-authentication.md#errors`, `09-errors.md`
- [ ] AC-001-011: The registration form does not accept an empty email field — `01-authentication.md#POST /auth/register`
- [ ] AC-001-012: The registration form does not accept an empty password field — `01-authentication.md#POST /auth/register`

---

### Login

- [ ] AC-001-013: A registered user can submit valid credentials and receive a 200 response containing `userId`, `accessToken`, `refreshToken`, and `onboardingCompleted` — `01-authentication.md#POST /auth/login`
- [ ] AC-001-014: After successful login, the user is navigated to the main screen (not the onboarding flow, because the device-local onboarding flag is already set) — `001-auth-sessions-spec.md§1.3`, `§1.4`
- [ ] AC-001-015: Submitting incorrect credentials shows a clear error message that does not reveal whether the email or the password was wrong — `001-auth-sessions-spec.md§1.3`, `09-errors.md#INVALID_CREDENTIALS`
- [ ] AC-001-016: A failed login attempt does not create a session (no tokens are stored) — `001-auth-sessions-spec.md§1.3`
- [ ] AC-001-017: The login form does not submit while either field is empty — `01-authentication.md#POST /auth/login`

---

### Logout

- [ ] AC-001-018: Tapping logout calls `POST /auth/logout` with the current `refreshToken` and a valid Bearer `accessToken` in the Authorization header — `01-authentication.md#POST /auth/logout`
- [ ] AC-001-019: After logout, the server invalidates the refresh token (204 response is received) — `01-authentication.md#POST /auth/logout`
- [ ] AC-001-020: After logout, the user is navigated to the login screen — `001-auth-sessions-spec.md§1.3`
- [ ] AC-001-021: After logout, reopening the app does not restore the session (persisted tokens are cleared from secure storage) — `001-auth-sessions-spec.md§1.3`
- [ ] AC-001-022: After logout, `SESSION_REVOKED` SSE events are broadcast to all connected clients for the user, causing them to navigate to the login screen — `01-authentication.md#side-effects`, `006-multi-device-sync-spec.md` **[CROSS-SPEC DEPENDENCY]**

---

### Session Persistence & Expiry

- [ ] AC-001-023: An authenticated user who closes and relaunches the app is not prompted to log in (the stored access token is reattached and the user goes directly to the main screen) — `001-auth-sessions-spec.md§1.3`
- [ ] AC-001-024: When the access token has expired (HTTP 401 received on any request), the client transparently calls `POST /auth/refresh` with the stored refresh token, replaces both tokens with the new pair, and retries the original request — `001-auth-sessions-spec.md§1.4`, `01-authentication.md#POST /auth/refresh`
- [ ] AC-001-025: The new refresh token from a `/auth/refresh` response is persisted to secure storage before the original request is retried — `001-auth-sessions-spec.md§1.4`
- [ ] AC-001-026: After 30 days of inactivity (server-configured), a subsequent request returns `UNAUTHORIZED` (HTTP 401); the client detects this, clears local tokens, and navigates the user to the login screen — `00-overview.md#token-lifecycle`, `009-errors.md#UNAUTHORIZED`, `001-auth-sessions-spec.md§1.3`
- [ ] AC-001-027: If the refresh token is expired or invalid (HTTP 401 on `/auth/refresh`), the client clears all stored tokens and navigates the user to the login screen — `01-authentication.md#POST /auth/refresh`

---

### Token Rotation

- [ ] AC-001-028: Concurrent 401 responses trigger only a single refresh call (Mutex or equivalent serialization prevents double-refresh) — `001-auth-sessions-spec.md§1.4`
- [ ] AC-001-029: The client never retries a `/auth/refresh` call with the same refresh token after a failure — `001-auth-sessions-spec.md§1.4`
- [ ] AC-001-030: If `TOKEN_REUSE_DETECTED` is returned (HTTP 401, all sessions revoked by the server), the client clears all local tokens and navigates to the login screen — `01-authentication.md#POST /auth/refresh`, `09-errors.md#TOKEN_REUSE_DETECTED`
- [ ] AC-001-031: Only one refresh call can be in flight at a time; all other callers wait and then use the new token from the single refresh rather than initiating their own — `001-auth-sessions-spec.md§1.4`

---

### Password Reset

- [ ] AC-001-032: Submitting any email address (registered or not) to `POST /auth/password-reset/request` always results in a 204 response; the UI shows a generic confirmation message (e.g., "If that email is registered, a reset link has been sent") — `01-authentication.md#POST /auth/password-reset/request`
- [ ] AC-001-033: The reset confirmation message does not reveal whether the email address exists in the system — `01-authentication.md#POST /auth/password-reset/request`
- [ ] AC-001-034: Following a valid reset link and submitting a new password that meets all rules calls `POST /auth/password-reset/confirm` and returns 204 — `01-authentication.md#POST /auth/password-reset/confirm`
- [ ] AC-001-035: After a successful password reset, the user can log in with the new password — `001-auth-sessions-spec.md§1.3`
- [ ] AC-001-036: After a successful password reset, the old password no longer works for login — `001-auth-sessions-spec.md§1.3`
- [ ] AC-001-037: Submitting an invalid or expired reset token returns `INVALID_RESET_TOKEN` (HTTP 400); the UI displays a clear error and a path to request a new reset link — `01-authentication.md#errors`, `09-errors.md#INVALID_RESET_TOKEN`
- [ ] AC-001-038: The new password on the reset screen is validated against the same password rules as registration (min 9 chars, uppercase, lowercase, digit, special character) before submission — `01-authentication.md#POST /auth/password-reset/confirm`
- [ ] AC-001-039: A password reset submission with a password that fails validation returns `VALIDATION_ERROR` (HTTP 400); field-level errors are displayed in the UI — `01-authentication.md#errors`, `09-errors.md#VALIDATION_ERROR`

---

### Onboarding

- [ ] AC-001-040: On a fresh install with no stored onboarding flag, the onboarding flow is shown after the first successful registration or login — `001-auth-sessions-spec.md§1.4`
- [ ] AC-001-041: Once the onboarding flow is completed, a device-local flag is persisted (DataStore on Android, NSUserDefaults on iOS) — `001-auth-sessions-spec.md§1.4`
- [ ] AC-001-042: On subsequent logins on the same device, the onboarding flow is skipped because the device-local flag is present — `001-auth-sessions-spec.md§1.3`
- [ ] AC-001-043: The `onboardingCompleted` field in `TokenDto` is NOT used to gate or skip the onboarding flow — `001-auth-sessions-spec.md§1.4`
- [ ] AC-001-044: On a second device running the same account, the onboarding flow is shown again because the device-local flag is absent on that device — `001-auth-sessions-spec.md§1.4`
- [ ] AC-001-045: Uninstalling and reinstalling the app clears the device-local onboarding flag, causing the onboarding flow to show on the next login or registration — `001-auth-sessions-spec.md§1.4`

---

### Data Isolation

- [ ] AC-001-046: All item endpoints return 404 (not 403) when the authenticated user requests a resource that belongs to another user — `00-overview.md#authentication`
- [ ] AC-001-047: No API call ever returns another user's files, folders, or metadata in the response — `001-auth-sessions-spec.md§1.3`
- [ ] AC-001-048: The UI never renders any item that does not belong to the authenticated `userId` returned in `TokenDto` — `001-auth-sessions-spec.md§1.3`

---

## Cross-Cutting: Security

- [ ] SEC-001: The access token is held in memory only and is never written to disk in plaintext — `CLAUDE.md#security`, `015-security-spec.md`
- [ ] SEC-002: The refresh token is encrypted at rest using the platform's secure storage mechanism (Android Keystore AES-256-CBC + DataStore; iOS Keychain) — `CLAUDE.md#security`, `001-auth-sessions-spec.md§1.4`
- [ ] SEC-003: No credentials (email, password, tokens) appear in logcat, NSLog, or any analytics event — `CLAUDE.md#security`, `015-security-spec.md`
- [ ] SEC-004: No credentials or tokens are hardcoded in source code — `CLAUDE.md#security`
- [ ] SEC-005: The client sends the Authorization header only over HTTPS — `CLAUDE.md#security`

---

## Cross-Cutting: Reliability

- [ ] REL-001: A network error during login, registration, or logout shows an actionable error message (e.g., "Check your connection and try again") rather than a blank screen or silent failure — `CLAUDE.md#reliability`
- [ ] REL-002: A server error (HTTP 5xx) during any auth operation shows a user-facing message with a retry option — `CLAUDE.md#reliability`, `09-errors.md#INTERNAL_ERROR`
- [ ] REL-003: An in-progress token refresh that fails due to a network error does not permanently corrupt the stored token state — `CLAUDE.md#reliability`, `001-auth-sessions-spec.md§1.4`

---

## Cross-Cutting: Offline

- [ ] OFF-001: When the device is offline, the login and registration screens display a clear offline indicator and disable the submit actions — `CLAUDE.md#offline`, `008-offline-access-spec.md`
- [ ] OFF-002: When the device is offline, a logout attempt shows an error message; the session is NOT cleared locally until the server confirms revocation — `CLAUDE.md#offline` **[AMBIGUOUS — spec and API docs do not define expected client behavior for offline logout. Flag for product decision.]**
- [ ] OFF-003: When the device is offline, the password reset request is blocked with a clear message (no offline write queue in v1) — `CLAUDE.md#offline`

---

## Cross-Cutting: Performance

- [ ] PERF-001: The login screen renders within 300 ms of navigation (no heavy operations block the UI thread) — `CLAUDE.md#performance`
- [ ] PERF-002: Token refresh happens transparently in the background without blocking the UI — `CLAUDE.md#performance`

---

## Cross-Cutting: Data Durability

- [ ] DUR-001: Stored refresh tokens survive app process kill and device restart — `CLAUDE.md#data-durability`
- [ ] DUR-002: A forced-stop of the app while a token refresh is in flight does not result in a permanently invalid token state (the old token must still be recoverable for the next launch) — `CLAUDE.md#data-durability` **[AMBIGUOUS — spec §1.4 says "persist new token before retrying" but does not define crash-safety guarantees during the write itself. Flag for implementation decision.]**

---

## Platform-Specific Requirements

### Android

- [ ] AND-001: Refresh token is encrypted using Android Keystore (AES-256-CBC) and stored as ciphertext + IV in DataStore Preferences — `wave-1-auth.md§1.2`
- [ ] AND-002: The device-local onboarding flag is stored in DataStore Preferences (not SharedPreferences) — `001-auth-sessions-spec.md§1.4`, `wave-1-auth.md§1.4`
- [ ] AND-003: `SecureTokenStorage` Android `actual` implementation compiles and passes unit tests on API 29+ (minSdk) — `CLAUDE.md#key-configuration`
- [ ] AND-004: The token interceptor integrates with the Ktor `HttpClient` on Android without memory leaks (no Activity context captured) — `wave-1-auth.md§1.2`

### iOS

- [ ] IOS-001: Refresh token is stored in Keychain Services using `kSecClassGenericPassword` — `wave-1-auth.md§1.2`
- [ ] IOS-002: The device-local onboarding flag is stored in NSUserDefaults (not Keychain, as it is non-sensitive) — `001-auth-sessions-spec.md§1.4`, `wave-1-auth.md§1.4`
- [ ] IOS-003: `SecureTokenStorage` iOS `actual` implementation compiles and passes unit tests on the target iOS version — `CLAUDE.md#key-configuration`
- [ ] IOS-004: Keychain access does not prompt for biometric authentication unless explicitly required by the security spec — `wave-1-auth.md§1.2`

---

## Edge Cases & Error Paths

- [ ] ERR-001: Submitting the registration form twice rapidly (double-tap) does not create two accounts or send two requests — `01-authentication.md#POST /auth/register`
- [ ] ERR-002: Submitting the login form while a request is already in flight is a no-op (submit button is disabled or debounced) — `01-authentication.md#POST /auth/login`
- [ ] ERR-003: A `TOKEN_REUSE_DETECTED` response during a background refresh (e.g., triggered by a silent sync) navigates the user to the login screen with a security warning message — `01-authentication.md#POST /auth/refresh`, `09-errors.md`
- [ ] ERR-004: If the server returns `UNAUTHORIZED` (401) on the retry after a fresh token was obtained (i.e., the refresh succeeded but the retried call still gets 401), the client clears tokens and navigates to login rather than looping — `01-authentication.md#POST /auth/refresh`
- [ ] ERR-005: A deep link to the password reset screen with a missing or malformed `token` query parameter shows an error state, not a crash — `01-authentication.md#POST /auth/password-reset/confirm`
- [ ] ERR-006: Submitting mismatched passwords in the "new password" / "confirm password" fields is rejected client-side before the network call — `wave-1-auth.md§1.3`
- [ ] ERR-007: An `INTERNAL_ERROR` (HTTP 500) during registration shows a user-facing message and allows retry; the form fields are not cleared — `09-errors.md#INTERNAL_ERROR`

---

## Spec Gaps & Inconsistencies

> These items require product or engineering clarification before the acceptance-verifier can mark them complete.

1. **[GAP-001] Password rules missing from spec** — `001-auth-sessions-spec.md` contains no password validation requirements. All rules (min 9 chars, uppercase, lowercase, digit, special character) appear only in `01-authentication.md`. The spec should be the authoritative behavioral source. Risk: if the API changes its rules, the spec and client will be out of sync. Recommendation: add an explicit "Password Requirements" section to the auth spec.

2. **[GAP-002] Offline logout behavior undefined** — Neither the spec nor the API docs define what the client should do when a logout request fails due to the device being offline. Should the client clear local tokens anyway (optimistic) or wait until connectivity is restored? This is referenced in OFF-002 above.

3. **[GAP-003] Crash-safety of token write not specified** — The spec (`§1.4`) says the new refresh token must be persisted before retrying, but does not define behavior if the app is killed between receiving the new token and persisting it. The old token would then be consumed server-side but absent locally, causing permanent session loss. Recommend documenting acceptable failure mode (force re-login) and whether atomic write is required. Referenced in DUR-002.

4. **[GAP-004] `SESSION_REVOKED` handling scope in Wave 1** — `wave-1-auth.md§1.5` notes `SESSION_REVOKED` SSE handling is "just logout + navigate for now" (full SSE infrastructure arrives in Wave 2). The acceptance-verifier must know which AC items are intentionally deferred: AC-001-022 is partially out-of-scope for Wave 1 and should only be verified after Wave 2 SSE integration is complete.
