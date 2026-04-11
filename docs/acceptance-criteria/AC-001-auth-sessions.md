# Feature: Authentication & Sessions
## Primary Spec: `docs/spec-sections/001-auth-sessions-spec.md`
## Related Specs:
- `docs/spec-sections/006-multi-device-sync-spec.md` — SESSION_REVOKED SSE event on logout
- `docs/spec-sections/015-security-spec.md` — tokens encrypted at rest, no credentials in code
- `docs/spec-sections/014-reliability-spec.md` — surface failures with actionable recovery
- `docs/spec-sections/008-offline-access-spec.md` — writes blocked when offline

## Wave: 1 — Authentication
## API Coverage: `docs/backend-api/01-authentication.md` (6 endpoints), `docs/backend-api/00-overview.md`

---

## Acceptance Criteria

### Registration

| ID | Description | Testable Condition | Priority |
|---|---|---|---|
| AC-001-001 | Successful registration returns a valid token pair | POST /auth/register with valid email + password satisfying all rules → HTTP 201; response contains non-null `userId`, `accessToken`, `refreshToken`, `onboardingCompleted` | MUST |
| AC-001-002 | Newly registered user is routed to onboarding, not main screen | After 201 on registration, navigation stack shows the onboarding screen | MUST |
| AC-001-003 | Registration on a second device shows onboarding again | Fresh install on Device B for an existing account: no device-local flag → onboarding shown | MUST |
| AC-001-004 | Password shorter than 9 characters is rejected client-side | 8-char password + submit → error shown, zero HTTP requests sent **[AMBIGUOUS — GAP-001: rules absent from spec, derived from API doc only]** | MUST |
| AC-001-005 | Password missing uppercase letter is rejected client-side | `mysecret1!` → inline validation error, zero HTTP requests | MUST |
| AC-001-006 | Password missing lowercase letter is rejected client-side | `MYSECRET1!` → inline validation error, zero HTTP requests | MUST |
| AC-001-007 | Password missing a digit is rejected client-side | `MySecret!!` → inline validation error, zero HTTP requests | MUST |
| AC-001-008 | Password missing a special character is rejected client-side | `MySecret11` → inline validation error, zero HTTP requests | MUST |
| AC-001-009 | Duplicate email shows actionable error pointing to login | Server 409 AUTH_CONFLICT → UI message identifies email as taken, links to login | MUST |
| AC-001-010 | Server validation error maps to the correct form field | Server 400 VALIDATION_ERROR with `details` → each field shows its specific error inline | MUST |
| AC-001-011 | Empty email field cannot be submitted | Email empty → submit disabled or "Email required" shown; zero HTTP requests | MUST |
| AC-001-012 | Empty password field cannot be submitted | Password empty → submit disabled or "Password required" shown; zero HTTP requests | MUST |

---

### Login

| ID | Description | Testable Condition | Priority |
|---|---|---|---|
| AC-001-013 | Successful login returns a valid token pair | POST /auth/login valid credentials → HTTP 200; `userId`, `accessToken`, `refreshToken`, `onboardingCompleted` present | MUST |
| AC-001-014 | Returning user on same device routes to main screen | Device-local onboarding flag set + 200 response → main screen shown, not onboarding | MUST |
| AC-001-015 | Failed login message does not reveal which field was wrong | 401 INVALID_CREDENTIALS → generic message such as "Invalid email or password" with no field disambiguation | MUST |
| AC-001-016 | Failed login attempt stores no tokens | After 401 on login → SecureTokenStorage contains no access or refresh token | MUST |
| AC-001-017 | Empty fields prevent form submission | Either field empty → submit disabled or required-field error shown; zero HTTP requests | MUST |

---

### Logout

| ID | Description | Testable Condition | Priority |
|---|---|---|---|
| AC-001-018 | Logout sends correct refresh token and Bearer token to server | Tap logout → POST /auth/logout with `Authorization: Bearer <accessToken>` and `{"refreshToken":"<stored>"}` | MUST |
| AC-001-019 | Server invalidates refresh token on logout | 204 received; subsequent /auth/refresh with the same token → 401 | MUST |
| AC-001-020 | User navigates to login screen after logout | After 204 → login screen is current; back navigation cannot reach authenticated content | MUST |
| AC-001-021 | App relaunch after logout shows login screen | Kill and relaunch after logout → SecureTokenStorage empty, login screen shown | MUST |
| AC-001-022 | SESSION_REVOKED SSE event causes other clients to log out | After logout, other sessions receive SESSION_REVOKED and navigate to login **[CROSS-SPEC: 006-multi-device-sync-spec.md — deferred to Wave 2]** | MUST |

---

### Session Persistence

| ID | Description | Testable Condition | Priority |
|---|---|---|---|
| AC-001-023 | Active session survives app close and relaunch | Log in, force-close, relaunch → main screen shown without credential prompt | MUST |
| AC-001-024 | Expired access token triggers transparent refresh | Any request after 2-hour TTL → client intercepts 401, calls /auth/refresh, stores new pair, retries; original request succeeds without user interaction | MUST |
| AC-001-025 | New refresh token is persisted before original request is retried | After /auth/refresh 200 → SecureTokenStorage contains new refreshToken before the retried request is dispatched | MUST |
| AC-001-026 | Session expires after 30 days of inactivity | 30-day inactivity window elapsed → next request returns UNAUTHORIZED; client clears tokens and shows login | MUST |
| AC-001-027 | Invalid or expired refresh token clears session | /auth/refresh returns 401 → SecureTokenStorage cleared; login screen shown | MUST |

---

### Token Management

| ID | Description | Testable Condition | Priority |
|---|---|---|---|
| AC-001-028 | Concurrent 401 responses trigger only one refresh call | Two simultaneous 401 responses → exactly one POST /auth/refresh observed; both callers receive the new token | MUST |
| AC-001-029 | Same refresh token is never retried after failure | After /auth/refresh 401 → no further /auth/refresh calls with the same token | MUST |
| AC-001-030 | TOKEN_REUSE_DETECTED clears all tokens and shows login | 401 TOKEN_REUSE_DETECTED → SecureTokenStorage fully cleared; login screen shown | MUST |
| AC-001-031 | Only one refresh call is in-flight at any time | All waiting coroutines block until the single refresh resolves; all receive the same new token pair | MUST |

---

### Password Reset

| ID | Description | Testable Condition | Priority |
|---|---|---|---|
| AC-001-032 | Reset request always shows a generic confirmation | POST /auth/password-reset/request with any email → 204; UI shows "If that email is registered, a reset link has been sent" | MUST |
| AC-001-033 | Reset request does not reveal whether the email exists | Message and HTTP response are identical for registered and unregistered emails | MUST |
| AC-001-034 | Valid reset token + compliant new password returns 204 | POST /auth/password-reset/confirm with valid token and valid password → HTTP 204 | MUST |
| AC-001-035 | New password works for login after a successful reset | After 204 from /auth/password-reset/confirm → POST /auth/login with new password → HTTP 200 | MUST |
| AC-001-036 | Old password fails login after a successful reset | After reset → POST /auth/login with old password → HTTP 401 INVALID_CREDENTIALS | MUST |
| AC-001-037 | Invalid or expired reset token shows error with recovery path | 400 INVALID_RESET_TOKEN → UI displays error and a "Request new link" action | MUST |
| AC-001-038 | New password on reset screen validated against same rules as registration | Any rule violation (length, uppercase, lowercase, digit, special char) on reset screen → client-side error before HTTP call | MUST |
| AC-001-039 | Server validation failure on reset confirm shows field-level errors | 400 VALIDATION_ERROR → field-specific messages shown inline | MUST |

---

### Security

| ID | Description | Testable Condition | Priority |
|---|---|---|---|
| AC-001-040 | Access token never written to disk | After storing a session → DataStore / NSUserDefaults / Keychain contains no plaintext or encoded access token | MUST |
| AC-001-041 | Refresh token encrypted at rest using platform secure storage | Android: AES-256-CBC ciphertext + IV in DataStore via Android Keystore; iOS: Keychain kSecClassGenericPassword | MUST |
| AC-001-042 | No credentials appear in logs | After login / register / refresh → logcat and Console contain no email, password, access token, or refresh token | MUST |
| AC-001-043 | No credentials or tokens hardcoded in source | Grep of entire codebase finds zero token or credential literals | MUST |
| AC-001-044 | Authorization header sent only over HTTPS | HttpClient enforces HTTPS; any attempt to send Bearer over plain HTTP is blocked | MUST |

---

### Error Handling

| ID | Description | Testable Condition | Priority |
|---|---|---|---|
| AC-001-045 | Network error on auth shows actionable message | No connectivity + any auth submit → non-empty actionable error message; no blank screen | MUST |
| AC-001-046 | HTTP 5xx shows retry option without clearing form | 500 INTERNAL_ERROR on any auth call → retry option visible; form field values preserved | MUST |
| AC-001-047 | Double-tap on register submit sends at most one request | Two rapid taps on register submit → exactly one POST /auth/register | MUST |
| AC-001-048 | Double-tap on login submit sends at most one request | Two rapid taps on login submit → exactly one POST /auth/login | MUST |
| AC-001-049 | TOKEN_REUSE_DETECTED during background refresh shows security warning | Background refresh returns TOKEN_REUSE_DETECTED → login screen shown with session-invalidated security message | MUST |
| AC-001-050 | 401 on retried request after successful refresh does not loop | Refresh 200 but retried call → 401 again → tokens cleared, login shown; no infinite loop | MUST |
| AC-001-051 | Reset deep link with missing token shows error state | Navigate to reset-confirm with missing/malformed `token` param → error state shown, no crash | MUST |
| AC-001-052 | Mismatched passwords on reset screen rejected client-side | "New password" ≠ "Confirm password" → client-side error shown before HTTP call | MUST |
| AC-001-053 | Offline state blocks login and registration submissions | Device offline → offline indicator visible; submit buttons disabled | MUST |
| AC-001-054 | Offline state blocks password reset request | Device offline → offline message shown; submit blocked; zero HTTP requests | MUST |
| AC-001-055 | Offline logout behavior is defined and consistent | **[AMBIGUOUS — GAP-002]** Expected client behavior when /auth/logout fails due to no connectivity is undefined in spec and API docs. Product decision required before this criterion can be verified. | MUST |

---

### Onboarding (Device-Local Flag)

| ID | Description | Testable Condition | Priority |
|---|---|---|---|
| AC-001-056 | Fresh install shows onboarding on first successful auth | No device-local flag → after first login or registration, onboarding is the next screen | MUST |
| AC-001-057 | Completing onboarding persists the device-local flag | After onboarding completion → flag is written to DataStore (Android) or NSUserDefaults (iOS) | MUST |
| AC-001-058 | Subsequent logins on the same device skip onboarding | Device-local flag present → after login, main screen shown directly | MUST |
| AC-001-059 | `onboardingCompleted` from TokenDto is NOT used to gate onboarding | After uninstall + reinstall, server returns onboardingCompleted=true but onboarding is still shown (device-local flag absent) | MUST |
| AC-001-060 | Uninstall clears the device-local onboarding flag | After uninstall and reinstall → flag absent → onboarding shown on next auth | MUST |

---

### Data Isolation

| ID | Description | Testable Condition | Priority |
|---|---|---|---|
| AC-001-061 | Resource owned by another user returns 404, not 403 | Authenticated as User A, request item owned by User B → HTTP 404 received | MUST |
| AC-001-062 | No API response contains another user's data | All item list and detail responses scoped to authenticated userId; no item from another owner present | MUST |
| AC-001-063 | UI never renders items belonging to a different userId | Local DB queries and UI filtered to the authenticated userId from TokenDto | MUST |

---

### Platform-Specific: Android

| ID | Description | Testable Condition | Priority |
|---|---|---|---|
| AND-001 | Refresh token stored via Android Keystore AES-256-CBC | Encrypt + decrypt a token via Android actual; assert raw DataStore bytes are not the plaintext token | MUST |
| AND-002 | Onboarding flag in DataStore Preferences, not SharedPreferences | Flag write goes through DataStore API; no SharedPreferences write for the flag | MUST |
| AND-003 | SecureTokenStorage Android actual compiles on API 29+ | `./gradlew :composeApp:testDebugUnitTest` passes on minSdk 29 target | MUST |
| AND-004 | Token interceptor holds no Activity reference | No reference to Activity, Fragment, or non-Application Context in the interceptor class | MUST |

---

### Platform-Specific: iOS

| ID | Description | Testable Condition | Priority |
|---|---|---|---|
| IOS-001 | Refresh token stored in Keychain kSecClassGenericPassword | Write and read via iOS actual; value retrievable with correct service/account key | MUST |
| IOS-002 | Onboarding flag in NSUserDefaults, not Keychain | Flag written to UserDefaults standard suite; no Keychain item for the flag | MUST |
| IOS-003 | SecureTokenStorage iOS actual compiles and passes tests | iOS test target builds and runs without errors | MUST |
| IOS-004 | Keychain access does not require biometric prompt | Item attributes do not include biometric access control; readable in tests without biometric prompt | SHOULD |

---

### Cross-Cutting: Reliability

| ID | Description | Testable Condition | Priority |
|---|---|---|---|
| REL-001 | Network errors during auth surface actionable UI messages | Network failure on register/login/logout/reset → non-empty user-facing message, no blank screen | MUST |
| REL-002 | HTTP 5xx shows retry option without clearing form | 500 on any auth call → retry button visible; field values preserved | MUST |
| REL-003 | Failed token refresh does not corrupt stored token state | Network failure mid-refresh → next launch can attempt refresh with original token or navigates cleanly to login | MUST |

---

### Cross-Cutting: Performance

| ID | Description | Testable Condition | Priority |
|---|---|---|---|
| PERF-001 | Login screen renders within 300 ms of navigation | Time from navigation event to first visible frame < 300 ms on mid-range test device | SHOULD |
| PERF-002 | Token refresh does not block the UI thread | During background token refresh, zero frame drops / ANR events on Android; no main-thread hang on iOS | MUST |

---

### Cross-Cutting: Data Durability

| ID | Description | Testable Condition | Priority |
|---|---|---|---|
| DUR-001 | Stored refresh token survives app process kill and device restart | Write token, force-kill process, reboot device, relaunch → refresh token readable from SecureTokenStorage | MUST |
| DUR-002 | App kill during token write does not cause permanent session loss | **[AMBIGUOUS — GAP-003]** Acceptable failure mode when process is killed during the token write is unspecified. Engineering decision required before this criterion can be fully verified. | SHOULD |

---

## Spec Gaps & Ambiguities

**GAP-001 — Password rules absent from spec** (`001-auth-sessions-spec.md` contains no password validation requirements; all rules are in `01-authentication.md` only). Recommendation: add a "Password Requirements" section to the auth spec.

**GAP-002 — Offline logout behavior undefined** (AC-001-055). Neither spec nor API docs define what the client should do when /auth/logout fails due to no connectivity. Product decision required: optimistic local clear vs. conservative wait-for-server.

**GAP-003 — Crash-safety of token write not specified** (DUR-002). The spec requires persisting the new token before retrying but does not define behavior if the process is killed during the write. Engineering decision required on atomicity requirement and acceptable failure mode.

**GAP-004 — SESSION_REVOKED deferred to Wave 2** (AC-001-022). Full SSE infrastructure arrives in Wave 2. The acceptance-verifier must not fail Wave 1 on this criterion.

---

**Total criteria: 63** (AC-001-001 through AC-001-063, AND-001–AND-004, IOS-001–IOS-004, REL-001–REL-003, PERF-001–PERF-002, DUR-001–DUR-002)
