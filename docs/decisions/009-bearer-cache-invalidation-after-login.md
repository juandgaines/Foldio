# ADR-009: Invalidate Ktor BearerAuth cache after explicit token rotation

**Status:** Accepted
**Date:** 2026-05-13
**Context:** W4.5 — Home dashboard (PR #63 fix-loop-6); root cause of a post-login 403 loop reported during live testing.

## Context

Foldio uses Ktor's `Auth` plugin with a `bearer { loadTokens { ... }; refreshTokens { ... } }` block installed on the shared `HttpClient` (see `composeApp/src/commonMain/kotlin/com/plcoding/foldio/auth/data/token/TokenInterceptor.kt`). Tokens are persisted in encrypted storage via `SessionManager.setSession(authInfo, email)` and surfaced to the plugin via `loadTokens { sessionManager.getAccessToken() / getRefreshToken() }`.

This worked for normal session flows (app startup → load tokens → make requests → 401 → refresh → keep going) but live-tested as a **logout loop** the first time a user logged in after a clean session:

```
13:06:22.356  /auth/login                                 → 200  (new accessToken + refreshToken in body)
13:06:22.488  /sync/events                                → 403
13:06:22.550  /storage/usage                              → 403
13:06:22.554  /files/recents?limit=10                     → 403
13:06:22.596  SyncRepo: SSE auth failure — refreshing token
13:06:23.119  /sync/events  (after refresh)               → 403
13:06:23.121  SyncRepo: SSE auth failure after refresh — terminal
              → sessionManager.clearSession() → user kicked back to login → loop
```

The `/auth/login` POST returned a valid 2-hour-lifetime accessToken. `SessionManager.setSession` correctly persisted it and updated the in-memory `_currentToken` StateFlow. Yet every subsequent REST + SSE request fired with the WRONG Authorization header → 403 → refresh fired with stale state → 403 → session cleared.

## Root cause

**Ktor's `Auth` plugin caches `BearerTokens` for the HttpClient lifetime.** Per the [Ktor docs](https://ktor.io/docs/auth.html#bearer):

> The plugin calls `loadTokens` once when an authenticated request is first made and caches the result. The cached tokens are replaced only when `refreshTokens` returns new tokens in response to a 401 challenge.

`loadTokens` is NOT called on every request. After app startup with no session, `loadTokens` returns `null` and the cache stores `null`. When the user later logs in, `SessionManager.setSession` persists the new tokens but **the cache is never told about them**. The next request fires with the cached null → no Authorization header attached → 403 → `refreshTokens` is invoked → reads the stale state (or the now-just-set fresh state, depending on timing) → also returns 403 (because the refresh flow then races against the same cache invalidation gap, or the refresh token itself isn't yet attachable on this client) → `Outcome.Failed` → `sessionManager.clearSession()` → logout loop.

The diagnostic is non-obvious because `loadTokens` looks like it should run on every request (it's an in-line lambda taking `sessionManager.getAccessToken()`) but in Ktor 3.x it's only invoked once per provider lifetime.

## Decision

When tokens are rotated **outside** the `Auth` plugin's own `refreshTokens` flow — currently only the login path — explicitly invalidate the plugin's cache. The next request will re-invoke `loadTokens` and pick up the freshly-persisted tokens.

Two additions:

1. New extension function in `TokenInterceptor.kt`:

   ```kotlin
   internal fun HttpClient.invalidateBearerCache() {
       authProviders
           .filterIsInstance<BearerAuthProvider>()
           .forEach { it.clearToken() }
   }
   ```

   `authProviders` is null-safe (returns an empty list if the `Auth` plugin isn't installed), so calling `invalidateBearerCache()` on a test client without `Auth` is a safe no-op.

2. `AuthRepositoryImpl.login` calls it immediately after `sessionManager.setSession(authInfo, email)`:

   ```kotlin
   sessionManager.setSession(authInfo, email = email)
   httpClient.invalidateBearerCache()   // ← drop cache so next call re-reads
   kdfParamsCache.put(...)
   return Result.Success(authInfo)
   ```

   `HttpClient` is now a constructor dep on `AuthRepositoryImpl`; wired through Koin in `AuthModule`.

## Options considered

**Option A — Make `loadTokens` re-fire on every request.** Not exposed in Ktor's public API; would require reimplementing the entire `BearerAuthProvider` to bypass its caching. Excessive.

**Option B — Bypass `Auth` plugin for the first post-login request.** Have the login flow manually attach the new `Authorization: Bearer ...` header to a primer GET that pre-populates the cache via the refresh-token path. Brittle, requires the backend to issue a 401 on the primer, fights the framework.

**Option C — `clearToken()` on the provider after explicit rotation.** What Ktor's own documentation recommends for this exact case. Single line at the rotation point. The `refreshTokens` happy path is untouched (Ktor itself caches the `BearerTokens` returned by `refreshTokens`).

Option C wins on simplicity, alignment with the framework, and minimal surface area.

## Consequences

**Positive**

- Login → next request fires with the correct fresh token. No 403 loop, no spurious logout, no race against the cache.
- The fix is local to the login path; the refresh flow is unaffected (Ktor handles refresh-time cache updates itself).
- Pattern is reusable: any future code path that writes new tokens into `SessionManager` outside the `refreshTokens` callback (e.g., a hypothetical OAuth callback handler, a deep-link token import, a developer-only "switch user" tool) just calls `httpClient.invalidateBearerCache()` after the write.

**Negative**

- `AuthRepositoryImpl` now depends on `HttpClient`, which is a transport-layer primitive. This is a slight leak of network concerns into the auth repository. Mitigated by:
  - The extension function lives in `auth/data/token/TokenInterceptor.kt` next to where the plugin is installed, so the abstraction over Ktor stays in the auth/data slice.
  - `TokenRefresher` already has a similar shape (depends on `AuthApiService` for the refresh call) — precedent exists for the auth repo holding network primitives.
- Test factories for `AuthRepositoryImpl` must construct an `HttpClient`. We pass a `MockEngine`-backed client with no `Auth` plugin installed, so `invalidateBearerCache()` is a safe no-op (empty `authProviders` list).

**Neutral**

- Build of the shared `HttpClient` in `CoreModule` is unchanged.
- No effect on SSE: `KtorSyncRepository.openSseFlow` uses the same shared client + same bearer plugin, and the post-login first SSE handshake now correctly attaches the fresh token.
- Pre-existing carry-over: the backend `/auth/params` is still returning HTTP 500 INTERNAL_ERROR as of 2026-05-13 (separate backend issue). PR #64 (bounded HttpTimeout defaults) ensures the client surfaces a friendly "Request timed out. Please try again." instead of a hung socket, but the actual login flow remains gated on the backend fixing `/auth/params`.

## Reference implementation

- `composeApp/src/commonMain/kotlin/com/plcoding/foldio/auth/data/token/TokenInterceptor.kt` — `HttpClient.invalidateBearerCache()` extension.
- `composeApp/src/commonMain/kotlin/com/plcoding/foldio/auth/data/AuthRepositoryImpl.kt` — constructor `httpClient: HttpClient` + `httpClient.invalidateBearerCache()` call after `setSession`.
- `composeApp/src/commonMain/kotlin/com/plcoding/foldio/auth/di/AuthModule.kt` — `httpClient = get()` wired in.
- `composeApp/src/commonTest/kotlin/com/plcoding/foldio/auth/data/AuthRepositoryImpl{Test,BodyShapeTest}.kt` — test factories construct a MockEngine-backed client; no Auth plugin installed → safe no-op.

## Related

- W4.5 fix-loop-6 in `docs/reviews/w45-home-fix-loop-6-code-review.md` — the change that triggered this ADR.
- Ktor [`Auth` plugin documentation](https://ktor.io/docs/auth.html) — caching behavior is documented; this ADR memorializes the local fix pattern.
