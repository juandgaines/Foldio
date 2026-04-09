# Account

All account endpoints are under `/api/v1/account` and require authentication.

## GET `/account`

Get the authenticated user's account info.

- **Auth:** Required
- **Status:** `200 OK`

**Response:**

```json
{
  "email": "user@example.com",
  "createdAt": "2024-01-01T00:00:00Z"
}
```

---

## PATCH `/account`

Update email or password. Requires current password for verification.

- **Auth:** Required
- **Status:** `200 OK`

**Request:**

```json
{
  "email": "newemail@example.com",
  "newPassword": "NewP@ssw0rd1",
  "currentPassword": "OldP@ssw0rd1"
}
```

- `email` — Optional. Must be valid email format.
- `newPassword` — Optional. Same rules as registration (min 9 chars, uppercase, lowercase, digit, special char).
- `currentPassword` — Required. Current password for verification.

At least one of `email` or `newPassword` must be provided.

**Response:**

```json
{
  "email": "newemail@example.com",
  "createdAt": "2024-01-01T00:00:00Z"
}
```

**Errors:**
- `403` — Current password is incorrect (`INVALID_CURRENT_PASSWORD`)
- `400` — No fields to update (`NO_FIELDS_TO_UPDATE`)
- `400` — Email already in use (`EMAIL_ALREADY_IN_USE`)
- `400` — Validation failed (`VALIDATION_ERROR`)
