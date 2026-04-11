# Code Review — Fix Loop 1b — wave-1-auth

**Review type:** Pattern C verification (OWASP LLM-06 guard)
**Scope:** 10 files, fix-loop-1b diff only
**Reviewer:** code-reviewer (solo, no team)
**Status:** PASS

## Summary

All 9 actionable-critical external-review findings (EXT-001 through EXT-009) are correctly addressed. No architecture violations, security regressions, or new cross-cutting issues were introduced by the fixes. Ready to proceed to Phase 7.

---

## Per-finding verification

### EXT-001 — HttpClientFactory.kt (security)

- **Status:** OK
- **Evidence:** `HttpClientFactory.kt:84` — `level = LogLevel.HEADERS` (unconditional, no branch).
  Grep for `LogLevel.` returns only three hits: one in the KDoc at line 40, one in the block comment at line 77, and the assignment at line 84. `LogLevel.ALL` and `LogLevel.BODY` are absent from the file entirely.
- **Notes:** `isDebug` parameter is retained with `@Suppress("UNUSED_PARAMETER")` at line 55. The KDoc (lines 49–53) documents why the parameter is kept. This is the correct approach for API compat without breaking callers. No code path can reach `LogLevel.ALL` or `LogLevel.BODY`.

---

### EXT-002 — OnboardingScreen.kt (bugs)

- **Status:** OK
- **Evidence:** `OnboardingScreen.kt:95-98` — the `LaunchedEffect(pagerState)` block collects directly from `snapshotFlow { pagerState.currentPage }` with no guard.
  The stale-capture `if (page != state.currentPage)` guard is completely removed. Comment at line 93–94 documents the rationale ("snapshotFlow only emits on distinct changes, so no guard is needed"). No `rememberUpdatedState` wrapper added — the canonical fix was applied.
- **Notes:** Clean.

---

### EXT-003 — SessionManagerImpl.kt reads guarded (bugs)

- **Status:** OK
- **Evidence:**
  - `SessionManagerImpl.kt:108` — `override suspend fun getRefreshToken(): String? = writeMutex.withLock { secureTokenStorage.getRefreshToken() }`
  - `SessionManagerImpl.kt:112` — `override suspend fun getUserId(): String? = writeMutex.withLock { secureTokenStorage.getUserId() }`
  - `getAccessToken()` fast path at `SessionManagerImpl.kt:95` — `_currentToken.value?.let { return it }` remains WITHOUT a lock. Correct: `MutableStateFlow.value` reads are atomic; adding a lock here would be unnecessary scope creep, as called out in the review brief.
- **Notes:** The comment block at lines 103–107 explains the mutex intent precisely. The asymmetry (reads locked, fast-path not locked) is intentional and documented.

---

### EXT-004 — SecureTokenStorage.android.kt cancellation (bugs)

- **Status:** OK
- **Evidence:** `SecureTokenStorage.android.kt:72-79` — `readAndDecrypt` now uses explicit try/catch:
  ```
  catch (e: CancellationException) { throw e }
  catch (e: Exception) { null }
  ```
  `runCatching` is gone entirely (grep confirms zero matches). `CancellationException` is re-thrown as the first catch clause, preserving structured concurrency.
- **Notes:** The fix is scoped tightly to `readAndDecrypt`. The `encrypt` helper and `saveTokens`/`clearTokens` methods do not use `runCatching` and are unaffected.

---

### EXT-005 — AuthRepositoryImpl.kt logout app-scope (bugs)

- **Status:** OK
- **Evidence:**
  - `AuthRepositoryImpl.kt:65-87` — `logout()` uses `applicationScope.async { ... }.await()`, not `.launch { }.join()`. The `Result<Unit, DataError.Remote>` from `authApiService.logout(...)` is propagated correctly to the caller via the `await()` return value.
  - Default value at `AuthRepositoryImpl.kt:33-34` — `private val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)` ensures existing unit-test call sites that construct `AuthRepositoryImpl` without an injected scope continue to compile without modification.
  - `AuthModule.kt:41-43` — `single<CoroutineScope>(qualifier = ApplicationScopeQualifier)` registers one shared instance (not `factory`), guaranteeing a single application-lifetime scope. The `AuthRepositoryImpl` constructor receives it at line 52 via `get(qualifier = ApplicationScopeQualifier)`.
- **Notes:** The Rule-11 compat shim (default parameter value) is the correct trade-off given 15 existing test call sites. The comment in `AuthRepositoryImpl.kt:29-34` documents this decision explicitly. DI layering is intact: `AuthModule.kt` is in commonMain, `CoroutineScope` is a stdlib type — no platform types leaked in.

---

### EXT-006 — SessionManager.isHydrated (cross-layer bug)

- **Status:** OK

**Producer side (SessionManager.kt + SessionManagerImpl.kt):**
- `SessionManager.kt:32` — `val isHydrated: StateFlow<Boolean>` is declared as a `StateFlow` interface property. No `MutableStateFlow` or impl type leaked into the interface. The KDoc is clear about semantics ("emits false until... then flips to true — regardless of whether the user is logged in").
- `SessionManagerImpl.kt:47` — `private val _isHydrated = MutableStateFlow(false)` — backing field is private. Exposed only as `StateFlow<Boolean>` at line 56 via `.asStateFlow()`.
- `SessionManagerImpl.kt:68` — `_isHydrated.value = true` is set at the END of the init-block coroutine, AFTER `secureTokenStorage.getAccessToken()` returns and the conditional token assignment. The flag is set UNCONDITIONALLY (not inside the `if (storedAccess != null)` branch) — correct.

**Consumer side (App.kt):**
- `App.kt:61` — `val isHydrated by sessionManager.isHydrated.collectAsStateWithLifecycle()` — collects from the domain interface via `SessionManager`, not from `SessionManagerImpl` directly.
- `App.kt:72` — `if (onboardingState == null || !isHydrated)` — gates the NavHost on both conditions.

---

### EXT-007 — App.kt if/else (bugs)

- **Status:** OK
- **Evidence:** `App.kt:72-153` — the early `return@FoldioTheme` is gone (grep confirms zero matches). The composition is a single `if/else` block: loading branch at lines 77-82 renders `Box(contentAlignment = Alignment.Center) { FoldioLoadingIndicator() }`, else branch at lines 83-153 holds the full NavHost wiring. `contentAlignment = Alignment.Center` is present at line 79.
- **Notes:** This is the canonical fix. Compose composition structure is stable across recompositions because both branches always compose the same slot structure within the `if/else` body.

---

### EXT-008 — SecItemAdd status check (bugs)

- **Status:** OK
- **Evidence:** `SecureTokenStorage.ios.kt:138-146` — `val status = SecItemAdd(query, null)`, followed by `if (status != errSecSuccess)` which logs via Kermit (`logger.e`) and throws `IllegalStateException`. The status is captured, checked, and on failure: logged with the OSStatus code AND thrown — the caller will surface the failure rather than silently succeeding.
- **Notes:** The throw is inside the `try` block (lines 127-146), above the `finally` (lines 147-152) which handles cleanup. Memory management is not disrupted by the throw path — `CFBridgingRelease` and `CFRelease` execute in `finally` regardless.

---

### EXT-009 — CFBridgingRetain leak (performance)

- **Status:** OK
- **Evidence:** Option A (`kCFTypeDictionaryKeyCallBacks` / `kCFTypeDictionaryValueCallBacks`) was chosen. All three functions (`setItem`, `getItem`, `deleteItem`) use this pattern:
  - `CFDictionaryCreateMutable` at lines 115-120, 157-162, 204-209 passes `kCFTypeDictionaryKeyCallBacks.ptr` / `kCFTypeDictionaryValueCallBacks.ptr`, so the CF dictionary retains each value on insertion.
  - Each `CFBridgingRetain` is paired with a matching `CFBridgingRelease` in the `finally` block (lines 147-151, 195-199, 227-231), dropping our +1 after the dictionary has taken its own retain. Net retain count after `CFDictionarySetValue`: dictionary holds +1, we hold 0. Correct.
  - Every query dictionary is released with `CFRelease(query)` in the same `finally` block.

**Specific retain/release accounting for `setItem`:**
- `serviceRef`: `CFBridgingRetain` (+1 on us) → `CFDictionarySetValue` (dictionary retains, +1 on dict) → `CFBridgingRelease` in finally (our -1). Dict holds 1. When `CFRelease(query)` destroys the dict → 0. Correct.
- Same accounting for `accountRef` and `dataRef`.

**getItem** special case (`line 185`): `CFBridgingRelease(result.value)` transfers ownership from CF to ARC — this is the correct pattern for a `SecItemCopyMatching` result where the caller takes ownership of the returned `CFTypeRef`. Not a double-release.

**No double-release or use-after-free risk.** The retain/release pairing is consistent and correct.

---

## KMP boundary check

- `SecureTokenStorage.ios.kt` — all `platform.*` imports confined to `iosMain`. No iOS types appear in commonMain files. Confirmed.
- `AuthModule.kt` (commonMain) — only stdlib (`CoroutineScope`, `SupervisorJob`, `Dispatchers`) and Koin types. No Android/iOS platform types. Confirmed.
- `SessionManager.kt` (domain) — only `kotlinx.coroutines.flow.StateFlow`. No data-layer or platform types. Confirmed.

---

## Test fakes

- `TestFakes.kt:157` — `override val isHydrated: StateFlow<Boolean> = MutableStateFlow(true).asStateFlow()`. Correct: fakes start hydrated so tests that don't care about hydration timing get unblocked by default. No production concern.

---

## New issues found

None. The fixes are minimal and targeted. No new architecture violations, security issues, or concurrency hazards were introduced.

---

## Decision

**PASS** — proceed to Phase 7 (acceptance-verifier).
