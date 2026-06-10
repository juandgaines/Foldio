# DEV-U1-001 — Remove "Securing your session…" KDF progress label on Login

| Field | Value |
|---|---|
| Feature | Auth-hardening U1 (copy fixes) |
| Severity | Cosmetic / non-blocking |
| Status | Accepted (product owner instruction, 2026-06-10) |
| Affected ACs | UPG-001-021 (KDF-deriving loading label) |

## Deviation
Acceptance criterion **UPG-001-021** specified surfacing a "Securing your session…"
label beneath the Sign In CTA while the Argon2id (KDF) derivation runs, so the
~500ms–2s delay isn't perceived as a freeze. The product owner determined this label
is unnecessary on login and asked for it to be removed.

## Change
- Removed the conditional `Text(auth_kdf_deriving)` render block from `LoginScreen`.
- Removed the now-unused `LoginState.showKdfProgressLabel` field and the
  `LoginViewModel` toggles that set it.
- Removed the `auth_kdf_deriving` string resource.
- Updated `LoginViewModelTest` to assert `isLoading` clears after login (the prior
  test asserted the removed label flag).

## Why current behavior is acceptable
The Sign In button still renders its in-flight loading spinner (`isLoading`), so the
user retains a clear "work in progress" affordance during KDF derivation — only the
redundant text caption is gone. No functional/security behavior changes.
