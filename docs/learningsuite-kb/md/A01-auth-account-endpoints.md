# A01 — Auth & Account Endpoints

All paths under `/api/v1`. *(Feature context: F01, F10.)*

## Authentication (`/auth`)

| Method | Path | Auth | Purpose |
|---|---|---|---|
| POST | `/auth/params` | No | Fetch salt + KDF params for an email |
| POST | `/auth/register` | No | Create pending account + send verification email (→202) |
| GET | `/auth/verify` | No | Email verification link (→204) |
| POST | `/auth/verify/resend` | No | Resend verification email (always →204) |
| POST | `/auth/login` | No | Exchange auth key for tokens + wrapped master key |
| POST | `/auth/refresh` | No* | Rotate access + refresh tokens |
| POST | `/auth/logout` | Yes | Revoke refresh token + close SSE (→204) |
| POST | `/auth/password-change` | Yes | Phase 1: stage new credential, email confirm (→202) |
| POST | `/auth/password-change/confirm` | No* | Phase 2: promote staged credential (→204) |

\* the token/refresh-token in the body is the credential.

- **POST /auth/params** — req `{ email }`; resp `{ salt, kdfFunction:"argon2id", kdfMemoryKb, kdfIterations, kdfParallelism, outputBytes }`. Unknown emails get a deterministic synthetic salt (no enumeration).
- **POST /auth/register** — req `{ email, authKey, salt, kdfFunction, kdfMemoryKb, kdfIterations, kdfParallelism, wrappedMasterKey }`; resp `{ status:"PENDING_VERIFICATION" }`. Errors: `400 VALIDATION_ERROR`, `400 AUTH_KDF_MISMATCH`, `409 AUTH_EMAIL_CONFLICT`.
- **GET /auth/verify** — query `token`; →204. Error `400 AUTH_VERIFICATION_TOKEN_INVALID`.
- **POST /auth/verify/resend** — req `{ email }`; always →204 (no enumeration).
- **POST /auth/login** — req `{ email, authKey }`; resp `{ userId, accessToken, refreshToken, wrappedMasterKey, salt, kdfFunction, kdfMemoryKb, kdfIterations, kdfParallelism }`. Error `401 AUTH_INVALID_CREDENTIALS` (single generic code for unknown email / unverified / wrong key).
- **POST /auth/refresh** — req `{ refreshToken }`; resp `{ userId, accessToken, refreshToken }` (no master key re-emitted). Errors `401 AUTH_TOKEN_INVALID | AUTH_TOKEN_EXPIRED | AUTH_INACTIVITY_EXPIRED | AUTH_TOKEN_REUSE` (reuse revokes all refresh tokens).
- **POST /auth/logout** — req `{ refreshToken }`; emits `SESSION_REVOKED` to the user's SSE connections.
- **POST /auth/password-change** (phase 1) — req `{ oldAuthKey, newAuthKey, newSalt, newKdfFunction, newKdfMemoryKb, newKdfIterations, newKdfParallelism, newWrappedMasterKey }` (re-wraps the *same* master key); →202, no body. Errors `400 VALIDATION_ERROR`, `400 AUTH_KDF_MISMATCH`, `401 AUTH_INVALID_CREDENTIALS`.
- **POST /auth/password-change/confirm** (phase 2) — req `{ token }`; →204; invalidates all refresh tokens and emits `SESSION_REVOKED`. Error `401 INVALID_PASSWORD_CHANGE_TOKEN` (generic).

There is **no** password-reset / forgot-password endpoint.

## Account (`/account`)

| Method | Path | Auth | Purpose |
|---|---|---|---|
| GET | `/account` | Yes | Get profile → `{ email, createdAt }` |

- **GET /account** — returns the authenticated user's email and account creation date. Account info is read-only.

> **Not called by the client:** `PATCH /account` (email/password update) — password changes go through the two-phase `/auth/password-change` flow, and there is no in-app email change.

## Examples

### POST /auth/params

**Request**
```json
{ "email": "user@example.com" }
```

**Response `200`**
```json
{
  "salt": "base64-16-bytes",
  "kdfFunction": "argon2id",
  "kdfMemoryKb": 65536,
  "kdfIterations": 3,
  "kdfParallelism": 1,
  "outputBytes": 32
}
```

**Error `429`**
```json
{ "code": "RATE_LIMITED", "message": "Rate limit exceeded", "details": { "retryAfterMillis": 30000 } }
```

### POST /auth/register

**Request**
```json
{
  "email": "user@example.com",
  "authKey": "base64-32-bytes",
  "salt": "base64-16-bytes",
  "kdfFunction": "argon2id",
  "kdfMemoryKb": 65536,
  "kdfIterations": 3,
  "kdfParallelism": 1,
  "wrappedMasterKey": "base64-60-bytes"
}
```

**Response `202`**
```json
{ "status": "PENDING_VERIFICATION" }
```

**Error `409`**
```json
{ "code": "AUTH_EMAIL_CONFLICT", "message": "Email already registered", "details": null }
```

### GET /auth/verify

**Request** (query string)
```
GET /api/v1/auth/verify?token=550e8400-e29b-41d4-a716-446655440000
```

**Response `204`** — No Content (empty body)

**Error `400`**
```json
{ "code": "AUTH_VERIFICATION_TOKEN_INVALID", "message": "Verification token is unknown, expired, or already consumed", "details": null }
```

### POST /auth/verify/resend

**Request**
```json
{ "email": "user@example.com" }
```

**Response `204`** — No Content (always, to preserve no-enumeration)

**Error `429`**
```json
{ "code": "RATE_LIMITED", "message": "Rate limit exceeded", "details": { "retryAfterMillis": 30000 } }
```

### POST /auth/login

**Request**
```json
{ "email": "user@example.com", "authKey": "base64-32-bytes" }
```

**Response `200`**
```json
{
  "userId": "uuid",
  "accessToken": "eyJhbGciOi…",
  "refreshToken": "opaque-jwt",
  "wrappedMasterKey": "base64-60-bytes",
  "salt": "base64-16-bytes",
  "kdfFunction": "argon2id",
  "kdfMemoryKb": 65536,
  "kdfIterations": 3,
  "kdfParallelism": 1
}
```

**Error `401`**
```json
{ "code": "AUTH_INVALID_CREDENTIALS", "message": "Invalid credentials", "details": null }
```

### POST /auth/refresh

**Request**
```json
{ "refreshToken": "opaque-jwt" }
```

**Response `200`**
```json
{ "userId": "uuid", "accessToken": "eyJhbGciOi…", "refreshToken": "opaque-jwt" }
```

**Error `401`**
```json
{ "code": "AUTH_TOKEN_REUSE", "message": "Refresh token already consumed; all sessions revoked", "details": null }
```

### POST /auth/logout

**Request**
```json
{ "refreshToken": "opaque-jwt" }
```

**Response `204`** — No Content (emits `SESSION_REVOKED` over SSE and closes emitters)

**Error `401`**
```json
{ "code": "AUTH_INVALID_CREDENTIALS", "message": "Invalid credentials", "details": null }
```

### POST /auth/password-change

**Request**
```json
{
  "oldAuthKey": "base64-32-bytes",
  "newAuthKey": "base64-32-bytes",
  "newSalt": "base64-16-bytes",
  "newKdfFunction": "argon2id",
  "newKdfMemoryKb": 65536,
  "newKdfIterations": 3,
  "newKdfParallelism": 1,
  "newWrappedMasterKey": "base64-60-bytes"
}
```

**Response `202`** — Accepted (no body; confirmation email enqueued)

**Error `401`**
```json
{ "code": "AUTH_INVALID_CREDENTIALS", "message": "oldAuthKey does not match the current credential", "details": null }
```

### POST /auth/password-change/confirm

**Request**
```json
{ "token": "base64-url-token" }
```

**Response `204`** — No Content (promotes staged bundle; invalidates all refresh tokens)

**Error `401`**
```json
{ "code": "INVALID_PASSWORD_CHANGE_TOKEN", "message": "Token is unknown, expired, or already consumed", "details": null }
```

### GET /account

**Response `200`**
```json
{ "email": "user@example.com", "createdAt": "2026-04-12T08:00:00Z" }
```

**Error `401`**
```json
{ "code": "AUTH_INVALID_CREDENTIALS", "message": "Bearer token invalid", "details": null }
```
