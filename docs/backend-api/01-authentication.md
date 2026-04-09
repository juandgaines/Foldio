# Authentication

All auth endpoints are under `/api/v1/auth`.

## POST `/auth/register`

Create a new account. Returns token pair.

- **Auth:** None
- **Status:** `201 Created`

**Request:**

```json
{
  "email": "user@example.com",
  "password": "MyP@ssw0rd1"
}
```

**Password rules:**
- Minimum 9 characters
- At least one uppercase letter
- At least one lowercase letter
- At least one digit
- At least one special character

**Response:** [TokenDto](00-overview.md#tokendto)

```json
{
  "userId": "uuid",
  "accessToken": "jwt",
  "refreshToken": "opaque",
  "onboardingCompleted": false
}
```

**Errors:**
- `409` — Email already registered (`AUTH_CONFLICT`)
- `400` — Validation failed (`VALIDATION_ERROR`)

---

## POST `/auth/login`

Authenticate with email and password. Returns token pair.

- **Auth:** None
- **Status:** `200 OK`

**Request:**

```json
{
  "email": "user@example.com",
  "password": "MyP@ssw0rd1"
}
```

**Response:** [TokenDto](00-overview.md#tokendto)

**Errors:**
- `401` — Invalid credentials (`INVALID_CREDENTIALS`)

---

## POST `/auth/refresh`

Exchange a valid refresh token for a new access/refresh token pair. The old refresh token is revoked (rotation).

- **Auth:** None
- **Status:** `200 OK`

**Request:**

```json
{
  "refreshToken": "opaque-refresh-token"
}
```

**Response:** [TokenDto](00-overview.md#tokendto)

**Errors:**
- `401` — Refresh token expired, invalid, or already used
- `401` — Token reuse detected (`TOKEN_REUSE_DETECTED`) — all tokens for the user are revoked as a security measure

---

## POST `/auth/logout`

Revoke the provided refresh token and close all SSE connections for the user.

- **Auth:** Required (JWT Bearer)
- **Status:** `204 No Content`

**Request:**

```json
{
  "refreshToken": "opaque-refresh-token"
}
```

**Side effects:**
- Sends `SESSION_REVOKED` SSE event to all connected clients for this user
- Closes all SSE emitters for this user

---

## POST `/auth/password-reset/request`

Request a password reset email. Always returns `204` regardless of whether the email exists (prevents email enumeration).

- **Auth:** None
- **Status:** `204 No Content`

**Request:**

```json
{
  "email": "user@example.com"
}
```

---

## POST `/auth/password-reset/confirm`

Reset password using the token received via email.

- **Auth:** None
- **Status:** `204 No Content`

**Request:**

```json
{
  "token": "reset-token-from-email",
  "newPassword": "NewP@ssw0rd1"
}
```

**Password rules:** Same as registration (min 9 chars, must contain uppercase, lowercase, digit, special character).

**Errors:**
- `400` — Invalid or expired reset token (`INVALID_RESET_TOKEN`)
- `400` — Validation failed (`VALIDATION_ERROR`)
