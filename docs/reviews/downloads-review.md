# Code Review: Track C — Downloads (PR #126)

## Summary

The implementation is architecturally sound and well-documented.  The Room v5→v6 migration matches the generated schema, the encryption story is correct (ciphertext only on disk, no plaintext leak, both platforms use the right directories), the unified Sync feed wiring is clean, and the OfflineFilesScreen follows established patterns.  Two issues require attention before merge: a cross-feature data-layer import (`downloads.data` → `filemanagement.data.database.ItemDao`) and a test that does not compile against the current impl signature.

---

## Issues Found

### Critical (Must Fix)

**[ARCH-001]** `DownloadRepositoryImpl.kt:12,53` — Cross-feature data-layer import.

`downloads.data.DownloadRepositoryImpl` imports and holds a reference to `com.plcoding.foldio.filemanagement.data.database.ItemDao`, a class that belongs to the `filemanagement` feature's data layer.  Per the project's architecture rules, cross-feature access must go through `core/` modules or a shared domain interface, not through a sibling feature's DAO.  This couples the `downloads` feature's compile graph to the `filemanagement` data layer, meaning a schema change in `ItemDao` (column rename, new query method) silently breaks the `downloads` feature at the DAO level without any presentation-layer warning.

The spec motivation is sound: resolve the file display name at write time so the durable row survives renames and process death.  The fix is to expose the lookup through the domain: either (a) pass a `displayName: String` parameter into `DownloadRepository.queueDownload` (the caller at the FileBrowser layer already has `item.name`) — this is the minimal change and keeps the interface clean; or (b) define a `getCachedItemName(fileId): String?` method on `FileRepository` (already a domain interface) and inject `FileRepository` instead of `ItemDao`.  Option (a) is simpler and avoids adding a new domain method.

---

**[ARCH-002]** `DownloadRepositoryImplTest.kt:43-48` — Test does not compile against current impl signature.

The factory helper constructs `DownloadRepositoryImpl` with four positional arguments (`apiService`, `downloadDao`, `cacheStore`, `dispatchers`) but the impl now requires five (`itemDao` as the third parameter, no default value).  This test cannot compile.  Fixing ARCH-001 with option (a) — threading `displayName` through the interface rather than adding `itemDao` — would also fix this test gap naturally (the test already exercises name-via-fileId fallback implicitly through the `displayName` the caller passes).  If ARCH-001 is addressed differently, the test must be updated to supply a `FakeItemDao` (or equivalent) as the third constructor argument.

---

### Warning (Should Fix)

**[WARN-001]** `IosFileDownloadCacheStore.kt:127-130` — `delete` not wrapped in `NonCancellable`.

The Android counterpart wraps `delete` in `withContext(dispatchers.io + NonCancellable)` so that eviction cleanup completes even when the caller's coroutine is cancelled (e.g. the ViewModel is torn down mid-evict).  The iOS impl uses a plain `withContext(dispatchers.io)` without `NonCancellable`.  If the coroutine is cancelled before `remove()` runs, the file persists on disk even though the Room row is deleted (or vice-versa), leaving the two stores in an inconsistent state.  Wrap the body in `withContext(dispatchers.io) { withContext(NonCancellable) { ... } }` to match the Android contract.

---

**[WARN-002]** `DownloadRepositoryImpl.kt:63` — Idempotency check does not cover `QUEUED` state.

The `DownloadState` enum declares `QUEUED` as a valid in-flight state (the spec includes it for the future background-phase), but `queueDownload`'s idempotency guard only checks `COMPLETED` and `DOWNLOADING`.  A `QUEUED` row is not currently produced by v1 (the foreground impl goes directly to `DOWNLOADING`), but the guard is the public contract of the interface.  If any future path sets a row to `QUEUED` (e.g. a background scheduler from the next phase) and then the foreground path is called, a second in-flight row could be initiated.  Add `DownloadState.QUEUED` (and optionally `PAUSED` — a paused row is also in-flight) to the idempotency check.

---

### Note (Consider)

**[NOTE-001]** `DownloadRepositoryImpl.kt:98` — `plaintextSizeFromEnvelope` is a best-effort estimate.

The KDoc for this function is accurate and the math is sound.  The note is that `sizeBytes` persisted via this function is used downstream for the metadata line and (importantly) as the `plaintextSize` parameter at decrypt-on-access time, which is required to correctly split the envelope on chunk boundaries.  If the actual plaintext size differs by even one byte (e.g. a future upload path changes the overhead constant), decryption will fail.  A safer long-term approach is to persist the plaintext size that comes back from the server in the `FileVersionDto` rather than deriving it from the envelope.  For v1 this is acceptable as noted, but worth tracking as a follow-up.

**[NOTE-002]** `DownloadRepositoryImpl.kt:232` — `lastPlain` can underflow.

The `plaintextSizeFromEnvelope` companion function has a `coerceAtLeast(0L)` guard on `lastPlain`, but the subtraction `remainder - ChunkCipher.OVERHEAD_BYTES` could produce a large positive value for an unexpectedly small `remainder` (e.g. if the download was truncated).  The guard handles this correctly; the note is that a truncated download would silently produce a wrong `sizeBytes` rather than failing visibly.  Acceptable for v1, but consider adding a range check upstream (e.g. assert `remainder >= OVERHEAD_BYTES` and mark the row as FAILED if not, rather than coercing to 0).

**[NOTE-003]** `SyncScreen.kt` — Download rows in the Failed section have no bulk "Clear" affordance.

The screen comment at the `failedSection` function acknowledges this explicitly ("Failed downloads retry per-row and have no bulk 'clear'").  This is an intentional v1 scope decision.  If a user has many failed downloads they cannot clear them all at once; each requires a separate tap.  Worth a follow-up issue once the per-row eviction path matures into a proper clear-on-failure path.

---

## Checklist Results

### 1. Clean Architecture Boundaries
- [x] Domain layer has no platform imports
- [FAIL] Data layer does not leak across features — `downloads.data` imports `filemanagement.data.database.ItemDao` (ARCH-001)
- [x] Presentation layer depends on domain interfaces
- [x] DI wiring uses interfaces

### 2. MVVM Pattern Compliance
- [x] OfflineFilesScreen: State, Action, Event, ViewModel, Screen all present
- [x] ViewModels use `StateFlow<State>` via `stateIn`
- [x] One-time events use `Channel` + `receiveAsFlow()`
- [x] Actions are sealed interfaces with data objects/classes
- [x] Screen composables are stateless

### 3. Error Handling
- [x] Uses project's `Result<D, E>`, not `kotlin.Result`
- [x] Network calls wrapped in `platformSafeCall`
- [x] Errors mapped to `DataError` sealed types
- [x] `CancellationException` correctly rethrown in `DefaultFileContentResolver`
- [x] All Result branches handled in `DownloadRepositoryImpl`

### 4. Concurrency & Coroutines
- [x] All IO dispatched via injected `DispatcherProvider`
- [x] No `runBlocking` in production code
- [x] `viewModelScope` used for ViewModel coroutines
- [x] `ensureActive()` called after catch-all blocks in VMs
- [WARN] Android `delete` uses `NonCancellable`; iOS `delete` does not (WARN-001)
- [x] No `GlobalScope`, no unstructured concurrency

### 5. Security (Cross-Cutting)
- [x] No credentials or API keys in source
- [x] `DownloadCacheStore` uses `filesDir` / `NSDocumentDirectory` (NOT `cacheDir` / `NSTemporaryDirectory`)
- [x] Plaintext never written to disk — ciphertext envelope only
- [x] `NO_BODY_LOG_HEADER` applied to `fetchCiphertext` preventing OOM/log leak on large downloads
- [x] No logging of sensitive data

### 6. Room v5→v6 Migration
- [x] `MIGRATION_5_6` SQL column order, NOT NULL constraints, and nullable columns match `6.json` schema exactly
- [x] `PRIMARY KEY(downloadId)` matches entity
- [x] `index_downloads_fileId` index name follows Room convention and matches `6.json`
- [x] `IF NOT EXISTS` used for idempotency on both statements
- [x] `FoldioDatabase` version bumped to 6, `DownloadEntity` included in `@Database(entities = [...])`
- [x] Migration registered: confirmed via `FoldioDatabase` — Room will auto-detect `MIGRATION_5_6` object in the same package as the DAO (standard Room pattern)
- [x] Additive only — no existing table touched
- [x] `displayName` column present (`TEXT NOT NULL`) — confirms the `itemDao.getById` fallback always produces a non-null value at write time

### 7. Reliability (Cross-Cutting)
- [x] `observeDownloads()` is a durable Room `Flow` (survives restart)
- [x] Feed errors caught at every collector (`.catch {}`) — screen never blanks
- [x] COMPLETED downloads not shown on Sync feed (filtered in `toSyncDownloadRowOrNull`)
- [x] Skeleton shown while loading (`OfflineFilesState.isLoading = true` by default)

### 8. Unified Sync Feed (ADR-018)
- [x] `observeDownloads()` collector in `SyncViewModel` follows `.onStart{}` guard + `.launchIn` + `.catch{}` pattern
- [x] Download rows do not disturb upload/conflict rows in `SyncState`
- [x] Direction-aware rendering: exhaustive `when` on `SyncDownloadState` (Downloading / Queued / Paused / Failed), no fallback needed because `COMPLETED` is filtered before reaching the screen
- [x] `SyncEvent.ShowError` wired in nav graph via `ObserveAsEvents` → `snackbarHostState.showSnackbar`

### 9. FileBrowser Download Wiring
- [x] `OnDownloadClick` → `onDownloadClick(item)` → `queueDownload(item.id, versionId)` where `versionId = item.currentVersionId`
- [x] Guard on `currentVersionId == null` (skips the call, sheet still closes)
- [x] `CancellationException` explicitly rethrown in `onDownloadClick`

### 10. OfflineFilesScreen
- [x] Evict wired to `evictDownload(fileId)` via `OnRemoveClick` action
- [x] `LazyColumn` keyed by `fileId`
- [x] Skeleton while loading, empty state when list is empty — no jank

### 11. Compose / Platform Code
- [x] No side effects in composition
- [x] `OfflineFilesScreen` is stateless (receives State, dispatches Actions)
- [x] `ObserveAsEvents` used for one-time events in nav graph
- [x] Android `DownloadCacheStore` uses atomic rename (tmp + renameTo) to avoid truncated-file state
- [x] iOS `DownloadCacheStore` sets `NSURLIsExcludedFromBackupKey` correctly
- [FAIL] `DownloadRepositoryImplTest` will not compile (ARCH-002)
