# Account

All account endpoints live under `/api/v1/account` and require authentication.

## GET `/account`

Get the authenticated user's account profile.

- **Auth:** Required (Bearer)
- **Status:** `200 OK`

**Response:**

```json
{
  "email": "user@example.com",
  "createdAt": "2026-04-12T08:00:00Z"
}
```

---

## PATCH `/account` *(legacy — see notes)*

Update the email address and/or password.

- **Auth:** Required (Bearer)
- **Status:** `200 OK`

**Request:**

```json
{
  "email": "newemail@example.com",
  "newPassword": "NewP@ssw0rd1",
  "currentPassword": "OldP@ssw0rd1"
}
```

| Field | Required | Notes |
|------|----------|-------|
| `email` | optional | Must be a valid email. |
| `newPassword` | optional | Min 9 chars, must include uppercase, lowercase, digit, special character. |
| `currentPassword` | required | Used for verification. |

At least one of `email` or `newPassword` must be supplied.

**Response:**

```json
{
  "email": "newemail@example.com",
  "createdAt": "2026-04-12T08:00:00Z"
}
```

**Errors:**

- `400 VALIDATION_ERROR` — invalid email format or weak password.
- `400 ACCOUNT_NO_FIELDS` — neither `email` nor `newPassword` supplied.
- `400 ACCOUNT_UPDATE_FAILED` — new email is already in use by another account.
- `401 AUTH_INVALID_CREDENTIALS` — bearer token invalid.
- `403 ACCOUNT_INVALID_PASSWORD` — `currentPassword` did not verify.

### ⚠️ Legacy endpoint — prefer `/auth/password-change`

This endpoint predates the zero-knowledge auth migration (specs 007/008) and is **not aligned with ZK semantics**:

- The server has no plaintext password to verify against. It still routes the field, but the modern auth path stores `SHA-256(authKey)` only.
- Mutating the password here also requires re-wrapping the master key, which the server cannot do without the user's password.

**For password changes, clients SHOULD use the two-phase ZK flow:** [`POST /auth/password-change`](01-authentication.md#post-authpassword-change-phase-1-of-2) followed by `POST /auth/password-change/confirm`. That flow rotates `authKey`, `salt`, KDF parameters, and `wrappedMasterKey` atomically.

For email-only updates, this endpoint still works as documented. It is kept primarily for backwards compatibility and may be removed in a future spec.
