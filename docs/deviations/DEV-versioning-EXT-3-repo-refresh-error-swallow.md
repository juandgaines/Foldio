# DEV-versioning-EXT-3 — Initial-fetch errors are not surfaced to the Versions screen

| Field | Value |
|---|---|
| Feature | File Versioning (AC-005) |
| Severity | Architecture gap / non-blocking for v1 |
| Status | Accepted (stop-gap) — full fix tracked as follow-up |
| Affected ACs | REL-003 (partial — manual retry still works) |
| Phase 6d fix-loop | EXT-3 |

## Deviation

`VersionRepositoryImpl.observeVersions(fileId)` fires
`applicationScope.launch { refreshVersions(fileId) }` from its `onStart` operator.
The launch ignores the `Result<…>` returned by `refreshVersions` — any
network / serialization / 5xx error during the initial revalidation is
silently swallowed at the repository boundary.

Before EXT-3, the `FileVersionsViewModel` worked around this by calling
`refresh(showSnackbarOnFailure = false)` from inside `observeVersions()` so
the VM had its own copy of the error to project into `errorBanner` /
`errorFullScreen`. That gave the screen its inline-card / full-screen-error
states for REL-003 — at the cost of firing **two concurrent
`GET /content-items/{fileId}/versions`** requests on every screen open,
racing the same `versionDao.replaceFor` write.

The Phase 6c external review (claude-review on fork PR #23) flagged the
duplicate request as a bug. The Phase 6d fix removes the VM-side
priming `refresh(...)` call. As a side effect, the screen no longer
shows `errorBanner` or `errorFullScreen` on **initial-fetch failure**
unless the user taps Retry on the inline error card (which still wires
through `FileVersionsAction.Refresh` and the VM's `refresh(...)` method —
that path is unchanged).

## Why the stop-gap

The architecturally correct fix is to expose refresh errors through
`VersionRepository.observeVersions` — either by changing its signature to
`Flow<Result<List<Version>, DataError>>` or by exposing a sibling
`refreshState: StateFlow<Result<Unit, DataError>>`. Both options ripple
through:

- The DAO-backed `observeVersions` flow shape
- All four tests under `VersionRepositoryImplTest`
- Fake implementations in `FileVersionsViewModelTest`, `FileVersionsViewModel`
  shadow tests, and any future versioning consumers
- Documentation (`docs/spec-sections/005-file-versioning-spec.md` REL-003
  language)

That is out of scope for a Phase 6d fix-loop, which is presentation-only
per the kmp-feature-pipeline contract. Track as a follow-up.

## Trade-off accepted

- **What still works:** offline banner, cached-data display, manual Retry
  from the inline error card (taps `FileVersionsAction.Refresh` → VM's
  `refresh(showSnackbarOnFailure = false)` → result projected into
  `errorBanner` / `errorFullScreen` via the existing branch).
- **What does NOT work post-EXT-3:** automatic `errorBanner` / `errorFullScreen`
  on **initial-fetch failure** when the user opens the screen and the network
  request fails. The repo refreshes silently and the user sees an empty list
  (if no cache) or stale rows (if cached) with no inline error indicator.
  Connecting back online or pulling-to-refresh still re-fetches and clears
  the empty / stale state.
- This is a regression from REL-003 (the spec calls for surfacing
  refresh failures inline with cached rows), but the alternative — keeping
  the duplicate concurrent request — is worse: every screen open hammers
  the backend twice and races the local DAO write.

## Reconciliation

Follow-up: introduce a refresh-error surface on `VersionRepository`. Recommended
shape:

```kotlin
interface VersionRepository {
    fun observeVersions(fileId: String): Flow<List<Version>>
    fun observeRefreshState(fileId: String): StateFlow<Result<Unit, DataError>?>
    // ...
}
```

Then `FileVersionsViewModel` combines both flows and projects the latest
`refreshState` failure into `errorBanner` / `errorFullScreen` without
dispatching a second `GET`.

## Related
- PR #157 (upstream) / fork PR #23 — Phase 6d fix-loop-1b
- `docs/reviews/versioning-external-review.md` — EXT-3 classification
- `feedback_durable_feed_pure_projection` — same shape of "let the durable
  source be the single source of truth" pattern that motivated W5a-3's
  aggregator refactor
