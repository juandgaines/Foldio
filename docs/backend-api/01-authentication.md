# Authentication

Foldio uses **zero-knowledge authentication**: the server never sees the user's password. The client runs Argon2id once locally and splits the output with HKDF-SHA-256 into an `authKey`, the only derived key it ever sends, and a master-key-wrapping key that decrypts the user's `wrappedMasterKey` blob; from that point on, all file content is encrypted client-side.

All auth endpoints live under `/api/v1/auth`.

## High-level flows

### Registration

```
client                              server                       email
  │  POST /auth/register             │                              │
  │  { email, authKey, salt, kdf*,   │                              │
  │    wrappedMasterKey }            │                              │
  │─────────────────────────────────▶│ create PENDING user          │
  │                                  │ enqueue verification email ──▶│
  │◀─── 202 PENDING_VERIFICATION ───│                              │
  │                                  │                              │
  │  user clicks link in email                                     │
  │   GET /auth/verify?token=…       │                              │
  │─────────────────────────────────▶│ flip user → VERIFIED         │
  │◀─── 204 No Content ─────────────│                              │
```

The account cannot log in until verified — login attempts return the same generic `401 AUTH_INVALID_CREDENTIALS` regardless of state, to prevent email enumeration.

### Login

```
client                              server
  │  POST /auth/params { email }     │
  │─────────────────────────────────▶│
  │◀── 200 { salt, kdfFunction,     │
  │          kdfMemoryKb, … } ──────│
  │                                  │
  │  client derives seed =           │
  │    argon2id(password, salt, …)   │
  │  authKey = HKDF(seed, auth label)│
  │                                  │
  │  POST /auth/login                │
  │  { email, authKey }              │
  │─────────────────────────────────▶│ verify SHA-256(authKey)
  │◀── 200 { accessToken,           │ matches stored hash
  │          refreshToken,          │
  │          wrappedMasterKey,      │
  │          salt, kdf* } ──────────│
  │                                  │
  │  wrappingKey =                   │
  │    HKDF(seed, wrapping label)    │
  │  client decrypts wrappedMasterKey│
  │  → masterKey                     │
```

The client runs Argon2id once per login: both keys are HKDF-SHA-256 outputs of the same seed under fixed labels, so the server-supplied salt cannot make the sent `authKey` equal the wrapping key ([ADR-037](../decisions/037-single-argon2id-hkdf-key-split.md)). The server stores `SHA-256(authKey)` only. The `wrappedMasterKey` is `AES-256-GCM(masterKey, key=wrappingKey)` — 60 bytes total = 12-byte IV ‖ 32-byte ciphertext ‖ 16-byte GCM tag.

For unknown emails, `/auth/params` returns a deterministic synthetic salt, so an attacker cannot enumerate registered emails by comparing responses.

---

## POST `/auth/params`

Fetch the salt and KDF parameters required to derive `authKey` for a given email.

- **Auth:** None
- **Status:** `200 OK`

**Request:**

```json
{ "email": "user@example.com" }
```

**Response:**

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

**Errors:**

- `429 RATE_LIMITED` — too many requests for `(email, IP)`. See `Retry-After` header.

---

## POST `/auth/register`

Create a pending account and trigger a verification email.

- **Auth:** None
- **Status:** `202 Accepted`

**Request:**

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

| Field | Notes |
|------|------|
| `authKey` | 32-byte HKDF-SHA-256 output of the client's Argon2id run, base64. |
| `salt` | 16-byte client-generated salt, base64. |
| `kdfFunction` | Must be `"argon2id"`. |
| `kdfMemoryKb` | Must be `65536`. |
| `kdfIterations` | Must be `3`. |
| `kdfParallelism` | Must be `1`. |
| `wrappedMasterKey` | 60 bytes (IV ‖ ciphertext ‖ GCM tag), base64. |

**Response:**

```json
{ "status": "PENDING_VERIFICATION" }
```

**Errors:**

- `400 VALIDATION_ERROR` — missing/invalid fields.
- `400 AUTH_KDF_MISMATCH` — submitted KDF parameters don't match the server-issued set.
- `409 AUTH_EMAIL_CONFLICT` — email already registered.
- `429 RATE_LIMITED`.

---

## GET `/auth/verify`

Browser-clickable verification link target.

- **Auth:** None
- **Status:** `204 No Content`

**Query:**

| Param | Notes |
|------|------|
| `token` | UUID token from the verification email. |

**Errors:**

- `400 AUTH_VERIFICATION_TOKEN_INVALID` — token unknown, expired (24h TTL), or already consumed.

---

## POST `/auth/verify/resend`

Request a fresh verification email. Always returns `204` regardless of whether the email is unknown, pending, or already verified — this preserves no-enumeration.

- **Auth:** None
- **Status:** `204 No Content`

**Request:**

```json
{ "email": "user@example.com" }
```

**Errors:** `429 RATE_LIMITED`.

---

## POST `/auth/login`

Exchange `authKey` for tokens and the wrapped master key.

- **Auth:** None
- **Status:** `200 OK`

**Request:**

```json
{
  "email": "user@example.com",
  "authKey": "base64-32-bytes"
}
```

**Response:** [`LoginResponseDto`](00-overview.md#loginresponsedto)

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

**Errors:**

- `401 AUTH_INVALID_CREDENTIALS` — covers **all** failure modes: unknown email, pending account, wrong `authKey`. Indistinguishable by design.
- `429 RATE_LIMITED`.

---

## POST `/auth/refresh`

Rotate refresh + access tokens. The supplied refresh token is revoked.

- **Auth:** None (the refresh token in the body is the credential)
- **Status:** `200 OK`

**Request:**

```json
{ "refreshToken": "opaque-jwt" }
```

**Response:** [`TokenDto`](00-overview.md#tokendto)

```json
{
  "userId": "uuid",
  "accessToken": "eyJhbGciOi…",
  "refreshToken": "opaque-jwt"
}
```

**Errors:**

- `401 AUTH_TOKEN_INVALID` — token shape unparseable, signature mismatch, or no matching record.
- `401 AUTH_TOKEN_EXPIRED` — past `expiresAt`.
- `401 AUTH_INACTIVITY_EXPIRED` — `lastUsedAt` more than 30 days ago.
- `401 AUTH_TOKEN_REUSE` — token was already consumed. **All refresh tokens for the user are revoked** as a security measure.

> The TTL of a session is bounded by both the 7-day token expiry and the 30-day inactivity window, whichever fires first.

---

## POST `/auth/logout`

Revoke the supplied refresh token and close all active SSE emitters for the user.

- **Auth:** Required (Bearer)
- **Status:** `204 No Content`

**Request:**

```json
{ "refreshToken": "opaque-jwt" }
```

**Side effects:**

- Emits `SESSION_REVOKED` to every connected SSE emitter for this user.
- Closes those emitters.

---

## POST `/auth/password-change` (phase 1 of 2)

Stage a new credential bundle. The live credential is **not** changed yet — a confirmation email is enqueued, and the user must hit `/auth/password-change/confirm` with the emailed token.

- **Auth:** Required (Bearer)
- **Status:** `202 Accepted` (no body)

**Request:**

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

The `newWrappedMasterKey` re-wraps the **same** master key under the new password's wrapping key — encrypted content is not re-encrypted, only the wrapper changes.

**Errors:**

- `400 VALIDATION_ERROR` — missing/invalid fields.
- `400 AUTH_KDF_MISMATCH` — KDF parameters not on the canonical server-issued set.
- `401 AUTH_INVALID_CREDENTIALS` — `oldAuthKey` does not match the user's current credential.
- `429 RATE_LIMITED`.

The pending bundle has a 1-hour TTL. Issuing a new request supersedes any prior pending bundle for the user.

---

## POST `/auth/password-change/confirm` (phase 2 of 2)

Confirm the staged bundle using the token delivered by email. **Session-less by design** — only the token is required.

- **Auth:** None
- **Status:** `204 No Content`

**Request:**

```json
{ "token": "base64-url-token" }
```

**On success the server atomically:**

1. Promotes the staged bundle to the live credential.
2. **Invalidates every refresh token** for the user — all sessions log out.

**Errors:**

- `400 VALIDATION_ERROR` — token shape invalid (length 16–128).
- `401 INVALID_PASSWORD_CHANGE_TOKEN` — unknown / expired / already consumed. Single generic 401 to preserve no-enumeration.
- `429 RATE_LIMITED` — limited per source IP (the email isn't known until the token resolves).

---

## Rate-limit configuration

| Bucket | Endpoints | Threshold | Backoff |
|------|-------|-----------|---------|
| `auth` | `/auth/params`, `/auth/register`, `/auth/login`, `/auth/verify/resend`, `/auth/password-change` | 5 failures per `(email, IP)` | 30s → 60s → 120s → 240s → 480s → 900s |
| `confirm-change` | `/auth/password-change/confirm` | 5 failures per source IP | 60s → 120s → 240s → 480s → 960s → 1800s |

Successful calls do not consume the bucket. Both buckets retain state for 24 hours.
