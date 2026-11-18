---
id: UPG-001
slug: auth-zk-argon2id
severity: High
resolves: DEV-001, DEV-002
related_deviations: DEV-003, DEV-004, DEV-005, DEV-006, DEV-007
reported_at: 2026-05-07
---

# UPG-001 — Auth ZK / Argon2id Upgrade Delta

**Track:** Improvement — Retrofit (R1 + R2)
**Primary spec:** `docs/spec-sections/001-auth-sessions-spec.md`
**API spec:** `docs/backend-api/01-authentication.md`
**Related specs:** `docs/spec-sections/015-security-spec.md`, `docs/spec-sections/014-reliability-spec.md`
**Replan ref:** `docs/implementation-plan/replan-2026-05-07.md` §R1 + §R2

---

## What this upgrade replaces

The original Wave 1 auth implementation sends the user's **plaintext password** in the
`POST /auth/login` and `POST /auth/register` request bodies. The backend API has since
been redesigned to zero-knowledge: the client derives an `authKey` with Argon2id locally
and never transmits the raw password. The server stores only `SHA-256(authKey)`.

The upgrade simultaneously:
1. Replaces 6 old endpoints (`/auth/login`, `/auth/register`, `/auth/password-reset/request`,
   `/auth/password-reset/confirm` — 4 endpoints; refresh and logout are unchanged in contract)
   with **9 ZK endpoints** (params, register, verify, verify/resend, login, refresh,
   logout, password-change, password-change/confirm).
2. Introduces a **master key** lifecycle: derived from the password on login, held only
   in memory, used to decrypt all content, cleared on logout/revocation.
3. Adds an optional **biometric unlock** path: the master key is wrapped under a
   hardware-backed key and stored in platform secure storage so subsequent cold starts do
   not require password re-entry.
4. Replaces `ForgotPasswordScreen` + `ResetPasswordScreen` with `PasswordChangeScreen`
   (authenticated, phase 1) + `PasswordChangeConfirmScreen` (sessionless deep link, phase 2).
5. Adds `EmailVerifyScreen` for the new two-phase registration.
6. Closes DEV-001 and DEV-002 via typed error codes in the new API response set.

---

## What exists today vs what UPG-001 adds

| Concern | Today (HEAD) | After UPG-001 |
|---|---|---|
| Login payload | `{email, password}` plaintext | `{email, authKey}` Argon2id-derived |
| Register payload | `{email, password}` plaintext | `{email, authKey, salt, kdf*, wrappedMasterKey}` |
| Master key | Does not exist | Held in `MasterKeyVault` (in-memory only) |
| Post-register flow | Immediate token pair → main screen | 202 PENDING_VERIFICATION → `EmailVerifyScreen` |
| Password reset | 2 endpoints (`/reset/request`, `/reset/confirm`), no auth | 2 endpoints (`/password-change`, `/password-change/confirm`), phase 1 requires Bearer |
| Error parsing | 400 → flat `DataError.Remote.BAD_REQUEST`; 401 → flat `UNAUTHORIZED` | Typed: `AUTH_KDF_MISMATCH`, `AUTH_INVALID_CREDENTIALS`, `AUTH_VERIFICATION_TOKEN_INVALID`, `AUTH_TOKEN_REUSE`, `AUTH_TOKEN_EXPIRED`, `AUTH_INACTIVITY_EXPIRED`, `INVALID_PASSWORD_CHANGE_TOKEN` |
| Biometric unlock | Does not exist | `MasterKeyStore` with `BiometricPrompt` (Android) / `LAContext` (iOS); opt-in |
| Screens (presentation) | Login, Register, ForgotPassword, ResetPassword, Onboarding | Login, Register, **EmailVerify** (new), **PasswordChange** (new), **PasswordChangeConfirm** (new), Onboarding; ForgotPassword + ResetPassword **deleted** |
| DTOs deleted | — | `PasswordResetRequestDto`, `PasswordResetConfirmRequest`, `LoginRequest` (field change), `RegisterRequest` (field change) |
| KDF primitives | None | `expect PasswordKdf` + `actual` on each platform |
| Crypto packages (R1) | None | `core/domain/crypto/` — `KdfParams`, `MasterKey`, `MasterKeyVault`, `WrappedMasterKey` |

---

## 1. New Acceptance Criteria

All criteria below are net-new or materially changed from AC-001. They do not replace
existing AC-001-NNN items — they augment them. The regression risk section maps which
existing ACs are at risk.

Priority definitions: **MUST** = blocking, **SHOULD** = expected in first ship, **MAY** = nice-to-have / deferred.

---

### Argon2id KDF (R1)

| ID | Description | Testable Condition | Priority |
|---|---|---|---|
| UPG-001-001 | KDF output is deterministic given the same inputs | Given `(password, salt, memoryKb=65536, iterations=3, parallelism=1, outputBytes=32)`, calling `PasswordKdf.derive(...)` twice returns identical 32-byte output on both Android and iOS | MUST |
| UPG-001-002 | ~~`authKey` and `wrappingKey` use domain-separated salts~~ **Superseded by [ADR-037](../decisions/037-single-argon2id-hkdf-key-split.md):** `authKey` and `wrappingKey` come from one Argon2id run, split by HKDF-SHA-256 labels | `derive(password, params)` runs Argon2id once and returns both keys, which differ; no salt the server serves at `/auth/params` makes the sent `authKey` unwrap the master key. (The salt-flip scheme let a server serve `salt XOR 0x01` and receive the wrapping key.) | MUST |
| UPG-001-003 | Salt is 16 bytes of cryptographically random data | `PasswordKdf.generateSalt()` returns 16 bytes; successive calls return different values; output passes a basic randomness sanity check (no all-zero, no repeating pattern) | MUST |
| UPG-001-004 | KDF parameters match server-mandated canonical set | `kdfFunction = "argon2id"`, `kdfMemoryKb = 65536`, `kdfIterations = 3`, `kdfParallelism = 1`, `outputBytes = 32` — any deviation causes `AUTH_KDF_MISMATCH`; client constants must equal these values | MUST |
| UPG-001-005 | `wrappedMasterKey` structure is 60 bytes (12 IV + 32 CT + 16 tag) | `wrapMasterKey(masterKey, wrappingKey)` produces exactly 60 bytes; unwrapMasterKey on those bytes recovers the original `masterKey` | MUST |
| UPG-001-006 | KDF derivation runs off the main thread | Platform `actual` of `PasswordKdf.derive(...)` dispatches work to a background dispatcher; no `CalledFromWrongThreadException` / main-thread violation on either platform | MUST |

---

### Two-Phase Registration

| ID | Description | Testable Condition | Priority |
|---|---|---|---|
| UPG-001-007 | Registration sends ZK payload, not plaintext password | `POST /auth/register` request body contains `{authKey, salt, kdfFunction, kdfMemoryKb, kdfIterations, kdfParallelism, wrappedMasterKey}` and does NOT contain `password` | MUST |
| UPG-001-008 | Server 202 PENDING_VERIFICATION routes to EmailVerifyScreen | After registration API returns 202, the navigation stack shows `EmailVerifyScreen`; it does NOT show the main screen or onboarding | MUST |
| UPG-001-009 | Unverified account cannot log in | `POST /auth/login` with valid `authKey` for a PENDING_VERIFICATION account returns `401 AUTH_INVALID_CREDENTIALS`; UI shows the generic "invalid credentials" error | MUST |
| UPG-001-010 | Verification deep link navigates to EmailVerifyScreen with success state | Opening `foldio://auth/verify?token=<valid>` triggers `GET /auth/verify?token=<valid>` → 204; app shows success state on `EmailVerifyScreen` or routes to login | MUST |
| UPG-001-011 | Invalid verification token shows error with recovery action | `GET /auth/verify?token=<expired>` → `400 AUTH_VERIFICATION_TOKEN_INVALID`; UI shows error and a "Resend verification email" action | MUST |
| UPG-001-012 | Resend verification always shows confirmation, regardless of email state | `POST /auth/verify/resend` with any email (unknown, pending, verified) → 204; UI shows "Verification email sent" without revealing account state | MUST |
| UPG-001-013 | Double-tap on resend sends at most one request | Two rapid taps on "Resend" button → exactly one `POST /auth/verify/resend` observed | MUST |
| UPG-001-014 | `AUTH_KDF_MISMATCH` on register surfaced as typed error | Server 400 `AUTH_KDF_MISMATCH` → `DataError.Auth.KdfMismatch` (or equivalent typed variant); UI shows an actionable message (not a generic snackbar) | MUST |
| UPG-001-015 | `AUTH_EMAIL_CONFLICT` on register surfaces actionable error pointing to login | Server 409 `AUTH_EMAIL_CONFLICT` → UI message identifies email as taken and links to login (preserves existing AC-001-009 shape) | MUST |

---

### ZK Login Flow

| ID | Description | Testable Condition | Priority |
|---|---|---|---|
| UPG-001-016 | Login fetches KDF params before deriving authKey | `POST /auth/login` is always preceded by `POST /auth/params`; client uses the returned `salt` + `kdf*` fields for derivation | MUST |
| UPG-001-017 | Login sends only `{email, authKey}` — no plaintext password | `POST /auth/login` request body does NOT contain `password`; network traffic inspection confirms | MUST |
| UPG-001-018 | Login response `wrappedMasterKey` is unwrapped to derive master key | After successful login, client calls `unwrapMasterKey(wrappedMasterKey, wrappingKey)` using the second Argon2id derivation; `MasterKeyVault.masterKey` is non-null | MUST |
| UPG-001-019 | `AUTH_INVALID_CREDENTIALS` on login shows generic error | Server `401 AUTH_INVALID_CREDENTIALS` → generic "Invalid email or password" message; error text is identical for unknown email, PENDING account, and wrong authKey | MUST |
| UPG-001-020 | Login failure does not persist master key or tokens | After `401` on login → `MasterKeyVault.masterKey` is null; `SecureTokenStore` contains no access or refresh token | MUST |
| UPG-001-021 | KDF derivation progress is visible to the user during login | While Argon2id derivation is running (expected ~500ms–2s on mid-range devices), a loading indicator is shown; the login button is non-interactive | SHOULD |

---

### Master Key in Memory Only

| ID | Description | Testable Condition | Priority |
|---|---|---|---|
| UPG-001-022 | Master key is never written to disk in plaintext | After successful login, inspection of DataStore / Keychain / NSUserDefaults / app-Documents directory shows no 32-byte blob that equals the raw master key bytes | MUST |
| UPG-001-023 | Master key is cleared from memory on logout | After `logout()` completes, `MasterKeyVault.masterKey` is null; no reference to the master key object remains in the vault | MUST |
| UPG-001-024 | Master key is cleared on SESSION_REVOKED | When `SessionManager.clearSession()` is called (including from the SSE `SESSION_REVOKED` handler), `MasterKeyVault.masterKey` is set to null | MUST |
| UPG-001-025 | Master key is cleared on AUTH_TOKEN_REUSE | When `TokenInterceptor` receives `AUTH_TOKEN_REUSE` → `clearSession()` → `MasterKeyVault` cleared before routing to login | MUST |
| UPG-001-026 | Master key is cleared on AUTH_INACTIVITY_EXPIRED | When `/auth/refresh` returns `401 AUTH_INACTIVITY_EXPIRED` → session cleared → `MasterKeyVault` cleared | MUST |

---

### Biometric Unlock (Device-Local Only — No Server Protocol)

> Note: this is entirely local hardware. No API endpoint is involved. No server receives any biometric data or biometric-session signal.

| ID | Description | Testable Condition | Priority |
|---|---|---|---|
| UPG-001-027 | First successful login prompts user to enable biometric unlock | After first password-based login on a biometric-capable device, a prompt appears asking "Enable biometric unlock?" with Accept and Decline options | SHOULD |
| UPG-001-028 | Accepting biometric enrolment wraps master key under hardware-backed key | `MasterKeyStore.wrap(masterKey)` stores the encrypted blob in platform secure storage (Android Keystore / iOS Keychain with `kSecAttrAccessibleWhenUnlockedThisDeviceOnly`); the raw master key bytes are NOT stored | MUST |
| UPG-001-029 | Subsequent cold starts prompt biometric instead of password | App relaunch with a biometric-enrolled session → system biometric prompt appears before the user reaches the main screen; password entry screen is not shown | SHOULD |
| UPG-001-030 | Successful biometric auth unwraps master key and proceeds to main screen | Biometric challenge succeeds → `MasterKeyStore.unwrap()` recovers master key → `MasterKeyVault.masterKey` is non-null → main screen shown | MUST |
| UPG-001-031 | Declining biometric falls back to password re-entry | User taps "Cancel" on the biometric prompt → password entry screen shown; after successful password + KDF derivation, master key is loaded and user proceeds to main screen | MUST |
| UPG-001-032 | Declining biometric enrolment prompt does not break the session | After declining the biometric enrolment prompt on first login → user is taken directly to main screen without biometric; subsequent launches show the biometric-enrolment prompt again (or a Settings option) | SHOULD |
| UPG-001-033 | Biometric-wrapped key is excluded from device backups | `MasterKeyStore` storage item is marked with backup-exclusion flags: Android `FLAG_SECURE` or `BACKUP_TRANSPORT_EXCLUDE`; iOS `kSecAttrSynchronizable = false` + `kSecAttrAccessibleWhenUnlockedThisDeviceOnly` | MUST |
| UPG-001-034 | Biometric hardware unavailability falls back gracefully | On a device with no biometric hardware or no enrolled biometrics, biometric enrolment prompt is not shown; cold start proceeds directly to password re-entry without a crash | MUST |
| UPG-001-035 | Biometric "Enable / Disable" toggle visible in Settings | Settings screen contains a toggle for biometric unlock; toggling off calls `MasterKeyStore.clear()` and removes the wrapped key blob | SHOULD |

---

### Password Change (Replaces Password Reset)

| ID | Description | Testable Condition | Priority |
|---|---|---|---|
| UPG-001-036 | Password change phase 1 requires an active authenticated session | `POST /auth/password-change` is sent with `Authorization: Bearer <accessToken>`; without a valid token, the endpoint returns 401 and the UI routes to login | MUST |
| UPG-001-037 | Phase 1 payload contains `oldAuthKey`, `newAuthKey`, `newSalt`, `newKdf*`, `newWrappedMasterKey` | Request body matches the spec schema exactly; `password` field is absent; `newWrappedMasterKey` is the same master key re-wrapped under the new wrapping key | MUST |
| UPG-001-038 | Phase 1 returns 202 and shows "Check your email to confirm" UI | Server `202 Accepted` → UI shows a confirmation state with instructions to check email; no session change occurs yet | MUST |
| UPG-001-039 | Phase 1 pending bundle has 1-hour TTL; a new request supersedes the old | Submitting phase 1 twice: only the second `newWrappedMasterKey` takes effect (server behavior); UI allows re-submission without error | SHOULD |
| UPG-001-040 | `AUTH_INVALID_CREDENTIALS` on phase 1 shown as "Current password incorrect" | Server `401 AUTH_INVALID_CREDENTIALS` → typed error `DataError.Auth.InvalidCredentials`; UI shows "Current password is incorrect" | MUST |
| UPG-001-041 | Password change confirm deep link is sessionless | `POST /auth/password-change/confirm` request body is `{token}` only; no Bearer token is required or sent | MUST |
| UPG-001-042 | Successful confirm deep link atomically promotes new credential and revokes all refresh tokens | After `204` from confirm: (a) server promotes staged bundle, (b) all existing refresh tokens are invalidated, (c) client clears its local session and routes to login | MUST |
| UPG-001-043 | `INVALID_PASSWORD_CHANGE_TOKEN` on confirm shows error with recovery path | Server `401 INVALID_PASSWORD_CHANGE_TOKEN` → `DataError.Auth.InvalidPasswordChangeToken`; UI shows error and "Request a new link" action | MUST |
| UPG-001-044 | Confirm deep link with missing / malformed token shows error, no crash | `foldio://auth/password-change/confirm` with absent or mal-formed `token` param → error state shown; no crash; no API call made | MUST |
| UPG-001-045 | Mismatched passwords on `PasswordChangeScreen` rejected client-side | "New password" ≠ "Confirm new password" → inline validation error before any HTTP call | MUST |
| UPG-001-046 | Old password on `PasswordChangeScreen` must pass email presence validation | If "Current password" field is empty → submit disabled or "Password required" shown; zero HTTP requests | MUST |
| UPG-001-047 | New password validated against same rules as registration | All five rules (min 9 chars, upper, lower, digit, special) enforced on `PasswordChangeScreen` client-side | MUST |

---

### Token Rotation Hardening (Closes DEV-002)

| ID | Description | Testable Condition | Priority |
|---|---|---|---|
| UPG-001-048 | `AUTH_TOKEN_REUSE` is parsed as a distinct typed error | `/auth/refresh` response with `401 AUTH_TOKEN_REUSE` → `DataError.Auth.TokenReuse` (not generic `UNAUTHORIZED`); TokenInterceptor branches on this code | MUST |
| UPG-001-049 | `AUTH_TOKEN_REUSE` triggers immediate logout + login screen with security message | On `AUTH_TOKEN_REUSE`: (1) `clearSession()` called, (2) `MasterKeyVault` cleared, (3) navigation to login, (4) a security-specific snackbar or banner visible ("Session terminated due to suspicious activity") | MUST |
| UPG-001-050 | `AUTH_TOKEN_REUSE` during background refresh shows security warning without crashing | Background refresh (app in background / foreground) returning `AUTH_TOKEN_REUSE` → same flow as UPG-001-049; no crash; snackbar visible on next foreground event if user was in background | MUST |

---

### Typed Error Codes (Closes DEV-001)

| ID | Description | Testable Condition | Priority |
|---|---|---|---|
| UPG-001-051 | `AUTH_KDF_MISMATCH` maps to `DataError.Auth.KdfMismatch` | `responseToResult()` or equivalent parses `400 AUTH_KDF_MISMATCH` body and returns typed variant; repository propagates it to ViewModel | MUST |
| UPG-001-052 | `AUTH_INVALID_CREDENTIALS` maps to `DataError.Auth.InvalidCredentials` | `401 AUTH_INVALID_CREDENTIALS` → typed variant; ViewModel branches on it to show "Invalid email or password" | MUST |
| UPG-001-053 | `AUTH_VERIFICATION_TOKEN_INVALID` maps to `DataError.Auth.VerificationTokenInvalid` | `400 AUTH_VERIFICATION_TOKEN_INVALID` → typed variant; `EmailVerifyScreen` ViewModel branches on it | MUST |
| UPG-001-054 | `AUTH_TOKEN_EXPIRED` maps to `DataError.Auth.TokenExpired` | `/auth/refresh` returning `401 AUTH_TOKEN_EXPIRED` → typed variant; session cleared; user routed to login | MUST |
| UPG-001-055 | `AUTH_INACTIVITY_EXPIRED` maps to `DataError.Auth.InactivityExpired` | `/auth/refresh` returning `401 AUTH_INACTIVITY_EXPIRED` → typed variant; session cleared; user sees "Session expired due to inactivity" | MUST |
| UPG-001-056 | `AUTH_TOKEN_REUSE` maps to `DataError.Auth.TokenReuse` | See UPG-001-048 | MUST |
| UPG-001-057 | `INVALID_PASSWORD_CHANGE_TOKEN` maps to `DataError.Auth.InvalidPasswordChangeToken` | `401 INVALID_PASSWORD_CHANGE_TOKEN` from `/auth/password-change/confirm` → typed variant | MUST |
| UPG-001-058 | Generic `VALIDATION_ERROR` (400) parses `details` map for field-level errors | `400 VALIDATION_ERROR` response body contains `details: {fieldName: message}`; `ApiErrorDto` deserializes this; ViewModel can surface per-field messages (closes DEV-001 properly) | MUST |
| UPG-001-059 | Error body is parsed only for 4xx responses; 5xx remains `DataError.Remote.SERVER_ERROR` | A 500 response does not attempt to parse `ApiErrorDto`; no `JsonParsingException` propagates to the ViewModel | MUST |

---

### Email Enumeration Resistance

| ID | Description | Testable Condition | Priority |
|---|---|---|---|
| UPG-001-060 | `/auth/params` returns a deterministic synthetic salt for unknown emails | Two calls to `/auth/params` with the same unknown email return the same `salt` value; this prevents timing-based enumeration | MUST |
| UPG-001-061 | Login error message is identical for unknown email, PENDING account, and wrong authKey | All three failure paths produce the same UI string "Invalid email or password"; the string resource must be shared, not three separate copies | MUST |
| UPG-001-062 | `/auth/verify/resend` UI message does not reveal whether the email is registered | 204 response always shows the same "Verification email sent" message regardless of server state | MUST |

---

### Rate-Limit Handling

| ID | Description | Testable Condition | Priority |
|---|---|---|---|
| UPG-001-063 | `429 RATE_LIMITED` maps to `DataError.Remote.RateLimited` with `retryAfterSeconds` | `429` response with `Retry-After: 30` header → typed error carries the seconds value; UI surfaces "Too many attempts. Try again in 30 seconds." | MUST |
| UPG-001-064 | Rate-limit message shows the `Retry-After` countdown where available | UI parses the `Retry-After` header value and displays it in the error message; if the header is absent, shows a generic "too many attempts" message | SHOULD |
| UPG-001-065 | Confirm-change rate-limit is per source IP (not email) | `/auth/password-change/confirm` 429 is surfaced without exposing the email; the error message is generic | MUST |

---

### Deletion of Old Password-Reset Screens

| ID | Description | Testable Condition | Priority |
|---|---|---|---|
| UPG-001-066 | `ForgotPasswordScreen` and `ForgotPasswordViewModel` are deleted | No file at `auth/presentation/passwordreset/ForgotPassword*.kt` exists on HEAD after the upgrade | MUST |
| UPG-001-067 | `ResetPasswordScreen` and `ResetPasswordViewModel` are deleted | No file at `auth/presentation/passwordreset/ResetPassword*.kt` exists on HEAD after the upgrade | MUST |
| UPG-001-068 | Navigation graph contains no route to ForgotPassword or ResetPassword | Navigation route definitions do not include `ForgotPassword` or `ResetPassword` destinations | MUST |
| UPG-001-069 | Old password-reset DTOs are deleted | `PasswordResetRequestDto.kt` and `PasswordResetConfirmRequest.kt` do not exist on HEAD | MUST |
| UPG-001-070 | `AuthRepository` interface no longer declares `requestPasswordReset` or `confirmPasswordReset` | `AuthRepository.kt` contains no `requestPasswordReset` or `confirmPasswordReset` method signature | MUST |

---

**New AC total: 70** (UPG-001-001 through UPG-001-070)

---

## 2. Regression Risk List

Every existing AC-001 criterion is classified below. For HIGH and MEDIUM risk items, the
backward-compatibility invariant the implementation must preserve is stated explicitly.

---

### Registration (AC-001-001 to AC-001-012)

| AC | Risk | Rationale & Invariant |
|---|---|---|
| AC-001-001 | **HIGH** | Registration no longer returns a token pair on 202; it returns `PENDING_VERIFICATION`. The AC as written ("returns a valid token pair") is now incorrect. The upgrade must update the criterion: successful registration routes to `EmailVerifyScreen`, not main screen. The token pair arrives only after email verification + login. |
| AC-001-002 | **HIGH** | Onboarding flow is not shown after registration anymore — the user is in PENDING state. Onboarding must now be shown after the first successful login following verification. The device-local flag logic is unchanged but the trigger point moves. |
| AC-001-003 | **LOW** | Device-local flag logic is unchanged. The second-device case still works. |
| AC-001-004 | **LOW** | Client-side password validation rules are unchanged. |
| AC-001-005 | **LOW** | Unchanged. |
| AC-001-006 | **LOW** | Unchanged. |
| AC-001-007 | **LOW** | Unchanged. |
| AC-001-008 | **LOW** | Unchanged. |
| AC-001-009 | **LOW** | `AUTH_EMAIL_CONFLICT` is still returned (409). Error code name has not changed. UPG-001-015 preserves this shape. |
| AC-001-010 | **HIGH** | DEV-001 is now being closed. `VALIDATION_ERROR` with `details` must be parsed (UPG-001-058). The criterion was previously deferred — it now becomes a PASS requirement. |
| AC-001-011 | **LOW** | Unchanged. |
| AC-001-012 | **LOW** | Unchanged. |

---

### Login (AC-001-013 to AC-001-017)

| AC | Risk | Rationale & Invariant |
|---|---|---|
| AC-001-013 | **HIGH** | Login response shape changes: it now includes `wrappedMasterKey`, `salt`, `kdf*` in addition to the token pair. `onboardingCompleted` may or may not still be present (API doc does not mention it in the new LoginResponseDto — see GAP-001 below). The ViewModel and `AuthInfo` domain model must be extended to carry `wrappedMasterKey` + `salt` + `kdf*` for the unwrap step. |
| AC-001-014 | **MEDIUM** | After login, the master-key unwrap step is now interposed between token receipt and main-screen navigation. If unwrap fails (wrong key derivation, corrupted blob), the user must not be stranded on a blank screen. The upgrade must ensure unwrap failure surfaces an actionable error and clears the partial session. |
| AC-001-015 | **LOW** | Generic error message requirement is unchanged; now explicitly enforced by UPG-001-019 + UPG-001-061. |
| AC-001-016 | **LOW** | Tokens are still cleared on failed login. Now also: master key must not be stored on failure. UPG-001-020 covers the additive requirement. |
| AC-001-017 | **LOW** | Unchanged. |

---

### Logout (AC-001-018 to AC-001-022)

| AC | Risk | Rationale & Invariant |
|---|---|---|
| AC-001-018 | **LOW** | `/auth/logout` contract is unchanged (Bearer + refreshToken body). |
| AC-001-019 | **LOW** | Server-side token invalidation behavior is unchanged. |
| AC-001-020 | **MEDIUM** | After logout, master key must also be cleared (UPG-001-023). If `MasterKeyVault` is not cleared, subsequent cold start could attempt biometric unlock for a no-longer-valid session. The upgrade must call `MasterKeyVault.clear()` inside `SessionManager.clearSession()`. |
| AC-001-021 | **LOW** | Token storage cleared on logout. Now also: `MasterKeyStore` biometric blob must be cleared on explicit logout (or retained for re-authentication — see GAP-002 below). |
| AC-001-022 | **LOW** | SSE `SESSION_REVOKED` handling is a Wave 3 concern. This AC is still deferred. |

---

### Session Persistence (AC-001-023 to AC-001-027)

| AC | Risk | Rationale & Invariant |
|---|---|---|
| AC-001-023 | **HIGH** | Cold-start session hydration now has a new mandatory step: the app cannot route to main screen until the master key is either (a) unwrapped via biometric or (b) obtained via password re-entry. The `SessionManagerImpl.isHydrated` gate in `App.kt` must remain but its semantics now expand: hydrated + biometric-success (or password re-entry) before routing to content. A blank screen during this window is unacceptable — a loading/unlock indicator must be shown. |
| AC-001-024 | **LOW** | Transparent token refresh via `TokenInterceptor` is unchanged. |
| AC-001-025 | **LOW** | Token persistence-before-retry invariant is unchanged. |
| AC-001-026 | **MEDIUM** | `AUTH_INACTIVITY_EXPIRED` is now a typed error (UPG-001-055). The current code maps all `/auth/refresh` 401s identically; the upgrade must branch on this code to show the "session expired due to inactivity" message. |
| AC-001-027 | **MEDIUM** | Same: `AUTH_TOKEN_EXPIRED` must be distinguished from `AUTH_TOKEN_REUSE` and `AUTH_INACTIVITY_EXPIRED`. Each produces a different UX message and the master key must be cleared in all paths. |

---

### Token Management (AC-001-028 to AC-001-031)

| AC | Risk | Rationale & Invariant |
|---|---|---|
| AC-001-028 | **LOW** | `TokenInterceptor`'s `refreshMutex` logic is unchanged. |
| AC-001-029 | **LOW** | No-retry-after-failure logic is unchanged. |
| AC-001-030 | **HIGH** | `TOKEN_REUSE_DETECTED` was the old code name; the API now uses `AUTH_TOKEN_REUSE`. The `TokenInterceptor` currently does not distinguish this case (DEV-002). The upgrade must: (1) rename the constant, (2) parse the body, (3) emit a security event. This is the primary DEV-002 resolution. Must preserve: all tokens cleared + master key cleared + user routed to login + security snackbar shown. |
| AC-001-031 | **LOW** | Single-in-flight refresh constraint is unchanged. |

---

### Password Reset (AC-001-032 to AC-001-039)

| AC | Risk | Rationale & Invariant |
|---|---|---|
| AC-001-032 | **HIGH** | `/auth/password-reset/request` no longer exists. This AC is obsoleted by UPG-001-038 (phase 1 returns 202, not 204). The acceptance verifier must mark AC-001-032 as superseded and verify UPG-001-038 instead. |
| AC-001-033 | **HIGH** | Superseded. Enumeration protection is now achieved at the login level (identical error for all 401 paths) and at `/auth/verify/resend` (always 204). The new equivalent is UPG-001-062. |
| AC-001-034 | **HIGH** | `/auth/password-reset/confirm` no longer exists. Superseded by UPG-001-041 + UPG-001-042. |
| AC-001-035 | **HIGH** | Superseded. The test flow after a successful password change is: confirm deep link → 204 → all sessions revoked → user must log in again with new password. Covered by UPG-001-042. |
| AC-001-036 | **HIGH** | Superseded. Old password fails is still verifiable but the mechanism differs: the server promotes new credential atomically, so the old authKey no longer matches `SHA-256(authKey)` stored server-side. |
| AC-001-037 | **HIGH** | Superseded by UPG-001-043 (`INVALID_PASSWORD_CHANGE_TOKEN`). |
| AC-001-038 | **LOW** | Password rules validation on the change screen maps 1:1 to UPG-001-047. |
| AC-001-039 | **HIGH** | Now DEV-001 must be fixed (UPG-001-058). `VALIDATION_ERROR` with `details` is parseable. |

---

### Security (AC-001-040 to AC-001-044)

| AC | Risk | Rationale & Invariant |
|---|---|---|
| AC-001-040 | **MEDIUM** | Access token still must not be written to disk. Additionally, the master key itself must not appear in any persistent storage. UPG-001-022 is the additive requirement. |
| AC-001-041 | **LOW** | Refresh token encryption-at-rest contract is unchanged. |
| AC-001-042 | **MEDIUM** | authKey derivation (intermediate) and master key must not appear in logs. The upgrade must ensure `PasswordKdf.derive(...)` and master-key bytes are not logged at any level. |
| AC-001-043 | **LOW** | No new credentials introduced; client constants (KDF params) are not secrets. |
| AC-001-044 | **LOW** | HTTPS enforcement is unchanged. |

---

### Error Handling (AC-001-045 to AC-001-055)

| AC | Risk | Rationale & Invariant |
|---|---|---|
| AC-001-045 | **LOW** | Network error handling is unchanged. |
| AC-001-046 | **LOW** | 5xx retry behavior is unchanged. |
| AC-001-047 | **LOW** | Double-tap deduplication unchanged. |
| AC-001-048 | **LOW** | Double-tap deduplication unchanged. |
| AC-001-049 | **HIGH** | `TOKEN_REUSE_DETECTED` is now `AUTH_TOKEN_REUSE`. DEV-002 is closed. The backward-compat invariant: security-specific snackbar must be shown on top of (or immediately before) the login screen. |
| AC-001-050 | **LOW** | No-loop-after-refresh invariant unchanged. |
| AC-001-051 | **HIGH** | `ResetPasswordScreen` is deleted. This AC is obsoleted. The equivalent for the new flow is UPG-001-044 (`PasswordChangeConfirmScreen` deep link with missing token). |
| AC-001-052 | **MEDIUM** | Password-mismatch check moves from `ResetPasswordScreen` to `PasswordChangeScreen`. UPG-001-045 is the new criterion. |
| AC-001-053 | **LOW** | Offline state blocks login unchanged. |
| AC-001-054 | **HIGH** | `ForgotPasswordScreen` is deleted. This AC is obsoleted. The equivalent offline guard is on `PasswordChangeScreen` (phase 1, which requires an authenticated session; offline means the request cannot reach the server). |
| AC-001-055 | **LOW** | Offline logout behavior (GAP-002) is unchanged. |

---

### Onboarding (AC-001-056 to AC-001-060)

| AC | Risk | Rationale & Invariant |
|---|---|---|
| AC-001-056 | **HIGH** | The trigger point changes. Fresh install → registration → PENDING_VERIFICATION → email click → login → master-key unwrap → THEN onboarding. The device-local flag check must occur after the first successful login (token receipt + master-key unwrap), not after registration. |
| AC-001-057 | **LOW** | Flag persistence mechanism is unchanged. |
| AC-001-058 | **LOW** | Flag check on subsequent logins is unchanged. |
| AC-001-059 | **LOW** | `onboardingCompleted` field from token response (if still present) must still be ignored. |
| AC-001-060 | **LOW** | Uninstall clears the device-local flag; unchanged. |

---

### Data Isolation (AC-001-061 to AC-001-063)

| AC | Risk | Rationale & Invariant |
|---|---|---|
| AC-001-061 | **LOW** | Server-enforced isolation is unchanged. |
| AC-001-062 | **LOW** | Unchanged. |
| AC-001-063 | **LOW** | Unchanged. |

---

### Platform-Specific Android (AND-001 to AND-004)

| AC | Risk | Rationale & Invariant |
|---|---|---|
| AND-001 | **LOW** | Refresh token encryption at rest is unchanged. |
| AND-002 | **LOW** | DataStore flag is unchanged. |
| AND-003 | **MEDIUM** | New `PasswordKdf.android.kt` actual must compile on API 29+. If it uses a JVM library (BouncyCastle / libsodium-jvm), the library's minSdk must be verified. |
| AND-004 | **LOW** | Interceptor scope rule is unchanged. `MasterKeyVault` must similarly hold no Activity reference. |

---

### Platform-Specific iOS (IOS-001 to IOS-004)

| AC | Risk | Rationale & Invariant |
|---|---|---|
| IOS-001 | **LOW** | Refresh token Keychain storage is unchanged. |
| IOS-002 | **LOW** | NSUserDefaults flag is unchanged. |
| IOS-003 | **MEDIUM** | New `PasswordKdf.ios.kt` actual + `MasterKeyStore.ios.kt` must compile and pass iOS tests. |
| IOS-004 | **MEDIUM** | The master-key biometric store (`MasterKeyStore.ios.kt`) MUST require biometric. The refresh-token Keychain item (IOS-001 / IOS-004) must still NOT require biometric. These are two separate Keychain items with different access controls. |

---

### Cross-Cutting: Reliability (REL-001 to REL-003)

| AC | Risk | Rationale & Invariant |
|---|---|---|
| REL-001 | **LOW** | Network error surface requirement is unchanged. |
| REL-002 | **LOW** | 5xx retry requirement is unchanged. |
| REL-003 | **MEDIUM** | Network failure mid-Argon2id derivation (params fetched, derivation done, login call fails) must not leave the app in a bad state. The upgrade must ensure partial KDF state is discarded on failure; no master key fragment is persisted. |

---

### Cross-Cutting: Performance (PERF-001 to PERF-002)

| AC | Risk | Rationale & Invariant |
|---|---|---|
| PERF-001 | **LOW** | Login screen render time is unchanged. KDF derivation happens after form submission, not on screen open. |
| PERF-002 | **HIGH** | Argon2id derivation is CPU-intensive. The `PasswordKdf.derive(...)` call MUST dispatch to a background thread. If the main thread is blocked during derivation, PERF-002 fails. `PasswordKdf.android.kt` and `PasswordKdf.ios.kt` actuals must enforce this. UPG-001-006 is the new test criterion. |

---

### Cross-Cutting: Data Durability (DUR-001 to DUR-002)

| AC | Risk | Rationale & Invariant |
|---|---|---|
| DUR-001 | **LOW** | Refresh token persistence across process kill is unchanged. |
| DUR-002 | **LOW** | Crash-safety of token write is still unresolved (GAP-003). The upgrade does not change this surface. |

---

**HIGH RISK count: 18** (AC-001-001, -002, -010, -013, -023, -030, -032, -033, -034, -035, -036, -037, -039, -049, -051, -054, -056, PERF-002)
**MEDIUM RISK count: 11** (AC-001-014, -020, -026, -027, -040, -042, -052, AND-003, IOS-003, IOS-004, REL-003)

---

## 3. Agent Scope Declaration

Per `kmp-feature-pipeline/scope-boundaries.md`. No agent is idle. Dependencies flow:
R1 (shared-dev + platform devs) must merge before R2 (all remaining agents).

---

### shared-dev

Owns all commonMain changes:

- `core/domain/crypto/` — new package with:
  - `KdfParams.kt` — data class holding `(salt, kdfFunction, kdfMemoryKb, kdfIterations, kdfParallelism, outputBytes)`
  - `WrappedMasterKey.kt` — value class wrapping a 60-byte ByteArray
  - `MasterKey.kt` — value class holding 32-byte ByteArray, overrides `equals`/`hashCode` to constant-time compare
  - `MasterKeyVault.kt` — singleton in-memory holder: `set(key)`, `get(): MasterKey?`, `clear()`; thread-safe via `AtomicReference` or `Mutex`
- `expect fun PasswordKdf.derive(password: String, params: KdfParams): ByteArray` — in `core/domain/crypto/`
- `expect fun PasswordKdf.generateSalt(): ByteArray`
- `expect class MasterKeyStore` — in `core/domain/crypto/`, wraps/unwraps master key in hardware-backed storage
- `auth/data/AuthApiService.kt` — rewrite:
  - Delete: `login(email, password)`, `register(email, password)`, `requestPasswordReset(email)`, `confirmPasswordReset(token, newPassword)`
  - Add: `getKdfParams(email)`, `register(dto: RegisterRequestDto)`, `verifyEmail(token)`, `resendVerification(email)`, `login(dto: LoginRequestDto)`, `changePassword(dto: PasswordChangeRequestDto)`, `confirmPasswordChange(token)`
  - Retain: `refreshToken(refreshToken)`, `logout(refreshToken, accessToken)`
- `auth/data/dto/` — new DTOs:
  - `KdfParamsResponseDto.kt`
  - `RegisterRequestDto.kt` (new fields: `authKey`, `salt`, `kdf*`, `wrappedMasterKey`)
  - `LoginRequestDto.kt` (fields: `email`, `authKey`)
  - `LoginResponseDto.kt` (extends `TokenResponseDto` with `wrappedMasterKey`, `salt`, `kdf*`)
  - `PasswordChangeRequestDto.kt`
  - `PasswordChangeConfirmRequestDto.kt`
  - Delete: `PasswordResetRequestDto.kt`, `PasswordResetConfirmRequest.kt`
  - Modify: `LoginRequest.kt` → `LoginRequestDto.kt`; `RegisterRequest.kt` → `RegisterRequestDto.kt`
- `auth/data/AuthRepositoryImpl.kt` — rewrite to match new `AuthRepository` interface
- `auth/domain/AuthRepository.kt` — replace `login(email, password)` + `register(email, password)` + `requestPasswordReset` + `confirmPasswordReset` with ZK equivalents; add `verifyEmail`, `resendVerification`, `changePassword`, `confirmPasswordChange`
- `auth/domain/AuthInfo.kt` — extend with `wrappedMasterKey: WrappedMasterKey`, `kdfParams: KdfParams`
- `auth/domain/` — new `AuthError.kt` sealed class (or extension of `DataError`) for typed codes: `KdfMismatch`, `InvalidCredentials`, `VerificationTokenInvalid`, `TokenExpired`, `InactivityExpired`, `TokenReuse`, `InvalidPasswordChangeToken`
- `core/data/network/HttpClientExt.kt` — parse `ApiErrorDto(code, message, details)` for 4xx; map auth-specific codes to `DataError.Auth.*`
- Koin DI — update auth module with new types (`MasterKeyVault`, `PasswordKdf`, `MasterKeyStore`); remove `ForgotPasswordViewModel`, `ResetPasswordViewModel`; add `EmailVerifyViewModel`, `PasswordChangeViewModel`, `PasswordChangeConfirmViewModel`

---

### android-dev

Owns androidMain changes:

- `PasswordKdf.android.kt` — `actual fun` wrapping Argon2id via `BouncyCastle` (preferred; already in dependency tree) or `libsodium-android`; must dispatch to `Dispatchers.IO`
- `MasterKeyStore.android.kt` — `actual class`:
  - Wrap: `KeyGenerator` with `KeyGenParameterSpec` (`PURPOSE_ENCRYPT_OR_DECRYPT`, `BLOCK_MODE_GCM`, `ENCRYPTION_PADDING_NONE`, `setUserAuthenticationRequired = false` for wrapped-key storage) + encrypt master key bytes → store in `EncryptedDataStore` (not EncryptedSharedPreferences — per existing memory)
  - Biometric gate (optional wrap): `BiometricPrompt` / `BiometricManager` for the user-visible enrolment prompt; the key itself is in Keystore, prompt unlocks it
  - `unwrap()` calls `BiometricPrompt.authenticate(...)` if biometric is enrolled, else requires password re-entry signal
  - `clear()` deletes the Keystore alias
- Deep-link intent filter — add `<intent-filter>` in `AndroidManifest.xml` for `foldio://auth/verify` and `foldio://auth/password-change/confirm` paths
- `PasswordKdf.generateSalt()` — delegate to `SecureRandom`

---

### ios-dev

Owns iosMain changes:

- `PasswordKdf.ios.kt` — `actual fun` wrapping Argon2id via `libsodium.xcframework` (Sodium pod, already used for upload encryption in R5) or CryptoKit argon2id (not available in CryptoKit — use libsodium); dispatches to background thread via `kotlinx.coroutines.newSingleThreadContext` or `Dispatchers.Default`
- `MasterKeyStore.ios.kt` — `actual class`:
  - Wrap: `SecItemAdd` with `kSecClassGenericPassword`, `kSecAttrService = "foldio.masterKey"`, `kSecAttrAccessibleWhenUnlockedThisDeviceOnly`, `kSecAttrSynchronizable = false`
  - Biometric gate: `LAContext.evaluatePolicy(.deviceOwnerAuthenticationWithBiometrics, ...)` before `SecItemCopyMatching`
  - `clear()` → `SecItemDelete`
  - Backup-exclusion: `kSecAttrSynchronizable = false` is sufficient; additionally set `isExcludedFromBackup` on the backing file if using file-based storage
- URL scheme handler — add `foldio://` scheme in `Info.plist`; `AppDelegate` / `SceneDelegate` routes `auth/verify` and `auth/password-change/confirm` paths to the KMP navigation layer

---

### presentation-dev

Owns presentation layer changes (commonMain):

- **New screens** (each = Action + Event + State + ViewModel + Screen):
  - `auth/presentation/emailverify/` — `EmailVerifyScreen`: shows "Check your email", Resend button, handles deep-link success/failure states; `EmailVerifyViewModel` calls `authRepository.verifyEmail(token)` and `authRepository.resendVerification(email)`
  - `auth/presentation/passwordchange/` — `PasswordChangeScreen`: current password + new password + confirm, submits phase 1; requires authenticated session; `PasswordChangeViewModel`
  - `auth/presentation/passwordchangeconfirm/` — `PasswordChangeConfirmScreen`: sessionless, receives token from deep link, calls phase 2; `PasswordChangeConfirmViewModel`
- **Deleted screens**: `auth/presentation/passwordreset/` entire directory (ForgotPassword*, ResetPassword*)
- **Modified screens**:
  - `LoginScreen` / `LoginViewModel` — replace `password` parameter in API call with KDF derivation flow; add `MasterKeyVault` write; add biometric unlock prompt on cold start if `MasterKeyStore.hasBiometric()`; show KDF loading indicator
  - `RegisterScreen` / `RegisterViewModel` — call `getKdfParams` + derive + submit `RegisterRequestDto`; handle 202 routing to `EmailVerifyScreen`; remove immediate session creation
- **Navigation graph** — add `EmailVerify`, `PasswordChange`, `PasswordChangeConfirm` routes; remove `ForgotPassword`, `ResetPassword` routes; add deep-link route matchers for verify and password-change-confirm
- **Error → UiText mappings** — add string resources for: `AUTH_KDF_MISMATCH`, `AUTH_VERIFICATION_TOKEN_INVALID`, `AUTH_TOKEN_REUSE` (security variant), `AUTH_INACTIVITY_EXPIRED`, `INVALID_PASSWORD_CHANGE_TOKEN`; share existing `AUTH_INVALID_CREDENTIALS` string across all three enumeration-resistant paths
- **Biometric unlock prompt** — bottom sheet or dialog shown after first successful login and on cold start if enrolled; both "Enable" and "Decline" paths must be covered

---

### designer

- Re-fetch revised Figma `1:705` (auth section) via Figma MCP
- Existing `docs/design-cache/auth-figma.md` and `docs/design-cache/auth-pixel-delta.md` are stale — regenerate before Phase 3
- Produce design cache entries for: `EmailVerifyScreen`, `PasswordChangeScreen`, `PasswordChangeConfirmScreen`, biometric unlock prompt
- Confirm deletion of `ForgotPasswordScreen` + `ResetPasswordScreen` is reflected in Figma (no orphaned frames)
- The 5 pending auth spec gaps in `docs/design-cache/auth-figma-pending-tasks.md` may be partially resolved by the new flow (reset is gone; email verify is new); update that file after re-fetch

---

## 4. Deviation Resolution

### DEV-001 — Server `VALIDATION_ERROR` details not parsed

**AC that closes it:** UPG-001-058 (parse `ApiErrorDto` with `details` map for 4xx) + UPG-001-051 through UPG-001-057 (all typed auth error codes)

**What code change closes it:**

`core/data/network/HttpClientExt.kt` — `responseToResult()` currently maps HTTP 400 → flat `DataError.Remote.BAD_REQUEST`. The change introduces:

1. An `ApiErrorDto(code: String, message: String?, details: Map<String, String>?)` data class.
2. For 4xx responses, `responseToResult()` attempts to deserialize the body as `ApiErrorDto`. On success, it maps `code` to a typed `DataError` variant via a lookup table. On parse failure, it falls back to `DataError.Remote.BAD_REQUEST`.
3. `DataError` is extended with an `Auth` sealed sub-class (or `DataError.Remote` gains auth-specific variants) carrying the typed codes.
4. `RegisterViewModel` and `PasswordChangeViewModel` branch on `DataError.Auth.KdfMismatch` vs `DataError.Auth.InvalidCredentials` vs `VALIDATION_ERROR` with `details`.

**Test that pins the resolution:**

A unit test in `commonTest` mocks the HTTP engine to return `400 {"code":"VALIDATION_ERROR","details":{"email":"must be a valid email"}}` on `POST /auth/register`. Asserts that `authRepository.register(...)` returns `DataError.Auth.ValidationError` carrying `details["email"] = "must be a valid email"`. A second test for `400 {"code":"AUTH_KDF_MISMATCH"}` asserts `DataError.Auth.KdfMismatch` is returned. No `BAD_REQUEST` fallback should fire for either.

---

### DEV-002 — `TOKEN_REUSE_DETECTED` not distinguished from generic 401

**AC that closes it:** UPG-001-048, UPG-001-049, UPG-001-050, UPG-001-056

**What code change closes it:**

`auth/data/token/TokenInterceptor.kt` — the `onFailure { _ -> sessionManager.clearSession() }` lambda currently ignores the error type. The change:

1. DEV-001's `ApiErrorDto` parsing must already land first (R1) so the interceptor can read the body.
2. `onFailure { error -> ... }` branches on error type:
   - `DataError.Auth.TokenReuse` → `masterKeyVault.clear()` → `sessionManager.clearSession()` → `sessionEventBus.emit(SessionEvent.TokenReuse)` (new event)
   - `DataError.Auth.InactivityExpired` → same flow → `sessionEventBus.emit(SessionEvent.InactivityExpired)`
   - `DataError.Auth.TokenExpired` → same flow → `sessionEventBus.emit(SessionEvent.TokenExpired)`
   - Other → same flow → generic logout event
3. `App.kt` (or a root composable) collects from `sessionEventBus` and shows the appropriate snackbar before or concurrently with login routing.

**Test that pins the resolution:**

A unit test mocks `/auth/refresh` to return `401 {"code":"AUTH_TOKEN_REUSE"}`. Asserts: (a) `sessionManager.clearSession()` called exactly once, (b) `masterKeyVault.get()` returns null after the call, (c) `sessionEventBus` emits `SessionEvent.TokenReuse`. A separate integration-style test verifies the snackbar string resource key is `R.string.error_session_token_reuse` (or equivalent) and differs from the generic logout message.

---

## 5. GAPs — Resolutions

GAPs A, B, C resolved by user 2026-05-07. GAP-D remains low-urgency.

---

### GAP-UPG-001-A — Email-verify deep link delivery — **RESOLVED**

**Decision:** Support **both** custom scheme (`foldio://auth/verify?token=...`) AND Universal/App Links (`https://foldio.app/auth/verify?token=...`). Email contains the https URL; platform link-association tables route it into the app when installed, fall back to a web page otherwise. Custom scheme is the in-app fallback for cases where the user pastes a token manually or transitions inside the app.

**Implementation impact:**
- `android-dev`: AndroidManifest.xml registers BOTH an `<intent-filter>` for `foldio://auth/verify` (custom scheme) AND an `android:autoVerify="true"` `<intent-filter>` for `https://foldio.app/auth/verify` (App Links). Same activity handles both. Requires `assetlinks.json` published at `https://foldio.app/.well-known/assetlinks.json` (server-side; flag as ops dependency).
- `ios-dev`: `Info.plist` registers `foldio` URL scheme. Universal Links require an `apple-app-site-association` file at `https://foldio.app/.well-known/apple-app-site-association` and the `Associated Domains` capability in Xcode (`applinks:foldio.app`). Same `SceneDelegate.scene(_:openURLContexts:)` and `application(_:continue:restorationHandler:)` handlers.
- `presentation-dev`: One `EmailVerifyScreen` consumes the token from either route via the navigation graph's typed deep-link argument. Same applies to `PasswordChangeConfirmScreen`.

**Server-side assets required (not in scope of this upgrade — flag for ops):** `assetlinks.json` and `apple-app-site-association` files at the production domain. Until those land, only the custom scheme will route correctly. Document this in the deviation note.

---

### GAP-UPG-001-B — Post-confirm re-login behavior on the initiating device — **RESOLVED**

**Decision:** Show success then route to Login (option a). On 204 from `/auth/password-change/confirm`, the device proactively clears its local session, displays a success snackbar/screen ("Password changed. Please sign in with your new password."), and navigates to LoginScreen. The user re-authenticates with the new password to confirm the change took effect.

**Implementation impact:**
- `presentation-dev`: `PasswordChangeConfirmViewModel` on a 204 response calls `sessionManager.clearSession()` and emits a navigation event to LoginScreen with a one-shot snackbar payload.
- `shared-dev`: `clearSession()` MUST also clear `masterKeyVault` and the biometric-wrapped master key in `MasterKeyStore`. Reason: even though the master key bytes are unchanged (re-wrapping uses the same master key under a new password-derived key), the biometric-wrapped blob on disk was wrapped using the OLD master key at biometric enrolment. After password change the user must re-enrol biometric on next login. This invalidates GAP-UPG-001-C's "no re-enrolment needed" reading — see GAP-C update below.
- The proactive clear means the initiating device never sees a 401-from-stale-token; that path remains a defense-in-depth fallback for non-initiating devices that learn of the revocation via SSE `SESSION_REVOKED`.

---

### GAP-UPG-001-C — Biometric: must the user always re-enrol after password change? — **RESOLVED**

**Decision (revised based on GAP-B):** **Yes, biometric re-enrolment IS required after password change** because the proactive session-clear in GAP-B wipes the biometric-wrapped master key from `MasterKeyStore`. This is acceptable: password change is a rare event and re-enrolment is one biometric prompt during the next login. The simpler UX ("you signed out, please sign in with your new password, then re-enable Face ID if you want") matches the user's mental model better than silently retaining biometric across a credential change.

**Implementation impact:**
- `shared-dev`: `MasterKeyStore.clear()` is called as part of `sessionManager.clearSession()` on the password-change-initiating device.
- `presentation-dev`: After re-login with the new password, the standard "Enable biometric unlock?" prompt appears again (same path as first-launch enrolment).
- No special "biometric was disabled because password changed" UI — the user just sees the normal first-time enrolment prompt.

**Biometric policy decision (also resolved):** Opt-in with password fallback. First-launch prompt offers "Enable biometric unlock?". If declined, every cold start requires password re-entry. If enabled, biometric unwraps the master key; "Use password instead" button always available. Disable from Settings.

---

### GAP-UPG-001-D — `onboardingCompleted` field in new LoginResponseDto

**Source:** Password change re-wraps the master key under a new wrapping key. The biometric-wrapped master key stored in `MasterKeyStore` was wrapped under the OLD master key (or rather: the biometric hardware unwraps the master key directly from hardware-backed storage — the master key itself is what's stored encrypted under the hardware key).

**Implication:** After a successful password change, the master key is unchanged (the API doc says "re-wraps the same master key"). Therefore the biometric-wrapped blob in `MasterKeyStore` is still valid. The implementation must NOT clear the biometric-wrapped key on password change, because the underlying master key did not change.

**Ambiguity:** Confirm this interpretation: the `newWrappedMasterKey` sent to the server wraps the same master key bytes under a new password-derived wrapping key. The biometric-wrapped key on disk wraps the same master key bytes under a hardware key. Password change does NOT invalidate the biometric enrolment.

**Resolution required (low urgency):** Verify with the team that biometric re-enrolment is NOT required after password change. If confirmed, add a note in `MasterKeyStore` API docs. If the master key can ever change (future key rotation), this assumption breaks.

---

### GAP-UPG-001-D — `onboardingCompleted` field in new LoginResponseDto

**Source:** The original `TokenResponseDto` included `onboardingCompleted: Boolean` (referenced in AC-001-013, AC-001-059). The new `LoginResponseDto` in `docs/backend-api/01-authentication.md` lists only `{userId, accessToken, refreshToken, wrappedMasterKey, salt, kdf*}` — no `onboardingCompleted` field.

**Impact:** If the server no longer returns `onboardingCompleted`, the AC-001-059 criterion ("server returns `onboardingCompleted=true` but onboarding still shown") is trivially satisfied because the field is absent. The device-local flag is the only gate, which is correct behavior. However, if the server still returns the field and the DTO omits it, the behavior is also correct (it's ignored). Low risk.

**Resolution required (low urgency):** Confirm whether `/auth/login` still returns `onboardingCompleted` in the new API. If yes, ensure it is still ignored. If no, remove the reference from AC-001-059.

---

*End of UPG-001*
