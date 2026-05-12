---
id: BUG-002
slug: sse-401-403-no-token-refresh
severity: P1
classification: SPEC_VIOLATION
resolves:
related_deviations:
reported_by: user (Logcat — branch fix/sse-401-403-no-token-refresh, base commit d670f32)
reported_at: 2026-05-12
---

# BUG-002: SSE reconnect loops forever with stale 403 — token never refreshed

## Reproduction

1. Install a debug build from `feature/r3-sse-streaming-restore` at commit `d670f32` (or the
   `fix/sse-401-403-no-token-refresh` branch branched from it).
2. Log in. Verify the SSE connection establishes (Logcat shows
   `RESPONSE: 200 GET /api/v1/sync/events`).
3. Force-expire or revoke the access token server-side (either wait for the access-token TTL to
   elapse, or call `POST /auth/logout` on a second device to trigger `SESSION_REVOKED`, then
   reinstate the account so the refresh token is still valid — this isolates the access-token-only
   expiry path).
4. Observe Logcat:
   - **Observed:** `RESPONSE: 403 GET https://foldio.pl-coding.com/api/v1/sync/events` repeats
     indefinitely with exponential backoff (1 s → 2 s → 4 s → 8 s → 16 s → 30 s, capped) without
     ever calling `POST /auth/refresh`. The file browser remains usable via REST but real-time sync
     is dead. The sync indicator stays in `CONNECTING` / `ERROR`. App restart recovers sync.
   - **Expected (per spec):** On the first 401 or 403 response from `/sync/events`, the client
     refreshes the access token via `POST /auth/refresh`, then retries the SSE connection with the
     new token. Real-time sync resumes. If the refresh itself fails, the client clears the session
     and routes the user to login.

## Environment

- Platform: Android (reproduced from Logcat; iOS code path is identical — same `commonMain`
  `KtorSyncRepository`)
- Build: `d670f32` (base of `fix/sse-401-403-no-token-refresh`)
- State: logged-in, access token expired or server-side revoked
- User segment: all authenticated users whose access token expires while the app is open and the
  SSE stream is active or reconnecting

## Root-cause hypothesis

Two code-level gaps combine to produce the infinite loop:

**Gap 1 — Ktor's Bearer Auth plugin never sees the SSE 403.**
`HttpClientFactory.kt:108` calls `extraConfig()` which wires `installTokenInterceptor` (in
`TokenInterceptor.kt:60-156`). The `refreshTokens { }` callback registered at line 78 is invoked
by Ktor's Auth plugin **only** for plain HTTP request/response exchanges where the plugin can
intercept a 401 in the response pipeline. The SSE plugin (`install(SSE)` at
`HttpClientFactory.kt:79`) opens a streaming transport via `HttpClient.sse { }`. Ktor's SSE
implementation checks the HTTP status immediately at `SSE.kt:201` (via `checkResponse`) and throws
`SSEClientException` without passing the response through the Auth plugin's response interceptors.
The Bearer Auth plugin's `refreshTokens { }` callback is therefore never invoked for `/sync/events`
responses, regardless of the status code.

**Gap 2 — `KtorSyncRepository.shouldRetry` treats every exception identically.**
`KtorSyncRepository.kt:248-260`:

```
private suspend fun shouldRetry(cause: Throwable): Boolean {
    if (cause is CancellationException) return false
    attempt = (attempt + 1).coerceAtMost(MAX_BACKOFF_STEPS)
    val backoff = backoffDelay(attempt - 1)
    logger.warn(TAG, "SSE failure (attempt=$attempt, retry in $backoff)", cause)
    _status.value = if (attempt >= MAX_BACKOFF_STEPS) SyncStatus.ERROR else SyncStatus.CONNECTING
    delay(backoff)
    return true
}
```

Every `Throwable` that is not a `CancellationException` simply increments `attempt`, sleeps the
backoff delay, and returns `true` (retry). When `SSEClientException` carrying a 401 or 403 falls
into this path, the method sleeps and returns `true`. On the next retry, `openSseFlow` calls
`httpClient.sse { }`. The SSE `request { }` block at `KtorSyncRepository.kt:167-179` does not
manually attach an `Authorization` header — it relies on the Bearer Auth plugin's `loadTokens`
callback. `loadTokens` at `TokenInterceptor.kt:68-76` returns whatever is currently in
`SessionManager` — the same stale, expired token. The 403 repeats. The loop is infinite.

The docstring on `KtorSyncRepository` at line 74 even acknowledges this design assumption:
> "Token refresh is driven by the shared Ktor Auth plugin (`HttpClientFactory.installTokenInterceptor`)
> which loads the latest token before each attempt — no separate refresh call here (AC-006-017)."

That assumption is wrong for the SSE code path. The Auth plugin does not cover streaming
responses. The comment at AC-006-017 incorrectly records the assumption as implemented behavior.

## Classification: SPEC_VIOLATION

- **Spec source:** `docs/backend-api/05-sse-events.md` § Client implementation guide, item 6
- **Current implementation:** `KtorSyncRepository.kt:248-260` — `shouldRetry` retries every
  exception with exponential backoff; no token refresh is triggered for 401 or 403 responses from
  the SSE endpoint. `TokenInterceptor.kt:78-145` — `refreshTokens { }` never fires for SSE
  responses.
- **Why this is a SPEC_VIOLATION:** The backend API spec (`05-sse-events.md` § Connecting) states:
  "The access token is checked at connect time only; you do not need to refresh on the SSE socket
  itself, but you must refresh on the HTTP API." Item 6 of the Client implementation guide states:
  "Refresh tokens on the HTTP API before access expires; the SSE socket isn't re-authenticated
  mid-stream." The spec unambiguously places the responsibility for token refresh on the client's
  reconnect path. The current implementation has never fulfilled this requirement — the Auth plugin
  gap has always existed in the Wave 3 implementation. This is a latent bug, not a regression
  (there is no prior commit where SSE refresh worked correctly). Classification: SPEC_VIOLATION.
  The spec text that most directly maps to a failing AC is AC-006-017 (see Affected ACs below).

## Related deviations

- **DEV-003** — `FoldioTextField` height drift (visual, unrelated).
- **DEV-005** — Offline indicator component mismatch (unrelated).
- **DEV-006** — `passwordRules` default value in `RegisterState` (unrelated).
- **DEV-007** — `FoldioPasswordRulesChecklist` auth domain import (unrelated).

None of the existing DEV-NNN entries in `docs/deviations/wave-1-auth-deviations.md` cover this
scenario. The auth deviations pertain to UI fidelity (DEV-003, DEV-005) and code style (DEV-006,
DEV-007). The SSE token-refresh gap is a functional behavior deficit in the sync feature, not an
auth-wave deviation. No DEV-NNN is being closed or promoted by this report. No new DEV-NNN is
created (Rule 9).

## Affected ACs

| AC ID | Spec source | Relationship |
|---|---|---|
| AC-006-017 | `docs/acceptance-criteria/AC-006-multi-device-sync.md` | **Bug is this AC failing today** — "Before each reconnect attempt the client refreshes the access token if it is expired or within the refresh window." This criterion is not met; fix makes it PASS. |
| AC-006-015 | `docs/acceptance-criteria/AC-006-multi-device-sync.md` | Collateral — backoff counter resets incorrectly under auth failure (counter reaches MAX without recovery); fix must preserve the 1s→2s→4s→8s→16s→30s cap for non-auth failures. |
| AC-006-016 | `docs/acceptance-criteria/AC-006-multi-device-sync.md` | Must not regress after fix — "A successful reconnect resets the backoff counter back to the initial 1 s delay." Fix path must reset `attempt` on successful refresh + reconnect. |
| AC-006-004 | `docs/acceptance-criteria/AC-006-multi-device-sync.md` | Must not regress after fix — "When the SSE stream is closed by the server (e.g., after SESSION_REVOKED), the client does not attempt to reconnect." Terminal-auth-failure path (post-refresh 403) must not reconnect. |
| AC-006-104 | `docs/acceptance-criteria/AC-006-multi-device-sync.md` | Must not regress after fix — "When a sync operation fails after exhausting reconnect backoff, the sync indicator transitions to 'Failed'." The fix must still surface SyncStatus.ERROR for non-recoverable failures. |
| ERR-004 | `docs/acceptance-criteria/AC-006-multi-device-sync.md` | **Bug is this AC failing today** — "If the access token refresh fails before a reconnect attempt, the client navigates to the login screen rather than indefinitely retrying with an invalid token." Currently, no refresh is attempted and the loop runs indefinitely. |
| SEC-001 | `docs/acceptance-criteria/AC-006-multi-device-sync.md` | Must not regress — SSE connection must always use a valid `Authorization: Bearer <access_token>` from secure storage. Fix must not introduce any path that reads a token from outside secure storage. |
| REL-001 | `docs/acceptance-criteria/AC-006-multi-device-sync.md` | Must not regress — "When the network drops during an active SSE session, the client transitions to reconnect backoff automatically." Non-auth reconnect path must be preserved unchanged. |

## Proposed fix scope

- **Root-cause layer:** `auth/data` + `sync/data` (cross-feature, both in `commonMain`)
- **Owning agent:** `shared-dev` (solo — no TeamCreate per Rule 1 amendment; all affected code is
  in `commonMain` across `auth`, `sync`, and `core/di` — within `shared-dev` territory)
- **Strategy:** Extract the existing `refreshTokens { }` body in `TokenInterceptor.kt:78-145` into
  a new `TokenRefresher` class (preserving the `refreshMutex` invariant and multi-waiter
  short-circuit), then route SSE 401 and 403 responses through `TokenRefresher.tryRefresh` inside
  `KtorSyncRepository.shouldRetry`; on a second consecutive auth failure after a successful
  refresh, call `sessionManager.clearSession()` and return `false` to terminate the retry loop and
  let the upstream gate close the SSE flow via `isLoggedIn`.
- **Multi-agent needed?** NO — all changes are in `commonMain`; no platform `actual` code, no UI
  changes, no new screens.

## Regression test plan

- **Test file:** `composeApp/src/commonTest/kotlin/com/plcoding/foldio/sync/data/KtorSyncRepositoryTest.kt`
  (new file — no existing tests for this class)

Three test cases are required. Each must fail against pre-fix `d670f32` and pass after the fix:

### Test 1: `shouldRetry on SSE 401 calls TokenRefresher and returns true on success`

- **Setup:** construct a `KtorSyncRepository` with a fake `TokenRefresher` whose `tryRefresh`
  returns `TokenRefresher.Outcome.Refreshed(tokens)`.
- **Action:** call `shouldRetry(SSEClientException(response = fakeResponse(status = 401)))`.
- **Failing condition (pre-fix):** `shouldRetry` returns `true` WITHOUT calling `tryRefresh` (the
  fake `tryRefresh` call-count assertion is 0, not 1). The assertion `verify(tokenRefresher).tryRefresh()` fires.
- **Passing condition (post-fix):** `tryRefresh` is called once, `shouldRetry` returns `true`,
  `attempt` is reset to 0, and `_status` is `SyncStatus.CONNECTING`.

### Test 2: `shouldRetry on SSE 403 after successful refresh returns false (terminal)`

- **Setup:** same fake `TokenRefresher`, but `justRefreshed` is already `true` (simulate: first
  `shouldRetry` call with 403 already completed a refresh cycle).
- **Action:** call `shouldRetry(SSEClientException(response = fakeResponse(status = 403)))`.
- **Failing condition (pre-fix):** `shouldRetry` returns `true` again (no terminal check). The
  assertion `result == false` fires.
- **Passing condition (post-fix):** `shouldRetry` returns `false`; `sessionManager.clearSession()`
  was called once; `sessionEventBus` received `SessionEvent.TokenInvalid`.

### Test 3: `shouldRetry on SSE 403 with refresh failure returns false (gate closes flow)`

- **Setup:** fake `TokenRefresher` whose `tryRefresh` returns `TokenRefresher.Outcome.Failed`.
- **Action:** call `shouldRetry(SSEClientException(response = fakeResponse(status = 403)))`.
- **Failing condition (pre-fix):** `shouldRetry` returns `true` (no refresh attempted at all,
  backoff loop continues). The assertion `result == false` fires.
- **Passing condition (post-fix):** `shouldRetry` returns `false`; session is already cleared
  inside `tryRefresh` (the fake simulates having done so); no additional `clearSession` call is
  made by `shouldRetry` itself.
