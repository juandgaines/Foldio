# External Review Intake — W5a-4 (read-only Conflicts + tablet)

PR: PL-Coding-GmbH/Foldio#118 (canonical) · juandgaines/Foldio#6 (fork, ran the CI)
Reviewed at: 2026-05-26T23:29Z
Review CI: fork `claude-review` workflow, run `26480520703` → completed / success

## Reviewers
- claude[bot] — 2 inline comments, state: COMMENTED

## Key context — stale fork base
Fork `main` (`284872a`) is **behind canonical `main` (`ccf0366`)** by #116 + #117. Fork PR #6's
base is fork `main`, so its diff includes #116/#117 commits that are already merged on canonical
`main`. The W5a-4 branch was cut from canonical `main`, so against canonical `main` (`origin/main`)
the W5a-4 diff is ONLY `sync/presentation/*` + goldens + strings + docs. **Both findings below are
in files NOT touched by W5a-4** (`git diff origin/main..HEAD` confirms neither file appears) — they
are #117 code re-surfaced by the stale fork base.

## Findings

| # | Reviewer | File:Line | Bucket | In W5a-4 diff? | Disposition |
|---|---|---|---|---|---|
| EXT-001 | claude[bot] | `iosMain/.../upload/data/UploadBGTaskHandler.kt:252` | bugs/correctness | **No** (#117 code) | Out-of-scope for #118; VALID vs main → follow-up |
| EXT-002 | claude[bot] | `core/presentation/UploadErrorToUiText.kt:1` | architecture | **No** (#117 refactor) | Out-of-scope for #118; VALID vs main → follow-up |

### EXT-001 — `runCatching` swallows `CancellationException` (iOS BGTask)
`UploadBGTaskHandler` wraps the `suspend` `pendingUploadDao.setLastErrorCode(...)` in
`runCatching { }.onFailure { logger.warn(...) }`. When the BGTask expiration handler calls
`scope.cancel()`, the `CancellationException` from that DAO suspend point is swallowed instead of
propagating, so the coroutine keeps running `IosUploadTerminalEventBus.emit(...)` in a cancelled
scope rather than unwinding. The same PR (#117) already applies the correct
`catch (e: CancellationException) { throw e } catch (e: Throwable) { logger.warn(...) }` pattern in
the reschedule block ~20 lines below — so this is an inconsistency, and a real structured-concurrency
bug. **Valid.** Landed via #117 (already on `main`).

### EXT-002 — `core.presentation` imports `upload.domain` (dependency inversion)
#117 moved `UploadErrorToUiText.kt` to `core.presentation` to fix a `sync.presentation →
upload.presentation` cross-feature import — but `core.presentation` now imports
`upload.domain.UploadError`, i.e. a CORE module depending on a FEATURE (inverts the CLAUDE.md
dependency direction). The file holds two functions with different needs:
- `uploadErrorCodeToUiText(code: String?)` — plain-string mapping, NO feature import → correctly belongs in `core.presentation`.
- `UploadError.toUploadUiText()` — extension on the feature type, needs the import → should live in `upload.presentation`.
Splitting the file resolves both the original cross-feature import AND the new inversion.
`SyncViewModel` (and W5a-4) only use the string-based `uploadErrorCodeToUiText`, so they stay on
`core.presentation` unaffected. **Valid + clean.** Landed via #117 (already on `main`).

## Dropped / Escalated / Rejected
- Dropped: none.
- Escalated (ambiguous): none.
- Rejected (unsafe markers): none.

## Decision
- **W5a-4 (#118): actionable-critical IN-SCOPE count = 0 → CLEAR.** No fix-loop-1b on the W5a-4
  branch; neither finding is in its diff. W5a-4 proceeds (already Phase-7 CLEAR).
- **Follow-up (against `main`, from #117):** EXT-001 (iOS cancellation) + EXT-002 (core→feature
  import split) are both valid and should be fixed in a small dedicated follow-up PR (or filed as
  issues). They are NOT W5a-4's responsibility.
- **Hygiene:** realign fork `main` to canonical `main` (`ccf0366`) so future fork PRs diff only their
  own changes and stop re-surfacing merged code.
