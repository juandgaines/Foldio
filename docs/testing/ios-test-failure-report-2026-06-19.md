# iOS Test Failure Report — `:composeApp:iosSimulatorArm64Test`

**Date:** 2026-06-19
**Command:** `./gradlew :composeApp:iosSimulatorArm64Test`
**Result:** `1061 tests completed, 86 failed` (16 test classes)

> Context: `commonTest` executes **iOS-only** in this repo and there is **no test CI**
> (per `MEMORY.md`). Most failing tests were *compiled* but never *executed* since they
> were written, so assertions drifted as the production code (SUT) legitimately evolved.
> **Both platforms still compile cleanly.** This is a test-suite-rot problem, not (with
> two small exceptions) a product regression.

## Headline finding

Every failure I root-caused to the source is **one of**:

| Class of failure | Meaning for the 3 questions you asked | # tests |
|---|---|---|
| **A. Stale assertions** | Test asserts an *old format / old host / old handle*. SUT is current & correct. The test still tests something we want — it just checks the wrong literal. | ~25 |
| **B. Broken test harness** | Test never drives the ViewModel correctly (doesn't collect `state`), so the behavior under test never runs. The test *intends* to test the right thing but exercises nothing. | ~46 |
| **C. Intentional contract change** | The feature changed on purpose; the test still pins the *removed* behavior. Test is now wrong and must assert the new contract. | 1 |
| **D. Environmental** | Test is valid but **cannot run** in a bare simulator unit-test binary (real Keychain). | 3 |
| **E. Needs a live single-test run to confirm** | MockEngine-only artifact vs. a genuine edge — production path works on-device, so confirm mechanism before deciding test-vs-SUT. | ~11 |

**Almost nothing here is "code we no longer need."** The features under test all still ship
(search, inline-conflict dialogs, token refresh, drag-select, batch ops, version pin, upload
conflict persistence). The fix is overwhelmingly **update the tests to assert current correct
behavior**, with **2 candidate SUT touches** (noted below) and **1 product-decision** (Keychain).

---

## Bucket A — Stale assertions (test drift; SUT correct)

### A1. Ktor `Parameters.toString()` format — 10 tests
**Classes:** `FilesApiServiceSearchTest` (4), `FilesApiServiceQueryParamsTest` (2), `RecentsPagingSourceTest` (2), `SearchPagingSourceTest` (2)

- **Why failing:** tests do `assertTrue("q=report" in url.parameters.toString())`. Ktor 3.4.2 renders
  `Parameters [q=[report], limit=[30]]` — values are bracketed, so `"q=report"` is never a substring.
- **Stale code?** Yes — the *assertion style* is stale. The request the SUT builds is correct.
- **Obsolete?** No.
- **Testing the right thing?** The *intent* (forward `q`, `limit`, `parentId`, `cursor`, `sort`, `order`)
  is right, but string-matching a `.toString()` is brittle.
- **Right fix:** assert on **values**, not the rendered string — e.g. `assertEquals("report", url.parameters["q"])`,
  `assertEquals("30", url.parameters["limit"])`, `assertNull(url.parameters["parentId"])`. Passes for the
  right reason and won't re-break on the next Ktor bump.

### A2. Token interceptor host-scoping — 7 tests
**Class:** `TokenInterceptorTest` (7)

- **Why failing:** SUT `installTokenInterceptor` correctly scopes the Bearer header to our backend:
  `sendWithoutRequest { url.startsWith(BASE_URL_HTTP) && "/auth/" !in url }`, where
  `BASE_URL_HTTP = "https://foldio.pl-coding.com/api/v1"` (`UrlConstants.kt`). The test fires requests at
  `https://example.com/api/v1/...`, which **doesn't match**, so the interceptor attaches **no** token and
  **never refreshes** → `Expected <valid-access>, actual <null>` / `Expected <1>, actual <0>`.
- **Cause of drift:** legitimate SUT change `58c0c8a8 fix(download): scope bearer token to backend host`
  (#130) — don't leak the Bearer to presigned S3 URLs. Test predates/ignores it.
- **Stale code?** Yes (test host). **Obsolete?** No — this is the highest-risk auth path.
- **Testing the right thing?** Yes, but against the wrong host.
- **Right fix:** change the test request URLs from `https://example.com/api/v1/...` to `"$BASE_URL_HTTP/..."`.
  `/auth/*` routes stay excluded (still correct). The 3 already-passing token tests
  (auth-routes-no-bearer, password-change-explicit-bearer, refresh-no-recursion) confirm the harness is otherwise sound.

### A3. Upload temp-cipher handle scheme — 2 tests
**Class:** `UploadRepositoryConflictPersistenceTest` (2)

- **Why failing:** test asserts `tempStore.present("tmp-existing-file")`. The SUT allocates via
  `tempCipherStore.allocate(uploadId = "tmp-$fileId")`, and `InMemoryTempCipherStore.allocate` returns the
  handle **`"mem://tmp-existing-file"`**. So `present("tmp-existing-file")` is false even though the temp **is**
  preserved (under `mem://…`). The row's `temporaryCipherFilePath` likewise stores the `mem://` handle.
- **Stale code?** Yes — a brittle hardcoded handle (the test even comments "we don't know the exact handle").
- **Obsolete?** No — ADR-025 temp-preservation is a critical data-durability contract.
- **Testing the right thing?** Yes, and **the SUT is correct** (temp preserved + `AWAITING_CONFLICT_RESOLUTION`
  row persisted). The test just checks the wrong key.
- **Right fix:** assert against the `mem://tmp-existing-file` handle (or, cleaner, read `row.temporaryCipherFilePath`
  and assert `tempStore.present(that)`).

### A4. Version repository route/contract — 4 tests (mostly A, 1 maybe SUT)
**Class:** `VersionRepositoryImplTest` (4 of 25; 21 pass)

- `setPinned true` / `setPinned false` / `getDownloadUrl` → `Expected Result.Success, actual Failure`. The
  harness routes by `(method, path)`; 21 tests pass, so the harness is fine — these 3 endpoints' queued
  route/method no longer match what `VersionApiService` emits (endpoint path/method drift). **Confirm during fix**:
  compare the queued path/method vs the SUT's `constructRoute(...)` for pin/unpin/download-url.
- `deleteVersion rethrows CancellationException` → expected `CancellationException`, got `Failure(UNKNOWN)`.
  The test throws a bare `CancellationException` through MockEngine **without cancelling the job**;
  `platformSafeCall.ios` catches `Exception` and only rethrows via `coroutineContext.ensureActive()` (which
  won't fire when the job isn't cancelled) → maps to `UNKNOWN`. **Two valid readings** — see SUT candidate #2.

---

## Bucket B — Broken test harness: ViewModel state never collected — ~46 tests
**Classes:** `FileBrowserViewModelUpg010Test` (30), `FileBrowserViewModelTest` (15 — minus the 2 conflict ones), `FileBrowserViewModelBatchUploadTest` (4), `FileBrowserViewModelUploadTest` (2), `OfflineFilesViewModelTest` (1), `SyncViewModelTest` (2 of 3)

- **Why failing:** these ViewModels expose state via `stateIn(SharingStarted.WhileSubscribed(...))` and start their
  observers in `_state.onStart { … }` (the documented "VM onStart pattern", `MEMORY.md`). The failing tests
  construct the VM and call `runCurrent()` **without ever collecting `.state`**, so `WhileSubscribed` never starts
  the upstream — network-offline observation, paging-restart, the batch-upload aggregator, selection state, etc.
  all stay at initial values. Symptoms match exactly: `precondition: VM must be offline`, `Expected <IMAGE>, actual <null>`,
  `expected SingleItemDrag, was Idle`, `Key up-1 is missing in the map`, Turbine `No item was found`.
- **Proof it's the harness, not the VM:** in the *same* files, the **passing** tests do
  `val job = launch { viewModel.state.collect {} }; runCurrent()` (e.g. `FileBrowserViewModelTest` ~L201) before
  asserting; the failing ones skip it (e.g. ~L378).
- **Stale code?** No. **Obsolete?** No. **Testing the right thing?** Yes — the *intent* is correct; the setup just
  never activates the VM, so the test currently exercises nothing.
- **Right fix:** give each failing test an active `state` subscription (a `launch { vm.state.collect {} }` +
  `runCurrent()`/`advanceUntilIdle()`, or wrap the assertions in a Turbine `vm.state.test { }`) so the
  `onStart` observers run. Mechanical and repeatable across the bucket. A couple of upload/aggregator cases may
  also need `advanceUntilIdle()` for the async hop.

---

## Bucket C — Intentional contract change (test now wrong) — 1 test
**Class:** `SyncViewModelTest` → `OnConflictClick is a no-op - emits no event and does not mutate state`

- **Why failing:** the VM now implements `OnConflictClick` (W5′ wire-up — emits `OpenConflictResolution(fileId)` to
  open the conflict-resolution screen). The test still pins the **old stub** "no-op / `expectNoEvents()`".
- **Stale code?** This is the closest thing to "behavior we changed and didn't update the test."
- **Obsolete?** The *old assertion* is obsolete; the test itself should stay but assert the **new** contract.
- **Right fix:** assert the VM emits `SyncEvent.OpenConflictResolution(...)`. **Verify the new behavior is the
  intended product contract** (it is, given the Sync-UI conflict-discard work #344/#349) before flipping the test.

---

## Bucket D — Environmental: real Keychain unavailable — 3 tests
**Class:** `MasterKeyStoreWorkerSlotTest` (`enroll then unwrap…`, `unwrap returns null after clearWorkerKey`, `re-enroll…`)

- **Why failing:** `IosMasterKeyStore.enrollWorkerKey` calls `SecItemAdd`. A bare Kotlin/Native simulator
  **unit-test binary has no app host / keychain-access-group entitlement**, so `SecItemAdd` fails
  (almost certainly `errSecMissingEntitlement` = −34018). The SUT only **logs** that OSStatus (doesn't throw),
  so `unwrapWorkerKey` later finds nothing → `null` → `assertNotNull` fails. The 2 passing tests are the ones
  that *expect* null/no-op.
- **Stale code?** No. **Obsolete?** No. **Testing the right thing?** Yes — but the environment can't satisfy it.
  This test is labelled "Hits the real Keychain on the iOS Simulator", which was aspirational and (per the
  R5.2b acceptance report) never actually automated.
- **Right fix:** a product/architecture decision — see "Open decision" below. Whatever we pick must **not** be
  "delete the assertion to go green".

---

## Bucket E — Confirm-on-live-run (MockEngine artifact vs real edge) — ~4 tests + the Version routes above
**Class:** `FilesApiServiceConflictTest` (4), `FilesApiServiceBatchTest` (1)

- **`FilesApiServiceConflictTest`:** all four failures are on `updateItem` (PATCH) 409s → result is `UNKNOWN`
  (not even `CONFLICT`). `updateItem`'s 409 branch only ever yields `CONFLICT` → `parseConflictError` (which
  returns typed errors or `CONFLICT`, never `UNKNOWN`), so `UNKNOWN` means `platformSafeCall` caught a thrown
  exception in the PATCH path **under MockEngine** — yet `deleteItem`/`copyFile` use the identical
  capture-then-parse pattern and **pass**, and on a **real device** #331's rename/move duplicate-name dialogs
  work (the "all conflicts showed unknown error" bug was found & fixed on-device — `MEMORY.md`
  *toDispatchedUiText overload trap*). So production conflict parsing is fine; this is a MockEngine/iOS-test
  artifact (likely response-body handling for PATCH). **Confirm with a single live test run, then fix the test
  harness (or, if it's a real PATCH edge, the SUT).** The test classes were last touched in the same commit as
  the SUT (#331) and were never run.
- **`FilesApiServiceBatchTest.batchDeleteAsync …` (`Expected value to be true`):** needs the same one-test run to
  see whether the 202-envelope assertion fails on parsing or on request matching.

---

## Two candidate SUT touches (decide during the fix, with evidence)

1. **None required for conflict parsing / upload preservation / token scoping** — those SUTs are correct; the
   tests are wrong.
2. **`platformSafeCall.ios` CancellationException handling** (`VersionRepositoryImplTest.deleteVersion …`):
   it relies on `ensureActive()` instead of an explicit `catch (e: CancellationException) { throw e }` ahead of the
   general catch. The repo's own rule (`MEMORY.md` *Avoid runCatching — swallows CancellationException*;
   kmp-architecture) prefers an explicit rethrow. In *production* a CE only occurs on real cancellation (where
   `ensureActive()` does rethrow), so this is low-risk — but adding the explicit rethrow would make the SUT match
   the documented rule **and** make the test pass for the right reason. Alternative: judge the test artificial
   (throws CE without cancelling) and adjust it. **Flagged for an explicit decision, not silently changed.**

---

## Open decision (Bucket D — Keychain)

Pick the strategy before I touch those 3 tests:

- **(a) Abstract Keychain behind an injectable interface** + in-memory fake → unit-test `IosMasterKeyStore`
  *logic* (enroll/unwrap/clear flow) in CI; keep the real-`Security`-framework check as a documented manual/device
  test. ~150–200 LOC production change in `iosMain` + DI. Keeps automated coverage; changes *what* is under test
  (Kotlin logic, not the OS framework).
- **(b) `@Ignore` the 3 real-Keychain tests** with a precise reason ("real Keychain unavailable in simulator
  unit-test binary — covered by manual device test"). Test-only, honest, but no automated coverage of those paths.
- **(c) Investigate a keychain-access-group entitlement on the test binary** so the real Keychain works on the
  simulator. Most faithful; uncertain feasibility in this Gradle/Kotlin-Native setup (may need code signing).

---

## Suggested execution order (once decisions are made)

1. **Bucket A1** (param values) — pure assertion edits, highest count-per-effort.
2. **Bucket A2/A3** (token host, upload handle) — small, mechanical, SUT-confirmed-correct.
3. **Bucket B** (ViewModel state collector) — repeatable pattern across ~46 tests; biggest chunk.
4. **Bucket C** (SyncVM OnConflictClick) — after confirming intended contract.
5. **Bucket E** (one live run per class) — confirm mechanism, then fix.
6. **Bucket A4 / SUT candidate #2** (version routes + CE rethrow) — decide test-vs-SUT.
7. **Bucket D** (Keychain) — per the chosen strategy.
8. **Re-run `:composeApp:iosSimulatorArm64Test` to green**, then a full
   `:composeApp:compileAndroidMain :composeApp:compileTestKotlinIosSimulatorArm64` sanity compile.

**Verification principle (your ask):** for every "fixed" test, the assertion must match the **current, intended**
behavior (assert real values / real contracts), never a weakened/deleted check. Where the SUT is the source of
truth we update the test; where behavior genuinely regressed we fix the SUT — and so far only candidate #2 is even
a maybe.
