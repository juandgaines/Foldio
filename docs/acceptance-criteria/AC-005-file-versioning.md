# Feature: File Versioning
## Primary Spec: docs/spec-sections/005-file-versioning-spec.md
## Related Specs:
- docs/backend-api/06-versions.md (6 endpoints — list, download-url, restore, pin/unpin, delete, cleanup)
- docs/spec-sections/006-multi-device-sync-spec.md §6.4 (SSE ITEM_UPDATED propagation)
- docs/spec-sections/008-offline-access-spec.md §8.2–8.3 (offline read / write-gating)
- docs/spec-sections/013-performance-spec.md §13.2 (jank-free lists, non-blocking UI)
- docs/spec-sections/014-reliability-spec.md §14.2–14.3 (last known state, actionable failure)
- docs/spec-sections/015-security-spec.md §15.2–15.3 (encryption at rest, master key stays in vault)
- docs/spec-sections/016-data-durability-spec.md §16.2–16.3 (no silent deletion, user-initiated only)
- docs/plans/file-versioning.md (feature plan + endpoint→method map)

> Wave: file-versioning (feature branch — depends on Track 1 PR #156 `FileRepository.refreshItem`
> being merged before implementation begins)
>
> Figma references: `version-row` 1819:11221 · `version-actions-sheet` 1819:11261 ·
> `version-cell` 1535:8723 (all flagged NEW in `docs/design-cache/ds-components-summary.md`).
> Designer must fetch these frames via MCP and write `docs/design-cache/versioning.md` before
> Phase 3 CODE begins.

---

## Acceptance Criteria

### Functional Requirements — Version Creation

- [ ] [AC-005-001] Uploading a new file to a path that already has an existing file creates a new version entry rather than silently replacing the previous content — the previous version is accessible in the history immediately after the upload completes. — `005-file-versioning-spec.md §5.2`, `005-file-versioning-spec.md §5.3 "Version creation"` | unit-testable (repository test: upload triggers list size +1 and old version still present)

- [ ] [AC-005-002] After a new version is uploaded, the version list returned by `GET /content-items/{fileId}/versions` shows the new entry at the top (newest-first order) with `isCurrent = true`, while the previously-current version row changes to `isCurrent = false`. — `005-file-versioning-spec.md §5.3`, `06-versions.md GET /versions response shape` | unit-testable (repository mapper test: `isCurrent` flag moves correctly)

---

### Functional Requirements — Version List (Browse)

- [ ] [AC-005-003] The version history screen for a file is reachable from the file actions sheet via a "Versions" entry; tapping it navigates to `FileVersionsRoute(fileId, fileName)`. — `005-file-versioning-spec.md §5.3 "Browse version history"`, `docs/plans/file-versioning.md §navigation` | unit-testable (navigation test: actions-sheet Versions tap emits correct route)

- [ ] [AC-005-004] The version list is sorted newest-first (`createdAt` descending) and the row with `isCurrent = true` always appears at position 0. — `005-file-versioning-spec.md §5.2 ("view the full version history")`, `06-versions.md FileVersionDto.createdAt` | unit-testable (ViewModel / mapper test: ordering contract)

- [ ] [AC-005-005] Each version row displays the following fields, all sourced from `FileVersionDto`: upload timestamp (`createdAt`), plaintext file size (`plaintextSize` — not the encrypted-envelope `sizeBytes`), and the originating device name (`deviceName`). — `005-file-versioning-spec.md §5.2 ("timestamp, file size, and originating device per version")`, `06-versions.md §FileVersionDto` | unit-testable (ViewModel state test: row model carries all three fields)
  > Note: `deviceName` is `String?` in the DTO. When `null`, the row must render a fallback string (e.g., "Unknown device") — it must not display an empty or blank label.

- [ ] [AC-005-006] Each version row displays a pin indicator when `isPinned = true` and no pin indicator when `isPinned = false`. — `005-file-versioning-spec.md §5.3 "Pin and delete"`, Figma `version-row` 1819:11221 | visual

- [ ] [AC-005-007] Each version row displays a "current" indicator (badge or label) when `isCurrent = true`. — `005-file-versioning-spec.md §5.3`, Figma `version-row` 1819:11221 | visual

- [ ] [AC-005-008] The version list is backed by a Room-cached local store; opening the list while offline renders the last-fetched set of version rows without a network call. — `005-file-versioning-spec.md §5.2`, `008-offline-access-spec.md §8.2`, `014-reliability-spec.md §14.2` | unit-testable (offline-state test: Room returns cached list, network not called)

- [ ] [AC-005-009] `GET /content-items/{fileId}/versions` is paginated (`page`, `limit`). When `hasMore = true`, the list supports loading subsequent pages by scrolling to the bottom, and the new page is appended without list reset or blank-screen flash. — `06-versions.md GET /versions query params`, `013-performance-spec.md §13.3 "Pagination"` | unit-testable (paging test: second-page load appends rows)

---

### Functional Requirements — Preview of a Past Version

- [ ] [AC-005-010] Tapping a version row that is NOT the current version opens the file in a read-only preview mode using the existing decrypt-on-access path (ADR-019/ADR-020). The preview UI must not offer an edit or save action. — `005-file-versioning-spec.md §5.2 ("preview any past version before deciding to restore")`, `005-file-versioning-spec.md §5.3 "Preview and restore"` | unit-testable (navigation test: past-version tap → read-only viewer, no edit affordance)

- [ ] [AC-005-011] Previewing a past version calls `GET /content-items/{fileId}/versions/{versionId}/download-url` to obtain a presigned URL (TTL 15 min), then downloads and decrypts using `plaintextSize`, `chunkSize`, and `chunkCount` from `FileVersionDto` to compute Range offsets — it does NOT reuse the current-version download path. — `06-versions.md GET /download-url`, `005-file-versioning-spec.md §5.4 "API Endpoints"` | unit-testable (repository test: correct endpoint called, chunk params used)

- [ ] [AC-005-012] The master key never leaves the vault during preview decryption — decryption happens in the client using the locally unwrapped key; the presigned URL ciphertext bytes are never stored in cleartext on disk. — `015-security-spec.md §15.3`, `CLAUDE.md §Security` | code review (no cleartext write path; Keystore/Keychain access only via vault abstraction)

- [ ] [AC-005-013] If the presigned URL has expired (TTL 15 min), the client silently re-fetches a fresh URL via `GET /download-url` and retries the download once before surfacing an error to the user. — `06-versions.md §download-url TTL`, `014-reliability-spec.md §14.3` | unit-testable (repository test: 403 on S3 → re-fetch URL → retry download)

---

### Functional Requirements — Restore

- [ ] [AC-005-014] Restoring a past version calls `POST /content-items/{fileId}/versions/{versionId}/restore` and on `200 OK` creates a **new** version entry at the top of the list — the previously-restored version remains intact in the history (copy-on-restore semantics; no intermediate version is deleted). — `005-file-versioning-spec.md §5.2 ("restoring creates a new version entry and does not remove any intermediate versions")`, `005-file-versioning-spec.md §5.3 "Preview and restore"`, `06-versions.md POST /restore` | unit-testable (repository test: history size +1, source version still present)

- [ ] [AC-005-015] After a successful restore, the version list updates to show the new entry at position 0 with `isCurrent = true`. The previously-current version row moves to `isCurrent = false`. — `06-versions.md RestoreVersionDto.newVersionId`, `005-file-versioning-spec.md §5.3` | unit-testable (ViewModel state test: list head is the new version)

- [ ] [AC-005-016] Restore triggers a server-side `ITEM_UPDATED` SSE event. On device A, after a successful restore response, `FileRepository.refreshItem(fileId)` is called so the file row in the browser updates its metadata (size, version number) in-place without a full list reload. — `06-versions.md "SSE event: ITEM_UPDATED"`, `docs/plans/file-versioning.md §Dependency on Track 1` | unit-testable (integration test: restore response → refreshItem called exactly once)

- [ ] [AC-005-017] On device B, when the `ITEM_UPDATED` SSE event for the restored file arrives, the version list for that file (if open) refreshes to show the new top entry. — `006-multi-device-sync-spec.md §6.4`, `005-file-versioning-spec.md §5.3 multi-device note` | unit-testable (SSE integration test: ITEM_UPDATED event → list re-fetched)

---

### Functional Requirements — Pin and Unpin

- [ ] [AC-005-018] Pinning a version calls `PATCH /content-items/{fileId}/versions/{versionId}` with `{ "isPinned": true }` and on `200 OK` updates the local Room row so the pin indicator appears immediately without a full list reload. — `005-file-versioning-spec.md §5.3 "Pin and delete"`, `06-versions.md PATCH /versions/{vId}` | unit-testable (repository test: optimistic Room update, pin indicator visible before next full fetch)

- [ ] [AC-005-019] Unpinning a version calls `PATCH /content-items/{fileId}/versions/{versionId}` with `{ "isPinned": false }` and on `200 OK` removes the pin indicator from the row. — `06-versions.md PATCH /versions/{vId}` | unit-testable

- [ ] [AC-005-020] A pin/unpin action on device A propagates to device B via the SSE `ITEM_UPDATED` event within one SSE round-trip — the version list on device B reflects the updated `isPinned` state without manual refresh. — `005-file-versioning-spec.md §5.2`, `006-multi-device-sync-spec.md §6.4`, `docs/plans/file-versioning.md §Acceptance "Multi-device"` | unit-testable (SSE integration test: pin event on device A → ITEM_UPDATED arrives → device B list updated)

- [ ] [AC-005-021] A pinned version is never deleted by the bulk cleanup operation — `POST /content-items/{fileId}/versions/cleanup` leaves pinned versions intact (enforced server-side; client confirms the post-cleanup list still contains pinned rows). — `005-file-versioning-spec.md §5.2`, `06-versions.md POST /cleanup`, `016-data-durability-spec.md §16.2` | unit-testable (repository test: pinned version present after cleanup call)

---

### Functional Requirements — Delete (Single Version)

- [ ] [AC-005-022] Deleting an unpinned, non-current version calls `DELETE /content-items/{fileId}/versions/{versionId}` and on `204 No Content` removes only that row from the local list — all other version rows remain intact. — `005-file-versioning-spec.md §5.3 "Pin and delete"`, `06-versions.md DELETE /versions/{vId}` | unit-testable (repository test: list size -1, remaining rows unchanged)

- [ ] [AC-005-023] Attempting to delete the current version (`isCurrent = true`) is blocked in the UI before any network call is made; a clear explanatory message is shown (e.g., "The current version cannot be deleted — upload a new version or restore a previous one to replace it"). The `DELETE` endpoint is never called for a current version. — `005-file-versioning-spec.md §5.3 "Deletion restrictions"`, `06-versions.md DELETE constraints: 409 VERSION_IS_CURRENT` | unit-testable (ViewModel test: delete action on isCurrent row → error state, no API call)

- [ ] [AC-005-024] Attempting to delete a pinned version (`isPinned = true`) is blocked in the UI before any network call with a clear message explaining it must be unpinned first (e.g., "Unpin this version before deleting it"). The `DELETE` endpoint is never called for a pinned version. — `005-file-versioning-spec.md §5.3 "Deletion restrictions"`, `06-versions.md DELETE constraints: 409 VERSION_IS_PINNED` | unit-testable (ViewModel test: delete action on isPinned row → error state, no API call)

- [ ] [AC-005-025] If the server returns `409 VERSION_IS_CURRENT` or `409 VERSION_IS_PINNED` (defensive — the client should have blocked before calling), the error is mapped to a user-readable message and the version list is not modified. — `06-versions.md §Errors`, `014-reliability-spec.md §14.3` | unit-testable (repository error-path test)

---

### Functional Requirements — Bulk Cleanup

- [ ] [AC-005-026] The version history screen exposes a "Cleanup" action (e.g., overflow menu or destructive button) that, when tapped, shows a confirmation dialog before any network call is made — the confirmation must clearly communicate that all non-current, non-pinned versions will be permanently deleted. — `005-file-versioning-spec.md §5.3 "Bulk cleanup"`, `005-file-versioning-spec.md §5.4 "The UI must show a confirmation dialog"`, `016-data-durability-spec.md §16.2` | unit-testable (ViewModel test: cleanup action → confirmation dialog event emitted, no API call until confirmed)

- [ ] [AC-005-027] After the user confirms cleanup, `POST /content-items/{fileId}/versions/cleanup` is called. On `200 OK`, the version list retains only the current version row and any pinned version rows; all other rows are removed from the local list. — `005-file-versioning-spec.md §5.3 "Bulk cleanup"`, `06-versions.md POST /cleanup` | unit-testable (repository test: post-cleanup list = current + pinned only)

- [ ] [AC-005-028] After a successful cleanup, a snackbar is shown with the count of deleted versions, using `BulkCleanupDto.deletedCount` from the server response (e.g., "5 versions deleted"). — `005-file-versioning-spec.md §5.3 "The UI reports how many versions were deleted"`, `06-versions.md BulkCleanupDto` | unit-testable (ViewModel one-time event test: snackbar event carries correct count)

- [ ] [AC-005-029] If the user dismisses the cleanup confirmation dialog without confirming, no network call is made and the version list is unchanged. — `005-file-versioning-spec.md §5.3 "A confirmation dialog is shown before the cleanup executes"` | unit-testable (ViewModel test: cancel dialog → no API call, state unchanged)

---

### Cross-Cutting: Reliability

- [ ] [REL-001] The version list is never blank for a file whose history was previously loaded — the Room-backed cache is shown immediately on screen entry, even before the network revalidation completes. — `014-reliability-spec.md §14.2 ("always display the most recently available data")`, `CLAUDE.md §Reliability` | unit-testable (cold-start offline test: cached rows render on first frame)

- [ ] [REL-002] Pin/unpin/restore SSE events (`ITEM_UPDATED`) trigger an automatic refresh of the version list for the affected file — the user does not need to pull-to-refresh or navigate away to see the updated state on a multi-device scenario. — `014-reliability-spec.md §14.2`, `006-multi-device-sync-spec.md §6.4` | unit-testable (SSE mock test: ITEM_UPDATED for file → version list reloaded)

- [ ] [REL-003] If `GET /content-items/{fileId}/versions` fails (network error, 5xx), the error is surfaced with an actionable recovery option (e.g., "Retry" button) — the screen is never blank and the last-cached list remains visible. — `014-reliability-spec.md §14.2`, `CLAUDE.md §Reliability` | unit-testable (error-state test: network error → cached list + error banner visible)

- [ ] [REL-004] If restore, pin/unpin, or delete fails (network error), the optimistic local update (if any) is rolled back and the user sees an error message — the version list returns to the pre-action state. — `014-reliability-spec.md §14.3 ("surface failures with actionable recovery")` | unit-testable (repository test: API error → Room row reverted)

---

### Cross-Cutting: Security

- [ ] [SEC-001] Locally cached version ciphertext files (downloaded for preview) are stored under the app's encrypted file store (same path as the primary decrypt-on-access cache — ADR-019) and are never written as plaintext to any publicly readable directory. — `015-security-spec.md §15.3 ("cached file shows only encrypted bytes")`, `CLAUDE.md §Security` | code review + device verification (`adb exec-out run-as` xxd probe shows non-printable bytes)

- [ ] [SEC-002] The master key is unwrapped from the vault (Keystore on Android, Keychain on iOS) inside the decryption boundary — it is never stored in a ViewModel field, passed through navigation arguments, or logged. — `015-security-spec.md §15.2`, `CLAUDE.md §Security`, ADR-011 | code review

- [ ] [SEC-003] Presigned S3 URLs obtained from `GET /download-url` are used for the single download operation and then discarded — they are never persisted to Room, SharedPreferences, or any disk location. — `015-security-spec.md §15.2`, `06-versions.md §download-url TTL` | code review

- [ ] [SEC-004] No version-specific credential, infrastructure secret, or S3 signing key is present in any outgoing request from the client — only the user's session `Authorization: Bearer` header appears in API calls to `/api/v1/content-items/...`. — `015-security-spec.md §15.3 "Credential isolation"` | code review (network interceptor inspection)

---

### Cross-Cutting: Offline

- [ ] [OFF-001] The version list (Room-backed) remains readable while offline — navigating to the version history screen shows the cached list without an error or blank screen. — `008-offline-access-spec.md §8.3`, `CLAUDE.md §Offline` | unit-testable (offline test: Room serves list, no network call made)

- [ ] [OFF-002] All write actions — restore, pin/unpin, single-version delete, bulk cleanup — are visually disabled (not merely post-tap warning) when the device is offline, with a clear message explaining that connectivity is required. — `008-offline-access-spec.md §8.2 ("Write actions must be made unavailable, not merely display a warning")`, `CLAUDE.md §Offline` | unit-testable (offline ViewModel test: action buttons report disabled state; no API call fires on attempted tap)

- [ ] [OFF-003] Previewing a version that was previously downloaded and cached locally remains available offline without re-fetching the presigned URL. If the version bytes are not cached locally, the preview action is blocked offline with a clear message ("Download required to preview while offline"). — `008-offline-access-spec.md §8.3`, `CLAUDE.md §Offline` | unit-testable (offline test: cached bytes → preview opens; uncached bytes → blocked with message)

- [ ] [OFF-004] When connectivity is restored, all write actions (restore, pin/unpin, delete, cleanup) become available again automatically — no app restart required. — `008-offline-access-spec.md §8.3 "Return to online"` | unit-testable (connectivity-change test: offline → online → action buttons enabled)

---

### Cross-Cutting: Data Durability

- [ ] [DUR-001] Version history is exclusively managed server-side — no client process ever silently deletes a version record. Local cache eviction (storage management) removes locally cached ciphertext bytes only; the Room version record (`VersionEntity`) is retained so the version can be re-downloaded on demand. — `016-data-durability-spec.md §16.2`, `005-file-versioning-spec.md §5.2 ("manual deletion is the only mechanism by which a version is permanently removed")`, `CLAUDE.md §Data Durability` | unit-testable (eviction test: bytes purged → VersionEntity row still present, re-download succeeds)

- [ ] [DUR-002] The `DELETE /content-items/{fileId}/versions/{versionId}` endpoint is called only as a result of an explicit user action (single-delete or confirmed bulk cleanup). No background process, sync handler, or error-recovery path ever calls it unilaterally. — `016-data-durability-spec.md §16.2`, `005-file-versioning-spec.md §5.4 "Cleanup Endpoint"` | code review (grep: only user-action paths invoke delete/cleanup endpoints)

- [ ] [DUR-003] A restore operation never removes any intermediate version — the `POST /restore` response (`RestoreVersionDto.newVersionId`) adds one row to the history; `GET /versions` after restore returns `previousCount + 1` rows, with all prior versions intact. — `005-file-versioning-spec.md §5.3 "All intermediate versions remain intact after a restore"`, `06-versions.md POST /restore "copy-on-restore semantics"` | unit-testable (integration test: restore → version count verified)

- [ ] [DUR-004] The bulk cleanup confirmation dialog copy explicitly communicates that the action is irreversible, so users make an informed choice before permanent deletion. — `005-file-versioning-spec.md §5.4 "operation is irreversible"`, `016-data-durability-spec.md §16.2` | code review (string resource reviewed for clarity)

---

### Cross-Cutting: Performance

- [ ] [PERF-001] The version list renders jank-free with 100+ version rows on a mid-range device — rows are laid out in a `LazyColumn` keyed on `versionId` so only changed rows recompose. — `013-performance-spec.md §13.2 ("smooth and jank-free")`, `CLAUDE.md §Performance` | visual (device scroll test with 100+ rows)

- [ ] [PERF-002] Pin/unpin applies an optimistic Room update before the network response returns — the pin indicator toggles immediately on tap with no perceptible delay; the UI does not wait for the `PATCH` response to update the row. — `013-performance-spec.md §13.2`, `CLAUDE.md §Performance` | unit-testable (ViewModel test: pin action → immediate state change, PATCH called in background)

- [ ] [PERF-003] The presigned URL fetch and ciphertext download for a past-version preview happen off the main thread (dispatched to an IO dispatcher) — the UI remains fully responsive while downloading. — `013-performance-spec.md §13.2 ("All processing that could cause delay must happen in the background")`, `CLAUDE.md §Performance` | code review (no `Dispatchers.Main` blocking call in download path)

- [ ] [PERF-004] Pagination for the version list loads the first page immediately on screen entry. If `hasMore = true`, the next page is fetched only when the user scrolls near the end of the current page — no eager pre-fetch of all pages. — `013-performance-spec.md §13.3 "Pagination"`, `06-versions.md GET /versions page + hasMore` | unit-testable (paging test: second page not fetched until scroll trigger)

---

## Platform-Specific Requirements

### Android

- [ ] [AND-001] All versioning domain, data, and presentation code lives in `commonMain`. No `androidMain` actual is required unless a platform-specific UI affordance surfaces (e.g., a Bitmap thumbnail strip). If an `androidMain` actual is introduced, an equivalent `iosMain` actual ships in the same PR per the Android/iOS parity rule. — `docs/plans/file-versioning.md §Parity`, `CLAUDE.md §Module Structure` | build-testable (`./gradlew :composeApp:assembleDebug`)

- [ ] [AND-002] Local ciphertext files for past-version preview are stored under `context.filesDir` (not `cacheDir`) so the OS does not reclaim them mid-preview. — `feedback_persistent_temp_store_for_workers.md` pattern, `015-security-spec.md §15.3` | code review

- [ ] [AND-003] The version list screen compiles and runs on Android API 29+ (minSdk 29) — no API-level-specific code branches are introduced unless guarded by `Build.VERSION.SDK_INT` checks. — `CLAUDE.md §Key Configuration` | build-testable

### iOS

- [ ] [IOS-001] Local ciphertext files for past-version preview are stored under `NSDocumentDirectory` (not `NSTemporaryDirectory`) to survive OS reclamation during a long preview session. — `feedback_persistent_temp_store_for_workers.md` pattern, ADR-013 | code review

- [ ] [IOS-002] The versioning feature compiles for the iOS target (`iosArm64` + `iosSimulatorArm64`). The Xcode project requires no new CocoaPods or framework additions — all logic is KMP commonMain. — `docs/plans/file-versioning.md §Parity` | build-testable (`./gradlew :composeApp:compileKotlinIosSimulatorArm64`)

---

## Edge Cases & Error Paths

- [ ] [ERR-001] When `deviceName` is `null` in `FileVersionDto` (the uploading device did not report a name), the version row renders a stable fallback string (e.g., "Unknown device") — it does not display an empty label or crash. — `06-versions.md FileVersionDto.deviceName: String?` | unit-testable

- [ ] [ERR-002] When `plaintextSize` is 0 (edge case: empty file version), the version row renders "0 B" or equivalent — no division-by-zero or formatting crash. — `06-versions.md FileVersionDto.plaintextSize` | unit-testable

- [ ] [ERR-003] If `GET /download-url` returns `404 FILE_NOT_FOUND` (version deleted between list-fetch and preview tap), the preview action surfaces an error message ("This version is no longer available") and the version row is removed from the local list. — `06-versions.md §Errors`, `014-reliability-spec.md §14.3` | unit-testable

- [ ] [ERR-004] If `POST /restore` returns a network error (5xx or timeout), the ViewModel shows a snackbar error and does NOT add a ghost entry to the local version list — the list remains at its pre-restore state. — `014-reliability-spec.md §14.3` | unit-testable

- [ ] [ERR-005] If `POST /cleanup` returns a server error, no version rows are removed from the local list — the cleanup is treated as a no-op and the error is surfaced to the user. — `014-reliability-spec.md §14.3` | unit-testable

- [ ] [ERR-006] If the version list is loading (first fetch) and the user navigates away, the in-flight coroutine is cancelled and no orphaned collectors remain active. — `CLAUDE.md §Architecture` | unit-testable (ViewModel cancellation test)

- [ ] [ERR-007] Rapid tapping the pin button multiple times dispatches only one in-flight `PATCH` at a time — the ViewModel debounces or guards subsequent taps until the first request settles, preventing duplicate `isPinned` flips. — `013-performance-spec.md §13.2` | unit-testable (ViewModel test: rapid pin taps → single API call)

- [ ] [ERR-008] An `ITEM_UPDATED` SSE event for a file whose version history screen is NOT currently open does not trigger a network call for version history — the refresh is only triggered when the versions screen is active (subscribed). — `014-reliability-spec.md §14.2` | unit-testable (ViewModel lifecycle test: SSE arrives while screen destroyed → no fetch)

- [ ] [ERR-009] When both `isCurrent = true` and `isPinned = true` appear on the same row (edge case: user pinned a version and it is also the current one), the delete action is blocked with the "current version" message (current-version constraint takes precedence). — `06-versions.md DELETE constraints`, `005-file-versioning-spec.md §5.3 "Deletion restrictions"` | unit-testable

---

## Out-of-Scope Guards

The following capabilities are explicitly out of scope per `005-file-versioning-spec.md §5.1`. The acceptance-verifier confirms their **absence** — if any of these appear in the implementation, it is a scope violation.

| Guard | Spec reference | Belongs to |
|---|---|---|
| [OOS-001] Diff view between two versions (no side-by-side or inline diff UI) | `005-file-versioning-spec.md §5.1 "Out of scope: Diff views between versions"` | Future / not planned |
| [OOS-002] Automatic merge of conflicting file contents (no auto-merge logic triggered by version history) | `005-file-versioning-spec.md §5.1 "Out of scope: Automatic merging of conflicting file contents"` | Conflict resolution spec §7 |
| [OOS-003] Migration of the past-version preview path to `ViewCacheStore` (ADR-022) | `docs/plans/file-versioning.md §Out of scope "ViewCacheStore migration"` | When ADR-022 lands |
| [OOS-004] `/fork` endpoint (removed in spec 015 per per-chunk AAD binding) — client must NOT call this endpoint | `06-versions.md §What happened to /fork?`, `005-file-versioning-spec.md §5.4` | Removed — use KEEP_BOTH flow |

---

## DS Component Pre-flight

These DS atoms are new (flagged NEW in `docs/design-cache/ds-components-summary.md`) and must be implemented in this PR. Designer must fetch Figma screenshots for all three nodes before Phase 3 CODE begins.

- [ ] [DS-001] `FoldioVersionRow` (Figma `version-row` 1819:11221) — displays `createdAt`, `plaintextSize`, `deviceName`; pin indicator variant; "current" badge variant; action affordances (pin/unpin, delete, restore, preview). Designer must confirm all state variants exist in the Figma node. | visual + code review

- [ ] [DS-002] `FoldioVersionActionsSheet` (Figma `version-actions-sheet` 1819:11261) — bottom sheet with version-specific actions (Restore, Pin/Unpin, Preview, Delete). Must follow the existing `FileContextSheet` bottom-sheet pattern. | visual + code review

- [ ] [DS-003] `FoldioVersionCell` (Figma `version-cell` 1535:8723) — inline cell variant used inside `FoldioVersionRow`. Designer must confirm the Figma node covers both pinned and unpinned states. | visual + code review

---

## Ambiguous Items Summary

| ID | Item | Resolution needed | Blocking? |
|----|------|-------------------|-----------|
| AC-005-005 | `deviceName: String?` fallback label | Confirm copy with product; "Unknown device" is the recommended default | LOW |
| AC-005-011 | Expired presigned URL retry: silent 1-retry vs user-visible error | Confirm max-retry budget with product; one silent retry recommended | LOW |
| AC-005-003 | "Versions" entry position in the file actions sheet (slot order may clash with planned conflict-resolution "Version history" entry in spec §7) | Cross-reference `007-conflict-resolution-spec.md` action-sheet ordering before implementation | MEDIUM |
| DS-001/002/003 | All three DS atoms are NEW — no Figma screenshot in design cache yet | Designer must produce `docs/design-cache/versioning.md` before Phase 3 | YES — blocks presentation-dev |

---

## Coverage Map

| AC range | Requirement area | Primary owner layer | Supporting layers |
|---|---|---|---|
| AC-005-001–002 | Version creation | data (VersionRepositoryImpl) | domain (Version model) |
| AC-005-003 | Navigation entry point | presentation (FileContextSheet) | navigation (HomeNavGraph) |
| AC-005-004–009 | Version list browse + pagination | data (VersionRepositoryImpl + VersionDao) | presentation (FileVersionsViewModel + FileVersionsScreen), domain (VersionRepository) |
| AC-005-010–013 | Past-version preview | data (VersionRepositoryImpl, decrypt path) | presentation (viewer nav), platform (Keystore/Keychain via vault) |
| AC-005-014–017 | Restore (copy-on-restore + SSE) | data (VersionRepositoryImpl) | presentation (FileVersionsViewModel), domain |
| AC-005-018–021 | Pin / unpin | data (VersionRepositoryImpl + VersionDao) | presentation (FileVersionsViewModel), DS (FoldioVersionRow pin indicator) |
| AC-005-022–025 | Single-version delete | data (VersionRepositoryImpl) | presentation (FileVersionsViewModel — pre-flight guards), domain |
| AC-005-026–029 | Bulk cleanup | presentation (FileVersionsViewModel — dialog + snackbar) | data (VersionRepositoryImpl) |
| REL-001–004 | Reliability cross-cuts | data (Room cache + error handling) | presentation (ViewModel error states) |
| SEC-001–004 | Security cross-cuts | platform (Keystore/Keychain vault, ADR-011) | data (no plaintext write paths) |
| OFF-001–004 | Offline cross-cuts | presentation (action gating) | data (Room offline read) |
| DUR-001–004 | Data durability cross-cuts | data (no silent delete paths) | domain (delete only on explicit user action) |
| PERF-001–004 | Performance cross-cuts | presentation (LazyColumn keys, optimistic UI) | data (IO dispatcher dispatch) |
| AND-001–003 / IOS-001–002 | Platform parity | platform (androidMain / iosMain file paths) | data |
| DS-001–003 | New DS atoms | DS / presentation | designer (Figma) |
| OOS-001–004 | Explicit out-of-scope guards | — | acceptance-verifier confirms absence |
