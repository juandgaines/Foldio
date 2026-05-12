# Code Review: BUG-002 — SSE 401/403 Token Refresh Fix

**Branch:** `fix/sse-401-403-no-token-refresh`
**Fix commit:** `7ad90ff`
**Reviewer:** code-reviewer (Phase 6, Bugfix Track A)
**Date:** 2026-05-12

---

## Status Verdict

**PASS WITH ISSUES**

The root cause is correctly addressed. `TokenRefresher` is the single source of truth for the refresh body; `TokenInterceptor` delegates cleanly; `KtorSyncRepository.shouldRetry` detects `SSEClientException` via type check (not string matching) and extracts status via `response?.status?.value`; the `justRefreshed` circuit breaker bounds worst-case to one refresh attempt per stream interruption; all three required regression tests exist and would have failed against pre-fix `d670f32`. Rules 9, 10, and 11 are satisfied.

Two issues need attention before merge — one Warning and one Note. Neither is a Critical.

---

## Critical Issues (MUST FIX before merge)

None.

The `AuthCircuitBreaker` key question from the review checklist is **resolved — not a critical issue.** The attribute is imported from `io.ktor.client.plugins.auth.AuthCircuitBreaker`, which is the real exported symbol from `ktor-client-auth-jvm-3.4.2` (the project's resolved version). The code compiles against this library without any local definition, and the KDoc comment at `AuthApiService.kt:196-201` correctly explains that `AuthCircuitBreaker` is what `markAsRefreshTokenRequest()` sets internally — the attribute key is public API. The path-based guard in `TokenInterceptor`'s `refreshTokens { }` lambda is preserved as belt-and-suspenders (line 87-89 of `TokenInterceptor.kt`). The approach is correct.

---

## Warnings (SHOULD FIX, non-blocking)

### WARN-001 — Stale KDoc comment in `KtorSyncRepository` class header misrepresents post-fix behavior

**File:** `composeApp/src/commonMain/kotlin/com/plcoding/foldio/sync/data/KtorSyncRepository.kt:76-78`

**Text (as written):**
> Token refresh is driven by the shared Ktor Auth plugin (`HttpClientFactory.installTokenInterceptor`) which loads the latest token before each attempt — no separate refresh call here (AC-006-017).

This was the pre-fix assumption that the triage document (BUG-002) explicitly called out as incorrect. The fix adds a separate refresh call via `TokenRefresher`. The class-level KDoc now contradicts the implementation. Anyone reading the class header to understand the reconnect model will be misled — they will believe the Auth plugin handles SSE token refresh, which is precisely the root cause of BUG-002.

**Fix:** Update the `### Reconnect & backoff` section to accurately describe the fix:

```
### Reconnect & backoff (AC-006-015..017)
Exponential: 1s → 2s → 4s → 8s → 16s → 30s cap, implemented inside `retryWhen`.
Successfully receiving any event resets the counter. SSE 401 and 403 responses bypass
Ktor's Bearer Auth plugin (the plugin only intercepts REST responses); [shouldRetry]
handles them explicitly by calling [TokenRefresher.tryRefresh] — one attempt per stream
interruption. A second consecutive 401/403 after a successful refresh is treated as
terminal (AC-006-017 via BUG-002 fix).
```

---

## Notes (Informational)

### NOTE-001 — `refreshMutex` in companion object: class-wide shared mutex, correct but notable

**File:** `composeApp/src/commonMain/kotlin/com/plcoding/foldio/auth/data/token/TokenRefresher.kt:140-160`

`refreshMutex` is declared as `private val` inside a `private companion object`. In Kotlin, companion object `private` members are not accessible from subclasses — but because `FakeTokenRefresher` overrides `tryRefresh` entirely (never calls `super.tryRefresh()`), the mutex is never contended in tests. In production, `TokenRefresher` is bound as a Koin `single`, so there will always be exactly one instance and the companion-vs-instance placement is a moot distinction. However, if a future test ever calls `super.tryRefresh()`, both the production instance and the test subclass would compete on the same class-level mutex — which could cause unexpected serialization in parallel test runs. This is a non-issue today but worth an inline comment explaining the companion placement was intentional.

### NOTE-002 — Non-`@Volatile` instance variables written from `retry()` while potentially being read from the flow coroutine

**File:** `composeApp/src/commonMain/kotlin/com/plcoding/foldio/sync/data/KtorSyncRepository.kt:115-125, 170-176`

`justRefreshed` and `attempt` are plain `private var` fields. They are written in two contexts:
1. From `shouldRetry` / `openSseFlow` — always on the single coroutine that drives `events`'s `retryWhen`.
2. From `retry()` — a public function callable from any coroutine / thread (typically `viewModelScope`).

This is a **pre-existing concern** (only `attempt` existed before the fix; `justRefreshed` is new), but the fix adds a second non-volatile var to the same pattern. In practice, `retry()` emitting to `retryTrigger` causes `flatMapLatest` to cancel and restart the inner flow, which acts as a happens-before boundary between `retry()`'s writes and the new flow's reads. This is arguably safe in the current design, but it is not obviously safe — someone reading the code without deep kotlinx.coroutines knowledge will not see why there's no data race. Consider `@Volatile` on both fields or a note explaining the happens-before guarantee.

### NOTE-003 — Legacy 4-arg `installTokenInterceptor` overload adds permanent public API surface

**File:** `composeApp/src/commonMain/kotlin/com/plcoding/foldio/auth/data/token/TokenInterceptor.kt:47-62`

The legacy overload constructs a `TokenRefresher` inline and delegates to the 2-arg overload. It is `internal`, so there is no public API leak. However, `TokenInterceptorTest` now uses this overload exclusively — meaning the test is not exercising the same wiring path that production uses (production calls the 2-arg overload via `CoreModule`). This is acceptable for an existing test that was preserved unchanged (Rule 11), but worth noting: any future test that validates the DI wiring of `TokenRefresher` into `TokenInterceptor` will need to use the 2-arg overload directly.

### NOTE-004 — Test coverage covers 3 of 4 scenarios from triage; Test 2 in plan is now described differently from what landed

**File:** `composeApp/src/commonTest/kotlin/com/plcoding/foldio/sync/data/KtorSyncRepositoryTest.kt`

The triage doc (BUG-002, § Regression test plan) specifies three tests. The implementation delivers three tests plus a fourth (the `FakeTokenRefresher` class KDoc describes four scenarios). Importantly, Test 2 as described in the plan was "SSE 403 second 403 after a success" — the test that landed (`second SSE 403 after refresh returns false clears session and emits TokenInvalid`) covers the back-to-back path correctly (no successful handshake between the two 403s). The separate scenario of "first 403 → successful 200 handshake → `justRefreshed` reset → second 403 → fresh refresh attempt" is the one proven by reading `openSseFlow:205` (`justRefreshed = false` reset on successful handshake). That path is NOT covered by a unit test — it requires a live SSE socket. This is an acceptable gap given the MockEngine SSE limitation called out in the test class KDoc, but worth tracking.

### NOTE-005 — Deviations directory clean (Rule 9 satisfied)

**Files checked:** `docs/deviations/wave-1-auth-deviations.md`, `docs/deviations/DEV-R3-001-delete-no-occ.md`

No new `DEV-NNN` files were added. The `docs/deviations/` diff from `a97cd1c..7ad90ff` is empty. Rule 9 satisfied.

---

## Commendations

**Root cause addressed at the correct layer.** The fix does not paper over the symptom (e.g., no string-matching of "403" in exception messages, no generic retry-with-fresh-token loop). The `SSEClientException` is detected via `as?` type check and status is extracted via `response?.status?.value`. The cause is confirmed as Gap 1 (Bearer plugin doesn't see SSE) + Gap 2 (shouldRetry had no special case) and both are fixed at the correct points.

**DRY preserved — no duplicate refresh body.** The refresh body (mutex, multi-waiter short-circuit, null-refresh-token path, `AuthError → SessionEvent` mapping, `masterKeyStore.clear`, `sessionManager.clearSession`, `sessionEventBus.tryEmit`) lives in exactly one place: `TokenRefresher.tryRefresh`. `TokenInterceptor.refreshTokens { }` is now 8 lines of delegation. `shouldRetry` calls the same delegate. There is no fork of the refresh logic.

**All six `TokenRefresher.tryRefresh` invariants preserved.** Verified against the plan:
- `refreshMutex.withLock` present.
- Multi-waiter short-circuit (`currentAccessToken != failedAccessToken`) present at `TokenRefresher.kt:85-96`.
- Null-refresh-token clearance (`currentRefreshToken.isNullOrBlank()`) present at line 98-102.
- `AuthError → SessionEvent` mapping fully covers `TokenReuse`, `InactivityExpired`, `TokenExpired`, `TokenInvalid`, with `else -> TokenInvalid` fallback at lines 125-131.
- `masterKeyStore.clear()` AND `sessionManager.clearSession()` on Failed at lines 99-100 (null-RT path) and 133-134 (network failure path).
- `sessionEventBus.tryEmit(event)` on Failed at line 134.

**Circuit breaker is the explicit Ktor attribute, not a path guard.** `attributes.put(AuthCircuitBreaker, Unit)` in `AuthApiService.refreshToken` is stronger than path-substring checks — it survives refactors that rename the route. The path guard in `TokenInterceptor` is retained as belt-and-suspenders, correctly called out in the KDoc.

**`justRefreshed` reset placement is correct.** The flag is reset inside `openSseFlow`'s `sse { }` block at line 205 (`justRefreshed = false`) — which executes only when the SSE handshake succeeds (200 OK + server willing to stream). This means:
- Back-to-back 401/403 without a successful handshake between them: `justRefreshed` stays `true`, second 401/403 is terminal. Correct.
- A successful stream followed by a future 401/403 (e.g., token rotated mid-long-lived-stream): `justRefreshed` is `false` again, a fresh refresh attempt is granted. Correct.
- `retry()` also resets `justRefreshed = false` at line 172, so a user-triggered retry starts from a clean state. Correct.

**Regression tests are sound and would fail pre-fix.** All three tests construct `SSEClientException` via a real `MockEngine` round-trip (not a mock constructor call), so `response.status.value` returns the real HTTP status code. Against pre-fix `shouldRetry` (which increments `attempt` and returns `true` for every non-cancellation throwable):
- Test 1: `assertEquals(1, refresher.tryRefreshCallCount)` would fail (count is 0).
- Test 2: `assertFalse(shouldRetry)` would fail (pre-fix returns `true`).
- Test 3: `assertFalse(secondRetry)` would fail (pre-fix returns `true` again).

**Rule 11 satisfied — existing tests untouched.** `TokenInterceptorTest` compiles against the legacy 4-arg `installTokenInterceptor` overload without any modification. The overload is a thin adapter that constructs a `TokenRefresher` and delegates to the 2-arg overload — it is not a duplicate refresh body.

**No mockk/mockito.** Fakes are concrete Kotlin classes. `FakeTokenRefresher` is a subclass override (not an interface mock), which is valid in KMP commonTest. `FakeSessionManager` and `NeverCalledSessionManager` are hand-rolled. All KMP-compatible.

**No new `DEV-NNN`.** Rule 9 satisfied.

---

## Checklist Results

| Item | Result |
|---|---|
| Root cause vs symptom — `SSEClientException as?` type check + `response?.status?.value` | PASS |
| Circuit breaker — `attributes.put(AuthCircuitBreaker, Unit)` on refresh call | PASS |
| `AuthCircuitBreaker` is genuine Ktor public attribute key | PASS (resolves from `io.ktor.client.plugins.auth`, code compiles) |
| `refreshMutex.withLock` present | PASS |
| Multi-waiter short-circuit present | PASS |
| Null-refresh-token clearance present | PASS |
| `AuthError → SessionEvent` mapping complete | PASS |
| `masterKeyStore.clear()` + `sessionManager.clearSession()` on Failed | PASS |
| `sessionEventBus.tryEmit(event)` on Failed | PASS |
| `TokenInterceptor.refreshTokens { }` is thin delegation (< 10 lines) | PASS |
| `/auth/` path guard preserved in `TokenInterceptor` | PASS |
| `justRefreshed` flag correctly bounds worst case to one refresh per interruption | PASS |
| `justRefreshed` reset on successful SSE handshake in `openSseFlow` | PASS |
| `justRefreshed` reset in `retry()` | PASS |
| `attempt = 0` reset on Refreshed/AlreadyRotated | PASS |
| Terminal path: `sessionManager.clearSession()` + `sessionEventBus.tryEmit(TokenInvalid)` + return false | PASS |
| Failed path: `shouldRetry` returns false without double-clearing session | PASS |
| Architecture — `TokenRefresher` in `auth/data/token/` (correct layer) | PASS |
| Architecture — `KtorSyncRepository` depends on `TokenRefresher` via constructor injection | PASS |
| DI — `TokenRefresher` bound as singleton in `CoreModule` | PASS |
| DI — `installTokenInterceptor` receives `TokenRefresher` from Koin | PASS |
| DI — `KtorSyncRepository` receives `TokenRefresher` and `SessionEventBus` from Koin | PASS |
| `Result<D, E>` custom type used (not `kotlin.Result`) | PASS |
| No `runBlocking` in production code | PASS |
| No hardcoded `Dispatchers.*` in new code | PASS |
| Rule 9 — no new `DEV-NNN` | PASS |
| Rule 10 — regression test in same commit | PASS |
| Rule 11 — existing tests unmodified | PASS |
| Stale class-level KDoc in `KtorSyncRepository` (lines 76-78) | WARN-001 |
