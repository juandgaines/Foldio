# W4.5 Fix-loop-6 — Code Review

## Status: PASS

Both root causes correctly fixed. 0 critical issues, 0 warnings. Hard rules pass.

---

## Bug A — bearer cache invalidation

1. **`HttpClient.invalidateBearerCache()`** — `TokenInterceptor.kt:79-83`. Iterates `authProviders.filterIsInstance<BearerAuthProvider>().forEach { it.clearToken() }`. Safe when the `Auth` plugin is absent: `authProviders` returns an empty list, the `forEach` is a no-op.

2. **Call order in `AuthRepositoryImpl.login`** — correct:
   - `sessionManager.setSession(authInfo, email = email)` — line 196
   - `httpClient.invalidateBearerCache()` — line 203 (after `setSession`, so `loadTokens` on the next request reads the just-persisted tokens)
   - `kdfParamsCache.put(...)` — line 210

3. **DI wiring** — `AuthModule.kt:97` passes `httpClient = get()` to `AuthRepositoryImpl`. The shared authenticated `HttpClient` (with `BearerAuth` installed) is the one whose cache gets cleared.

4. **Tests** — `AuthRepositoryImplTest.kt:380,413` and `AuthRepositoryImplBodyShapeTest.kt:412,443` both construct `HttpClient(MockEngine { ... })` with no `Auth` plugin. `authProviders` returns empty → `invalidateBearerCache()` is a no-op. No test contract changed; the `httpClient` param is purely additive. Rule 11: PASS.

5. **Refresh path unchanged** — `TokenRefresher.kt` has zero references to `invalidateBearerCache`. Ktor's own `refreshTokens` block returns `BearerTokens` which Ktor caches natively; no extra invalidation needed there. PASS.

---

## Bug B — WindowSizeClass refactor

1. **New dep** — `gradle/libs.versions.toml:29` adds `material3-adaptive = "1.2.0"` and `libs.versions.toml:55` declares `compose-material3-adaptive`. `composeApp/build.gradle.kts:88` adds `implementation(libs.compose.material3.adaptive)` in `commonMain.dependencies`. PASS.

2. **`DeviceConfiguration.kt` rewrite** — `currentDeviceConfiguration()` at line 97-101 is `@Composable`, calls `currentWindowAdaptiveInfo().windowSizeClass`, passes to `fromWindowSizeClass(WindowSizeClass)`. `fromWindowSizeClass` at lines 62-76 applies the same 5-bucket breakpoints as the previous `fromDp` implementation. Reads the whole-window size class, not post-rail body width. PASS.

3. **`BoxWithConstraints` removed from callers** — `App.kt:312` now calls `currentDeviceConfiguration()` directly inside a plain `Box` (comment at line 308 explains why `BoxWithConstraints` was dropped). `HomeScreen.kt` — `BoxWithConstraints` grep returns 0 hits. PASS.

4. **`FoldioAuthAdaptiveLayout.kt:92`** — still has `BoxWithConstraints`. Intentional: the scope's `maxHeight` drives `heightIn(min = viewport)` on the auth form. `currentDeviceConfiguration()` is called at line 93 inside that scope — no receiver mismatch because the function is now a plain `@Composable` (not a `BoxWithConstraintsScope` extension). Reads `currentWindowAdaptiveInfo()` for classification, ignoring the constraint scope entirely. Correct. PASS.

5. **`rememberDeviceConfigurationFor` removed** — grep returns 0 hits across `composeApp/src/commonMain/kotlin`. PASS.

6. **`fromDp` removed** — grep returns 0 hits. PASS.

7. **`@Composable` annotation** — `DeviceConfiguration.kt:97` has `@Composable` on `fun currentDeviceConfiguration()`. PASS.

**`isWideScreen` note:** now includes `MOBILE_LANDSCAPE` (added in a prior loop, retained here). The `navigationRailWidth()` extension is also present and provides per-bucket rail widths (112dp mobile-landscape, 96dp tablet-portrait, 112dp tablet-landscape/desktop).

---

## Hard rules

- **Rule 9:** PASS — `docs/deviations/` contains only pre-existing entries (`README.md`, `wave-1-auth-deviations.md`, `DEV-R3-001-delete-no-occ.md`). No new deviation files.
- **Rule 11:** PASS — only `AuthRepositoryImplTest.kt` and `AuthRepositoryImplBodyShapeTest.kt` touched. Both changes are purely additive: a new `httpClient` constructor param passed to `AuthRepositoryImpl(...)` in the test helper. No existing test cases modified, renamed, or deleted.

---

## Critical issues

None.

---

## Commendations

- `invalidateBearerCache` is correctly scoped as `internal` in the `token` package — not leaking Ktor primitives to callers outside the data layer.
- The `@Composable` / whole-window `WindowSizeClass` approach is the right fix: body-width misclassification was a structural trap, not a breakpoint tuning issue.
- Zero goldens changed (confirmed by designer sanity audit) — the visual output is unaffected by the classification fix, as expected for a runtime-only routing change.
