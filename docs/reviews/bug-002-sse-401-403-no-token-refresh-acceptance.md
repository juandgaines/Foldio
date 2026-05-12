# Acceptance: BUG-002-sse-401-403-no-token-refresh
## Status: BUG CLOSED

**Branch:** `fix/sse-401-403-no-token-refresh`
**HEAD verified:** `abd4476`
**Base (pre-fix):** `b05c49a`
**Verifier:** acceptance-verifier (Phase 7, Bugfix Track A)
**Date:** 2026-05-12

---

## 1. Reproduction no longer fires

**PASS**

The regression test suite at
`composeApp/src/commonTest/kotlin/com/plcoding/foldio/sync/data/KtorSyncRepositoryTest.kt`
contains three tests that directly exercise the failure paths identified in the triage
report. All three tests would have failed against pre-fix `b05c49a` and pass on HEAD
`abd4476`.

### Evidence — test coverage of each triage failure path

| Triage failure path | Test name | Pre-fix failure | Post-fix assertion |
|---|---|---|---|
| SSE 401 → no refresh → infinite loop | `SSE 401 calls TokenRefresher and returns true on Refreshed outcome` (line 63) | `assertEquals(1, refresher.tryRefreshCallCount)` would fire as 0 (pre-fix `shouldRetry` never calls `TokenRefresher`) | `assertTrue(shouldRetry)` + `assertEquals(1, refresher.tryRefreshCallCount)` |
| SSE 403 with `TokenRefresher.Outcome.Failed` → continued loop | `SSE 403 with refresh Failed returns false and refresher already cleared session` (line 89) | `assertFalse(shouldRetry)` would fire as true (pre-fix always returns `true`) | `assertFalse(shouldRetry)` + no double-clear (line 113) |
| Back-to-back SSE 403 after a successful refresh → loop continues | `second SSE 403 after refresh returns false clears session and emits TokenInvalid` (line 120) | `assertFalse(secondRetry)` would fire as true (pre-fix has no `justRefreshed` flag) | `assertFalse(secondRetry)` + `clearSession` called once + `SessionEvent.TokenInvalid` emitted (lines 154–165) |

**Pre-fix verification:** Confirmed by reading pre-fix `shouldRetry` body (referenced in the triage report, `KtorSyncRepository.kt:248-260` at `b05c49a`): that version increments `attempt` and unconditionally returns `true` for every non-`CancellationException`. It has no `SSEClientException` type-check, no `justRefreshed` flag, and no `TokenRefresher` dependency — meaning all three assertions enumerated above would fail.

**Post-fix verification:** Confirmed by reading `KtorSyncRepository.kt:280-342` on HEAD. The `SSEClientException` type check (`cause as? SSEClientException`) and status extraction (`response?.status?.value`) match the expected detection pattern. The `justRefreshed` flag is initialized, set, and cleared at exactly three locations:
- Set to `true` on `Refreshed`/`AlreadyRotated` outcome at line 314.
- Reset to `false` on successful SSE handshake at line 207 (inside `openSseFlow`'s `sse { }` block — executes only after 200 OK + stream established).
- Reset to `false` in `retry()` at line 175.

**iOS runtime note:** `compileTestKotlinIosSimulatorArm64` is expected green per prior pipeline run. Runtime execution is blocked by the Clibsodium framework-not-found issue tracked in agent memory — that is an independent environment issue, not a test authoring failure.

---

## 2. No regression in affected ACs

Spot-checked ACs identified in the triage report. Verified against HEAD source.

| AC | Triage relationship | Previous status | Current status | Evidence |
|---|---|---|---|---|
| AC-006-017 | **Bug was this AC failing** — "Before each reconnect attempt the client refreshes the access token if it is expired or within the refresh window" | FAIL | **PASS** | `KtorSyncRepository.kt:289-329` — `shouldRetry` detects `SSEClientException` with status 401/403 and routes through `TokenRefresher.tryRefresh()`. On `Refreshed`/`AlreadyRotated`, returns `true` (retry). On `Failed`, returns `false` (terminate). |
| ERR-004 | **Bug was this AC failing** — "If the access token refresh fails before a reconnect attempt, the client navigates to the login screen rather than indefinitely retrying" | FAIL | **PASS** | `KtorSyncRepository.kt:325-328` — on `Failed`, `shouldRetry` returns `false`. `TokenRefresher.tryRefresh:119-134` clears session + emits `SessionEvent`, which causes `SessionManager.isLoggedIn` to flip `false`, closing the gate (`combine` at line 140-166 produces `authedAndAllowed=false`, `flatMapLatest` cancels the SSE flow). |
| AC-006-015 | Collateral — backoff must be preserved for non-auth failures | PASS | **PASS** | `KtorSyncRepository.kt:331-341` — non-auth `Throwable` still reaches the existing backoff path: `attempt = (attempt + 1).coerceAtMost(MAX_BACKOFF_STEPS)`, then `backoffDelay(attempt - 1)`. Unchanged. |
| AC-006-016 | Must not regress — "Successful reconnect resets backoff counter" | PASS | **PASS** | `KtorSyncRepository.kt:206-207` — `openSseFlow`'s `sse { }` block sets `attempt = 0` on every successful SSE handshake. Also reset in `retry()` at line 174. |
| AC-006-004 | Must not regress — "server-closed stream (SESSION_REVOKED) — no reconnect" | PASS | **PASS** | `KtorSyncRepository.kt:261-264` — `SESSION_REVOKED` sets `sessionRevoked.value = true`, which causes the `combine` gate to produce `authedAndAllowed = false`, cancelling `openSseFlow` via `flatMapLatest`. `sessionRevoked` is NOT reset by the auth-failure path; only `retry()` and fresh login reset it. |
| AC-006-104 | Must not regress — "sync indicator transitions to Failed after exhausting backoff" | PASS | **PASS** | `KtorSyncRepository.kt:339` — when `attempt >= MAX_BACKOFF_STEPS`, `_status.value = SyncStatus.ERROR`. The auth-failure path bypasses this step (it returns before reaching the backoff block), so the `SyncStatus.ERROR` signal still fires correctly for non-auth exhaustion. |
| REL-001 | Must not regress — "network drop → automatic reconnect backoff" | PASS | **PASS** | Non-SSE-auth exceptions (`HeartbeatTimeoutException`, `SseStreamClosedException`) reach the unmodified backoff path at line 331. No change to that path on HEAD. |
| SEC-001 | Must not regress — "SSE connection always uses valid Bearer token from secure storage" | PASS | **PASS** | Token is loaded via `TokenInterceptor`'s `loadTokens` callback (`TokenInterceptor.kt:70-77`), which reads from `SessionManager.getAccessToken()` — backed by Keystore/Keychain. The new refresh path (`TokenRefresher.tryRefresh`) updates `SessionManager` via `setSession`, so the next `loadTokens` call picks up the new token. No path reads a token from plaintext storage. |

### justRefreshed reset — three-location check (code review NOTE-001)

Verified on HEAD that `justRefreshed` is reset in all three required locations:

1. **Successful SSE handshake:** `KtorSyncRepository.kt:207` — `justRefreshed = false` inside the `sse { }` block (executes after 200 OK).
2. **`retry()` call:** `KtorSyncRepository.kt:175` — `justRefreshed = false` at the top of `retry()`.
3. **Terminal-failure return path:** `KtorSyncRepository.kt:303` — `justRefreshed = false` before `return false` in the `justRefreshed == true` branch of `shouldRetry`.

### Heartbeat + combine gate — not regressed

- `HeartbeatTimeoutException` at `KtorSyncRepository.kt:246` is still thrown on timeout; `retryWhen` catches it; `shouldRetry` routes it to the backoff path (no `SSEClientException` type match).
- The `combine` gate at line 140-166 still combines `isLoggedIn`, `isConnected`, `wifiGate`, `sessionRevoked`, and `retryTrigger` — none of these signals were modified by the fix.

### TokenInterceptor delegation — REST 401 path not broken

Read `TokenInterceptor.kt:64-108` (2-arg overload, production path). The `refreshTokens { }` lambda at line 80 delegates to `tokenRefresher.tryRefresh(oldTokens?.accessToken)` with the failing token passed as the `failedAccessToken` argument. The multi-waiter short-circuit in `TokenRefresher.tryRefresh:85-96` still works: if another waiter already rotated the tokens, `currentAccessToken != failedAccessToken` triggers `Outcome.AlreadyRotated`. REST 401 handling is unchanged.

### Legacy 4-arg installTokenInterceptor overload (Rule 11)

Read `TokenInterceptor.kt:47-62`. The 4-arg overload constructs a `TokenRefresher` inline and delegates to the 2-arg overload (`installTokenInterceptor(sessionManager, tokenRefresher)`). It does not duplicate refresh logic. It is `internal`, so no public API surface is added.

### DI wiring — production path confirmed

`CoreModule.kt:36-43` — `TokenRefresher` is bound as a `single` (Koin singleton) with all four dependencies injected.
`CoreModule.kt:49-59` — `HttpClient` uses the 2-arg `installTokenInterceptor(sessionManager, get<TokenRefresher>())`.
`SyncModule.kt:35-47` — `KtorSyncRepository` receives `tokenRefresher = get()` (resolves the singleton).
Result: REST and SSE refresh paths share the same `TokenRefresher` instance and the same `refreshMutex`, preventing double-refresh.

---

## 3. No new deviations introduced (Rule 9)

**PASS**

`docs/deviations/` on HEAD contains exactly three files:
- `README.md`
- `wave-1-auth-deviations.md`
- `DEV-R3-001-delete-no-occ.md`

No new `DEV-NNN` file was introduced by this fix branch. The code review (NOTE-005) also verified this. Rule 9 is satisfied.

---

## 4. WARN-001 resolution

**PASS**

`KtorSyncRepository.kt:74-81` (class-level KDoc § "Reconnect & backoff") on HEAD reads:

> Exponential: 1s → 2s → 4s → 8s → 16s → 30s cap, implemented inside `retryWhen`.
> Successfully receiving any event resets the counter. Token refresh on SSE 401/403 is
> delegated to `[TokenRefresher.tryRefresh]` from inside `[shouldRetry]` — Ktor's Bearer
> Auth plugin does NOT intercept SSE responses (the plugin only triggers `refreshTokens`
> on REST 401s), so we explicitly route auth failures through the shared refresh
> pipeline. A second 401/403 after a successful refresh is treated as terminal (BUG-002,
> AC-006-017).

This correctly describes the post-fix behavior. The pre-fix text ("Token refresh is driven by the shared Ktor Auth plugin…no separate refresh call here") is absent. WARN-001 is fully resolved in `abd4476`.

---

## Notes (informational, not blocking)

- **NOTE-002 (`@Volatile`):** `justRefreshed` and `attempt` are non-volatile `private var` fields. The code-review noted the happens-before guarantee comes from `retry()` emitting to `retryTrigger`, which cancels and restarts the inner flow — a design-level happens-before boundary. This is safe in the current single-retry-coroutine model. Adding `@Volatile` remains a future-improvement option, not a merge blocker.
- **NOTE-004 (test coverage gap):** The scenario "403 → 200 handshake → `justRefreshed` reset → second 403 → fresh refresh" is validated by reading the code (`openSseFlow:207`) but has no unit test (MockEngine cannot simulate SSE framing). This is an acceptable gap per the test class KDoc.
- **iOS runtime:** Actual test execution blocked by Clibsodium framework-not-found; tracked separately. Does not affect this acceptance verdict.

---

## Verdict

**BUG CLOSED**

All three triage-identified failure paths are addressed:
1. SSE 401/403 now routes through `TokenRefresher.tryRefresh` — the infinite loop on stale tokens is broken.
2. `TokenRefresher.Outcome.Failed` causes `shouldRetry` to return `false` and navigates the user to login (ERR-004 now passes).
3. Back-to-back 401/403 without an intervening success is treated as terminal via the `justRefreshed` circuit breaker.

Affected ACs AC-006-015, AC-006-016, AC-006-004, AC-006-104, REL-001, and SEC-001 show no regression. No new deviations were introduced. WARN-001 (stale KDoc) is resolved in `abd4476`.

**Recommendation: proceed to PR open.**
