# Wave 1 — Auth Spec Deviations

Known gaps between Wave 1's auth implementation and `docs/acceptance-criteria/AC-001-auth-sessions.md`, along with the reasoning for deferring a full fix. Tracked here so Wave 2+ can pick them up.

---

## DEV-003 — `FoldioTextField` height ~8dp above Figma spec

**Affected deltas:** LOGIN-FIELD-1 (partial)
**Raised by:** designer-phase6 re-audit (2026-04-10)
**Severity:** Low (visual)

Material3's `TextField` composable enforces a ~56dp minimum content height via its internal content padding. Figma specifies 48dp. The rewritten `FoldioTextField` matches every other aspect (filled dark-charcoal background, 1dp border in 3 states, 12dp corner radius, external uppercase label, below-field error helper with 13dp icon). Only the outer height drifts.

**Proper fix:** replace the Material3 `TextField` base with `BasicTextField` + a custom `decorationBox` so we fully control the padding. The Compose Multiplatform 1.10.3 `BasicTextField(value, onValueChange, ...)` overload has a minor KMP quirk around the `TextFieldState` vs `value/onValueChange` API that blocked the original pass. Revisit when the rewrite is scoped as a separate DS task.

---

## DEV-004 — Forgot Password horizontal padding (24dp vs Figma 48dp)

**Affected deltas:** FP-WIDTH-1
**Raised by:** designer pixel delta (original), designer-phase6 re-audit confirms still deferred
**Severity:** Low (design-intent deviation in Figma)

Figma's Forgot Password screen uses 48dp horizontal padding (form width 294dp), narrower than Login's 24dp (form width 342dp). Current implementation retains 24dp to align with Login for consistency. The original delta flagged this as a product decision — the narrower padding in Figma may be an intentional design choice or a design artifact. Flagged for product review.

---

## DEV-005 — Offline indicator not using `FoldioInlineErrorBanner`

**Affected deltas:** LOGIN-OFFLINE-1 (nice-to-have)
**Raised by:** designer pixel delta (original), re-audit confirms unfixed
**Severity:** Nice-to-have (not a spec requirement)

The offline state on Login/Register/ForgotPassword currently renders a bare red `Text` above the CTA. A cleaner pass would promote this to the new `FoldioInlineErrorBanner` component for visual consistency with credential errors. Not a blocker — the current state is functional and communicates the constraint.

---

## DEV-006 — `passwordRules` derived at `RegisterState` / `ResetPasswordState` field default

**Affected code:** `RegisterState.kt:28`, `ResetPasswordState.kt` (equivalent line)
**Raised by:** code-reviewer-phase6 (WARN-001)
**Severity:** Soft warning (stylistic)

`passwordRules: List<PasswordRuleResult> = AuthValidator.evaluatePasswordRules("")` calls a domain function as the default value of a data class field. It's harmless in practice (`evaluatePasswordRules` is a pure function, no side effects, just allocates a 5-element list), but it's an unusual pattern — most data classes use `emptyList()` or a compile-time constant as the default and compute derived state in the ViewModel.

**Keep or refactor?** Keep for now. The alternative (explicit initialization in the ViewModel's `init` block) adds two lines without materially improving the code. Flag as tech debt to revisit if data-class defaults ever become a lint rule.

---

## DEV-007 — `FoldioPasswordRulesChecklist` imports auth domain types

**Affected code:** `core/designsystem/components/FoldioPasswordRulesChecklist.kt`
**Raised by:** code-reviewer-phase6 (NOTE-001)
**Severity:** Soft warning (layering)

The new DS component imports `PasswordRule` and `PasswordRuleResult` from `auth.domain`. This is a layer-direction violation in principle: design system should not depend on feature domain. In practice it's acceptable because (a) auth is the only consumer of this component today, (b) password rules are a generic "list of labeled boolean results" concept that will probably be factored into a shared `RuleResult<Label>` type in DS when a second consumer appears.

**Keep or refactor?** Keep. If a second feature ever needs a rules-checklist pattern (e.g., a file-share permissions grid), promote `PasswordRuleResult` → `DsRuleResult<Label>` into `core/designsystem/model/` and have auth map its domain type at the call site.

---

## DEV-001 — Server `VALIDATION_ERROR` details not parsed

**Affected ACs:** AC-001-010, AC-001-039
**Raised by:** Wave 1 acceptance verification (FAIL 4)
**Severity:** Low (in practice)

### What the spec requires

`VALIDATION_ERROR` responses from the server include a `details` object mapping field names to per-field error messages. The client should surface each field's error inline on the matching form input.

### What we do today

`responseToResult()` in `core/data/network/HttpClientExt.kt` maps HTTP 400 to a single `DataError.Remote.BAD_REQUEST` enum with no payload. The server's `details` body is never deserialized. `RegisterViewModel` surfaces BAD_REQUEST as a generic snackbar; `ResetPasswordViewModel` flips `isInvalidToken = true` on BAD_REQUEST.

### Why the practical impact is small

- **Register / Login / ForgotPassword:** Client-side `AuthValidator` enforces the exact same password rules as the API spec (min 9 chars + upper/lower/digit/special) and an email regex before making the HTTP call. Any field that would trigger a server `VALIDATION_ERROR` is already caught client-side — the server's 400 should only fire if client and server rule sets drift.
- **ResetPassword:** Same pre-validation applies. A 400 on this endpoint after successful client validation is overwhelmingly likely to mean `INVALID_RESET_TOKEN`, not a password rule violation. The current "Link expired, request new one" message is the safest fallback.

### Proper fix (deferred)

1. Introduce an `ApiErrorDto(code, message, details)` and parse it in `responseToResult()` for 4xx responses.
2. Either: (a) change `DataError.Remote` from enum to sealed class so it can carry the parsed code + details, or (b) add a parallel `ApiError` type returned alongside `DataError` on specific endpoints that care.
3. Rework `RegisterViewModel` / `ResetPasswordViewModel` to branch on the error code (`VALIDATION_ERROR` vs `INVALID_RESET_TOKEN` vs `AUTH_CONFLICT`) instead of just the HTTP status.

Blast radius of the sealed-class change is the entire data layer, so it's being held for Wave 2 where we can plan a migration properly.

---

## DEV-002 — `TOKEN_REUSE_DETECTED` not distinguished from generic 401

**Affected ACs:** AC-001-030, AC-001-049
**Raised by:** Wave 1 acceptance verification (FAIL 5)
**Severity:** Medium (security UX, not security)

### What the spec requires

When `/auth/refresh` returns a 401 with body code `TOKEN_REUSE_DETECTED` (meaning the same refresh token was replayed — the server has revoked **all** sessions for the user as a security measure), the client should show a security-specific warning ("Your session was terminated due to suspicious activity") in addition to routing to login.

### What we do today

`TokenInterceptor.refreshTokens { }` in `auth/data/token/TokenInterceptor.kt` treats any non-success refresh response identically: it calls `sessionManager.clearSession()` and returns null. The user is routed to login by the root session gate in `App.kt`, but sees no security-specific messaging.

### Why security behavior is already correct

- All tokens are cleared from `SecureTokenStorage` (encrypted disk) — no residual credential material.
- User is immediately forced back to the login screen.
- The next refresh attempt with the same (already-revoked) token cannot succeed, so there is no retry loop risk.
- Server-side revocation of ALL user sessions already happens regardless of client behavior.

What's missing is **only** the user-facing messaging — the system is safe.

### Proper fix (deferred)

Depends on DEV-001 (parse the error body). Once `ApiErrorDto` exists, `TokenInterceptor` can branch on `code == "TOKEN_REUSE_DETECTED"` and emit a one-shot event through a `SessionEventBus` that the root composable observes and translates into a snackbar. That event bus will also be the hook for the Wave 2 SSE `SESSION_REVOKED` handler (AC-001-022 / GAP-004), so the two can be built together.

---

## Related deferrals (from spec-analyzer GAPs)

- **GAP-004 — AC-001-022 (SESSION_REVOKED SSE event):** Full SSE infrastructure arrives in Wave 2. The hook point already exists in `App.kt` — whenever `SessionManager.clearSession()` is called from any source, the root session gate routes to login. Wave 2 just needs to call `clearSession()` when the SSE client receives `SESSION_REVOKED`.
- **GAP-002 — AC-001-055 (Offline logout behavior):** Product decision required (optimistic local clear vs. conservative wait-for-server). Current implementation always clears locally even if the server logout call fails (`AuthRepositoryImpl.logout()`), which matches the "user intent wins" interpretation and is the safer default.
- **GAP-003 — DUR-002 (Crash-safety of token write):** Engineering decision on atomicity requirement not yet made.
