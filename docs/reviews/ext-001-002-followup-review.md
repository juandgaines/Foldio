# Code Review: EXT-001/002 Follow-up — iOS Cancellation + Layer Split

## Summary

Both fixes are correct. No blockers, no should-fixes. Each commit does exactly
what it claims, and neither introduces a regression.

---

## Issues Found

_None._

---

## EXT-001 Verification — `c0dbdb5` (`UploadBGTaskHandler.kt`)

### (a) CancellationException rethrown in every converted block

Three suspend call-sites converted:

| Site | Pattern |
|---|---|
| `pendingUploadDao.findAll()` (drain entry, line 129–136) | `catch (CancellationException) { throw e }` before general `catch (Throwable)` |
| `uploadRepository.resumeUpload(...)` (line 202–208) | Wrapped in `Result.success(...)`; `catch (CancellationException) { throw e }` before `catch (Throwable) { Result.failure(e) }` |
| `pendingUploadDao.setLastErrorCode(...)` (line 248–261) | `catch (CancellationException) { throw e }` before general `catch (Throwable)` |
| `pendingUploadDao.findAll()` (reschedule block, line 306–317) | Same pattern inside the `try/finally scope.cancel()` wrapper |
| `scheduler.enqueueUpload(...)` (reschedule block, line 319–329) | Same pattern |

All five converted suspend sites explicitly rethrow `CancellationException`. Pass.

### (b) `resumeUpload` Result-building preserves prior semantics

The conversion from:
```kotlin
runCatching { uploadRepository.resumeUpload(...) }.onFailure { ... }
```
to:
```kotlin
val outcome = try {
    Result.success(uploadRepository.resumeUpload(...))
} catch (e: CancellationException) { throw e }
  catch (e: Throwable) { Result.failure(e) }
```
…then:
```kotlin
when {
    outcome.isFailure -> { allOk = false; logger.warn(...) }   // throwing = transport/retryable → leave row Queued
    else -> when (val result = outcome.getOrNull()) {
        is DomainResult.Success -> emit Completed terminal event
        is DomainResult.Failure -> setLastErrorCode + emit Failed terminal event; allOk = false
        null -> Unit
    }
}
```

The comment at line 243-247 correctly documents the two outcome paths:
- `outcome.isFailure` (threw) = retryable transport error → row stays Queued, no error-code persisted. Correct.
- `outcome.isSuccess` with inner `DomainResult.Failure` = terminal domain error → error-code persisted, Failed terminal event emitted. Correct.

`outcome.getOrNull()` returns `null` only when `outcome.isFailure`, which is handled in the first `when` branch — the `null -> Unit` arm at line 271 is unreachable dead code but harmless; it satisfies the Kotlin exhaustive `when` on a nullable. No semantic regression.

### (c) Synchronous ObjC blocks left as-is

Two `runCatching` blocks remain:

1. **`task.updateTitle(...)` inside the progress collector** (line 193-198) — ObjC UI call. This is synchronous and does not cross a coroutine suspension point. It cannot throw `CancellationException`. Correct to leave as-is.

2. **`completed.getCompleted()`** (line 290) — `CompletableDeferred.getCompleted()` is a synchronous, non-suspending accessor that throws `IllegalStateException` if the deferred isn't complete yet. It is called inside `completed.invokeOnCompletion {}`, which fires only after completion, so the throw path is unreachable. Correctly left as-is; no cancellation point.

EXT-001: **PASS**.

---

## EXT-002 Verification — `14b4ffe` (commonMain layer split)

### No remaining `core→feature` dependency

`core/presentation/UploadErrorToUiText.kt` imports confirmed clean: only
`core.presentation.util.UiText` and string resources — no `upload.domain.UploadError`,
no `core.domain.util.DataError`. The inversion is gone.

`upload/presentation/UploadErrorToUiText.kt` correctly lives in the feature
presentation layer and legitimately imports `upload.domain.UploadError` and
`core.domain.util.DataError`.

### No stale `core.presentation.toUploadUiText` references

Grep across `composeApp/src` for `core.presentation.toUploadUiText` and
`import.*core\.presentation.*Upload` returns only:
- The KDoc comment inside `core/presentation/UploadErrorToUiText.kt` itself
  (explaining the split, not a call-site).
- Two unrelated `core.presentation.batch.*` imports (`App.kt`,
  `FileManagementModule.kt`) — different symbol, not a stale reference.

No live call-site still imports the old path. Pass.

### `FileBrowserViewModel` import is correct

Line 34: `import com.plcoding.foldio.upload.presentation.toUploadUiText`

All five call-sites (lines 1296, 1384, 1428, 1592, 1702) resolve against the
moved extension function. Pass.

### Moved test covers all cases

`UploadErrorToUiTextTest` lives at `upload.presentation` package (matches the
moved mapper). It contains 16 assertions:
- 1 null check (`PickerCancelled`)
- 13 named-variant resource checks (VaultLocked, SourceUnreadable ×2, FileTooLarge,
  PayloadOverflow, StorageQuotaExceeded, VersionConflict, ChecksumMismatch,
  KeepBothTokenInvalid, FatalUploadProtocol, SessionExpired, ChunkRetryExhausted)
- 3 `Network` sub-variant checks (NO_INTERNET, SERVER_ERROR, REQUEST_TIMEOUT)

Every branch in the `when` expression in `toUploadUiText()` has a corresponding
test. Pass.

EXT-002: **PASS**.

---

_Review performed against commits c0dbdb5 (EXT-001) + 14b4ffe (EXT-002) on
branch `fix/upload-error-layering-ios-cancellation`. Diff base: `origin/main`._
