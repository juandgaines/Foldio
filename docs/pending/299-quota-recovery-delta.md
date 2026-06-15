# Issue #299 — Quota-Exceeded Upload Recovery: Delta Acceptance Criteria

**Primary spec:** `docs/spec-sections/003-upload-download-spec.md` (§3.3 Storage full)
**Related specs:** `014-reliability-spec.md`, `docs/backend-api/04-upload-flow.md`, `05-sse-events.md`, `08-storage.md`, `09-errors.md`
**Plan:** `/Users/juandroiddev/.claude/plans/this-is-an-update-groovy-galaxy.md`

---

## 1. Additive Acceptance Criteria

### AC-Q: 409 Details Parsing

- [ ] [AC-Q001] When `POST /uploads/initiate` returns `409 STORAGE_QUOTA_EXCEEDED`, `UploadApiService.parseUploadErrorBody` reads the response `details` JSON object and extracts the five quota fields: `quotaBytes`, `storedBytes`, `reservedBytes`, `requestedBytes`, `reclaimableBytes`. All five are parsed into a `QuotaDetails` domain model; missing fields default to `0` (not crash). — plan §Slice 1 / `UploadApiService.kt:328`

- [ ] [AC-Q002] `UploadErrorCode.StorageQuotaExceeded` is changed from `data object` to `data class(details: QuotaDetails?)` so it carries the parsed details through the mapper chain. — plan §Slice 1

- [ ] [AC-Q003] `UploadMapper.toUploadError()` maps `UploadErrorCode.StorageQuotaExceeded(details)` → `UploadError.StorageQuotaExceeded(details)`. The `details` reference is forwarded without modification. — `UploadMapper.kt:46`

- [ ] [AC-Q004] `QuotaDetails.isGenuinelyFull` returns `true` if and only if `storedBytes >= quotaBytes`. — plan §Slice 1

- [ ] [AC-Q005] `QuotaDetails.isReclaimable` returns `true` if and only if `reclaimableBytes > 0`. — plan §Slice 1

- [ ] [AC-Q006] A MockEngine unit test (iOS-only `:composeApp:iosSimulatorArm64Test`) deserializes a literal `409 STORAGE_QUOTA_EXCEEDED` response body — copied from the backend-doc JSON shape — through the production `parseUploadErrorBody` and asserts that `UploadError.StorageQuotaExceeded(details)` is produced with all five `QuotaDetails` fields populated. — plan §Verification (wire-dto-drift memory)

- [ ] [AC-Q007] A second MockEngine test deserializes a `409 STORAGE_QUOTA_EXCEEDED` body where `details` is `null` (absent or malformed) and asserts `UploadError.StorageQuotaExceeded(details = null)` — no crash, no uncaught exception. — plan §Slice 1

---

### AC-Q: Full-vs-Reclaimable Branching

- [ ] [AC-Q008] When `QuotaDetails.isGenuinelyFull` is `true` (`storedBytes >= quotaBytes`), the "Storage full" dialog visually emphasises the **Free up space** CTA (primary button style, amber emphasis); the quota progress bar shows `storedBytes / quotaBytes`. — plan §Design item 1 / Figma `2652:14715`

- [ ] [AC-Q009] When `QuotaDetails.isGenuinelyFull` is `false` but `isReclaimable` is `true` (`reclaimableBytes > 0`), the dialog visually emphasises the **Review active uploads** CTA; the body text reads "Uploads still running on your other devices are holding it — cancel them or free up space, then try again." — plan §Design item 1

- [ ] [AC-Q010] Both CTAs (**Review active uploads** and **Free up space**) are always present regardless of which branch is active; only their visual weight changes. — plan §Design item 1

- [ ] [AC-Q011] The quota progress bar caption renders `"{storedBytes formatted} of {quotaBytes formatted} used"` (e.g. "9.8 GB of 10 GB used"). — plan §Design item 1 / Figma `2652:14715`

---

### AC-Q: "Storage Full" Dialog

- [ ] [AC-Q012] The `FoldioStorageFullDialog` composable is stateless; it accepts `QuotaDetails?`, `onReviewActiveUploads: () → Unit`, `onFreeUpSpace: () → Unit`, `onDismiss: () → Unit` parameters. — plan §Slice 3 / cross-cutting: no-state-in-DS-components memory

- [ ] [AC-Q013] The dialog displays a cloud-off icon in amber, title **Storage full**, and the contextual body text determined by the `isGenuinelyFull` / `isReclaimable` branch. — plan §Design item 1 / Figma `2652:14715`

- [ ] [AC-Q014] Tapping ✕ (close button) fires `onDismiss`; the dialog is removed from the composition and no upload error snackbar is shown in addition to it. — plan §Slice 3

- [ ] [AC-Q015] The dialog is triggered from `FileBrowserViewModel`'s upload-error handling path when `UploadError.StorageQuotaExceeded` is received, replacing the prior generic snackbar for this error. — plan §Slice 3 / `FileBrowserViewModel.kt:2265–2278`

- [ ] [AC-Q016] After the quota 409 is displayed in the dialog, the temp cipher blob is deleted (same terminal path as today — no `AWAITING_CONFLICT_RESOLUTION` state is created). — plan §Context "Retry = manual re-pick"

---

### AC-Q: "Active Uploads" Bottom Sheet

- [ ] [AC-Q017] Tapping **Review active uploads** in the "Storage full" dialog triggers `GET /uploads` (via `UploadRepository.listActiveUploads()`) and shows the `FoldioActiveUploadsSheet`. — plan §Slice 3 / Design item 2

- [ ] [AC-Q018] The sheet header reads **"Active uploads · N devices"** where N is the number of distinct `deviceName` values in the response; it includes a ✕ dismiss button. — plan §Design item 2 / Figma `2652:14715`

- [ ] [AC-Q019] Uploads returned from `GET /uploads` are grouped by `deviceName` in the sheet; each group row shows the device-kind icon, `deviceName`, the subtitle format `"{fileCount} files · {totalSize} · {progress|queued}"`, a small per-group progress bar, and a trailing ✕. — plan §Design item 2

- [ ] [AC-Q020] `progress` for a device group is derived as `floor((sum(lastSuccessfulChunk) / sum(totalChunks)) * 100)`; when `lastSuccessfulChunk` is `null` or `0` for all uploads in the group, the subtitle shows **queued** instead of a percent. — plan §Design (grouping + progress derivation)

- [ ] [AC-Q021] `totalSize` in the subtitle is the sum of `plaintextSize` across all uploads in the device group, formatted as a human-readable size string (e.g. "128 MB"). — plan §Design item 2

- [ ] [AC-Q022] `fileCount` in the subtitle is the count of upload rows in the device group. — plan §Design item 2

- [ ] [AC-Q023] While `GET /uploads` is in-flight, the sheet shows a loading state (shimmer or spinner); the ✕ remains tappable so the user can dismiss without waiting. — plan §Slice 3 / `isLoading` state flag

- [ ] [AC-Q024] If `GET /uploads` returns an empty list or all returned uploads belong to the requesting device (no other-device sessions), the sheet shows an appropriate empty-state message instead of a device group list. — plan §State model

- [ ] [AC-Q025] The footer of the sheet contains a destructive **Cancel all uploads** button. — plan §Design item 2

---

### AC-Q: Per-Device Cancel Confirm Dialog

- [ ] [AC-Q026] Tapping the trailing ✕ on a device group row in the sheet shows a confirm dialog titled **"Cancel upload on {deviceName}?"** with body "This upload ({n} files · {size}) will stop. You can start it again later from that device." — plan §Design item 3

- [ ] [AC-Q027] The confirm dialog has two actions: **Keep uploading** (dismiss, no action) and **Cancel upload** (destructive). — plan §Design item 3

- [ ] [AC-Q028] On **Cancel upload** confirmation, the ViewModel issues `DELETE /uploads/{id}` (via `cancelRemote`) for every upload in that device group in a loop; the row is removed from the sheet on success. — plan §Design item 3 / Slice 3

- [ ] [AC-Q029] Rows for which cancellation is in-flight enter a pending / disabled visual state (`pendingCancelDeviceIds` state flag); the ✕ button on the row is suppressed while pending. — plan §State: `pendingCancelDeviceIds`

---

### AC-Q: Cancel-All Confirm Dialog

- [ ] [AC-Q030] Tapping **Cancel all uploads** in the sheet footer shows a confirm dialog: **"Cancel all uploads?"** with body "N uploads on your other devices will stop. You can start them again later from those devices." — plan §Design item 4

- [ ] [AC-Q031] The confirm dialog has **Keep uploading** (dismiss) and **Cancel all** (destructive). — plan §Design item 4

- [ ] [AC-Q032] On **Cancel all** confirmation, the ViewModel loops `cancelRemote(uploadId)` for every upload in the full list (all device groups). The loop completes all iterations even if one `DELETE` call fails (individual failures are collected; the aggregate result determines the snackbar). — plan §Design item 4 / Slice 3

---

### AC-Q: Loop-DELETE Cancellation Logic

- [ ] [AC-Q033] `cancelRemote(uploadId)` is a thin wrapper over `UploadApiService.cancel(uploadId)` that does NOT touch local WorkManager state (it cancels remote sessions for OTHER devices, not local uploads). — plan §Slice 1 "cancelRemote repo method"

- [ ] [AC-Q034] If any individual `DELETE /uploads/{id}` call in the cancel-all loop returns a non-success result, the loop continues for remaining uploads. After all iterations complete, if ANY call failed, the error snackbar is shown; if ALL succeeded, the success snackbar is shown. — plan §Design item 4 / Slice 3

- [ ] [AC-Q035] If ALL `DELETE` calls in the cancel-all loop fail, the "Couldn't cancel uploads" error snackbar is shown and the sheet remains open. — plan §Design item 5

---

### AC-Q: Success/Error Snackbars

- [ ] [AC-Q036] After a successful cancel-all flow, the `FoldioActiveUploadsSheet` closes and a `FoldioSnackbarKind.SUCCESS` snackbar with text **"All active uploads cancelled"** is shown. — plan §Design item 5

- [ ] [AC-Q037] After a partial or total cancel failure, a `FoldioSnackbarKind.ERROR` snackbar with text **"Couldn't cancel uploads"** is shown. — plan §Design item 5 / Figma `2652:14768`

- [ ] [AC-Q038] Snackbars are routed via the existing `ObserveAsEvents` + `FoldioScaffold` `snackbarContent` path; the ViewModel emits `ShowSnackbar` events — it does not hold a reference to any View-side resource. — plan §Slice 3 / cross-cutting: ObserveAsEvents pattern

- [ ] [AC-Q039] All new string resources use bare `'` apostrophe syntax, not aapt2 `\'` escape, in `composeResources/strings.xml`. — CMP-resources memory

---

### AC-Q: `UPLOAD_CANCELLED` SSE — New Event Handling

- [ ] [AC-Q040] `SyncEventType` gains an `UPLOAD_CANCELLED` entry. `SyncEventType.fromWire("UPLOAD_CANCELLED")` returns the new entry, not `null`. — plan §Slice 2

- [ ] [AC-Q041] `SyncEvent.UploadCancelled(uploadId: String, parentId: String?, fileName: String, reason: UploadCancellationReason, eventId: String)` is added to the `SyncEvent` sealed interface. — plan §Slice 2

- [ ] [AC-Q042] `UploadCancellationReason` is an enum with at minimum `PARENT_DELETED` and `USER_CANCELLED` values. An unrecognised wire string for `reason` maps to `SyncEvent.Unknown` (not a crash). — plan §Slice 2 / `05-sse-events.md` "enum, additional causes can be added"

- [ ] [AC-Q043] `parseUploadCancelled()` in `SyncEventMapper` decodes the `UPLOAD_CANCELLED` event from the `typedPayload` field (preferred per UPG-R4-002) falling back to `payload` string. Fields: `uploadId`, `parentId` (nullable), `fileName`, `reason`. — plan §Slice 2 / `05-sse-events.md`

- [ ] [AC-Q044] When `parentId` is `null` in the `UPLOAD_CANCELLED` payload, the event is still parsed successfully and produces `SyncEvent.UploadCancelled` with `parentId = null`. — plan §Slice 2 (nullable parentId)

- [ ] [AC-Q045] A MockEngine unit test (iOS-only) decodes a full `UPLOAD_CANCELLED` SSE `data:` JSON with reason `PARENT_DELETED` and asserts `SyncEvent.UploadCancelled` with each field populated. — plan §Verification

- [ ] [AC-Q046] A second MockEngine unit test decodes `UPLOAD_CANCELLED` with `parentId: null` and reason `USER_CANCELLED` and asserts the domain event is produced correctly. — plan §Slice 2 / Verification

- [ ] [AC-Q047] When `SyncEventDispatcher` receives `SyncEvent.UploadCancelled`, it checks if `uploadId` matches a local in-flight upload (via `backgroundUploadScheduler.cancelUpload` or equivalent). If it matches, the local upload is stopped cleanly. If it does not match (it is a remote-only upload), the event is logged at debug level and no other state is modified. — plan §Slice 2

- [ ] [AC-Q048] The dispatcher's `handle()` `when` block includes an explicit `is SyncEvent.UploadCancelled` branch — it does NOT fall through to the `is SyncEvent.Unknown` arm. — plan §Slice 2 (exhaustiveness requirement)

- [ ] [AC-Q049] `SyncEventDispatcher.handle()` compiles without a `when` expression warning: adding `UPLOAD_CANCELLED` to the sealed interface causes the compiler to flag any existing non-exhaustive `when` at compile time. — plan §Regression risk (dispatcher when)

---

### AC-Q: `deviceName` on `POST /uploads/initiate`

- [ ] [AC-Q050] `InitiateUploadRequest` gains an optional `deviceName: String? = null` field annotated with `@SerialName("deviceName")` (or matching the field name convention of the existing DTO). — plan §Slice 1

- [ ] [AC-Q051] `InitiateUploadRequest.build()` companion factory exposes a `deviceName: String? = null` parameter and passes it to the data class. — plan §Slice 1

- [ ] [AC-Q052] `UploadRepositoryImpl.internalUpload()` populates `deviceName` from `deviceInfoProvider.getDeviceInfo().deviceName`, mirroring the existing usage at `/complete` (`UploadRepositoryImpl.kt:1050`). — plan §Slice 1

- [ ] [AC-Q053] When `deviceName` is `null`, the field is omitted from the JSON wire body (not serialized as `"deviceName": null`), matching the `encodeDefaults = false` convention on the shared Ktor Json plugin. — plan §Slice 1 / `InitiateUploadRequest` pattern (cf. `overwrite`)

---

### AC-Q: "Free up space" Navigation

- [ ] [AC-Q054] Tapping **Free up space** in the "Storage full" dialog fires a `NavigateToFiles` event from the ViewModel. The host (screen composable) maps this event to `navController.navigate(FileBrowserRoute(openParentId = null))`. The ViewModel holds no `NavController` or `Route` reference. — plan §Slice 3 "NavigateToFiles events"; cross-cutting: MVVM pattern

- [ ] [AC-Q055] After navigating to the Files root, the "Storage full" dialog is dismissed (the host dismisses it before navigating). — plan §Slice 3

---

### AC-Q: Manual Re-pick After Freeing Space

- [ ] [AC-Q056] After the user frees space and returns to the upload trigger (Files browser), they must manually re-initiate the upload by picking the file again. No automatic re-pick or preserved temp cipher blob is attempted. — plan §Context "Retry = manual re-pick" / confirmed product decision

- [ ] [AC-Q057] Navigating away from the "Storage full" dialog to the Files root does NOT enqueue any background retry or preserve any upload session state from the failed initiate. — plan §Context "quota 409 stays terminal"

---

### AC-Q: `GET /uploads` — New Endpoint Wiring

- [ ] [AC-Q058] `ActiveUploadDto` is a new `@Serializable` data class in `upload/data/dto/` containing: `uploadId: String`, `fileName: String`, `deviceName: String?`, `plaintextSize: Long`, `reservedBytes: Long`, `status: String`, `parentId: String?`, `lastSuccessfulChunk: Int?`, `totalChunks: Int`, `createdAt: String?`, `expiresAt: String?`. — plan §Slice 1

- [ ] [AC-Q059] `ActiveUpload` is a new domain model in `upload/domain/` containing the same fields (or a subset relevant to the UI). — plan §Slice 1

- [ ] [AC-Q060] `UploadApiService.listActiveUploads(): Result<List<ActiveUploadDto>, DataError>` issues `GET /uploads` using the existing `httpClient.get` helper. — plan §Slice 1

- [ ] [AC-Q061] `UploadRepository.listActiveUploads(): Result<List<ActiveUpload>, DataError>` is added to the domain interface. `UploadRepositoryImpl` delegates to the API service and maps DTOs to domain models. — plan §Slice 1

- [ ] [AC-Q062] A MockEngine unit test decodes a `GET /uploads` response body (literal JSON array matching the `ActiveUploadDto` shape) and asserts the mapper produces a non-empty `List<ActiveUpload>` with all fields populated. — plan §Verification (wire-dto-drift memory)

---

### AC-Q: `QuotaRecoveryViewModel` & MVVM Structure

- [ ] [AC-Q063] `QuotaRecoveryViewModel` loads `listActiveUploads()` on `onStart` (via `_state.onStart{}` flow operator + `stateIn(WhileSubscribed)`) — not in `init {}`. — plan §Slice 3 / VM-onStart-pattern memory

- [ ] [AC-Q064] `QuotaRecoveryViewModel` exposes a `QuotaRecoveryState` containing at minimum: `quota: QuotaDetails?`, `deviceGroups: List<ActiveUploadDeviceGroup>`, `isLoading: Boolean`, `pendingCancelDeviceIds: Set<String>`, `showStorageFullDialog: Boolean`, `showActiveUploadsSheet: Boolean`. — plan §Slice 3

- [ ] [AC-Q065] `QuotaRecoveryViewModel` defines a `QuotaRecoveryAction` sealed type with at minimum: `OnReviewActiveUploads`, `OnFreeUpSpace`, `OnDismissDialog`, `OnCancelDevice(deviceName: String)`, `OnCancelAll`, `OnConfirmCancelDevice`, `OnConfirmCancelAll`. — plan §Slice 3

- [ ] [AC-Q066] `QuotaRecoveryViewModel` is registered in a `quotaRecoveryModule` Koin module that is added to the app-level Koin graph. — plan §Slice 3

---

### Cross-Cutting: Reliability

- [ ] [REL-Q001] A `UPLOAD_CANCELLED` SSE event received while the app is foreground halts the matching local upload within one SSE event processing cycle without requiring app restart. — `014-reliability-spec.md §14.2` / plan §Slice 2

- [ ] [REL-Q002] If `GET /uploads` fails (network error), the Active Uploads sheet shows an error state with a retry option; the "Storage full" dialog remains visible. — `014-reliability-spec.md §14.2` "failures surfaced clearly"

- [ ] [REL-Q003] If `DELETE /uploads/{id}` fails transiently during the cancel loop, the overall cancel flow does not leave the sheet in an irrecoverable state; the user can tap "Cancel all" again. — `014-reliability-spec.md §14.2`

---

### Cross-Cutting: Security

- [ ] [SEC-Q001] `cancelRemote(uploadId)` does not modify any local Keystore/Keychain state or decrypt any locally cached cipher bytes. It only issues the `DELETE` HTTP call. — `docs/spec-sections/015-security-spec.md`

- [ ] [SEC-Q002] `deviceName` populated on `/uploads/initiate` comes from `DeviceInfoProvider` (the same source as `/uploads/complete`) — not from any user-editable field. — plan §Slice 1

---

### Cross-Cutting: Offline

- [ ] [OFF-Q001] If the device is offline when the user taps **Review active uploads**, the sheet shows an offline/error state without crashing. `GET /uploads` is not retried automatically; the user must dismiss or retry manually. — `docs/spec-sections/008-offline-access-spec.md` "All writes blocked when offline"

- [ ] [OFF-Q002] If the device is offline when the user taps **Cancel upload** or **Cancel all**, the cancel call fails immediately and shows the "Couldn't cancel uploads" error snackbar. No offline queue for the cancel operations. — plan §Slice 3; CLAUDE.md "no offline write queue in v1"

---

### Cross-Cutting: Performance

- [ ] [PERF-Q001] `listActiveUploads()` is called on the IO dispatcher; the ViewModel does not block the main thread while the request is in-flight. — CLAUDE.md performance; plan §Slice 3

- [ ] [PERF-Q002] Device-group aggregation (sum, count, progress derivation) over the `ActiveUpload` list is performed once on IO / Default before updating `QuotaRecoveryState.deviceGroups`; the LazyColumn in `FoldioActiveUploadsSheet` does not perform aggregation per-item during recomposition. — CLAUDE.md "Jank-free scrolling"

---

### Cross-Cutting: Data Durability

- [ ] [DUR-Q001] The per-quota-recovery ViewModel and dialog do not delete any `file_versions` rows, `pending_uploads` rows, or local encrypted cache bytes. The only mutations are `DELETE /uploads/{id}` calls on remote upload sessions. — CLAUDE.md "Local eviction removes cached bytes only (records retained)"

---

## 2. Regression Risk List

### REG-001 — `UploadError.StorageQuotaExceeded` `data object` → `data class` break

**What breaks:** Any `when` branch that matches `UploadError.StorageQuotaExceeded` by identity (e.g. `is UploadError.StorageQuotaExceeded` is safe; bare `UploadError.StorageQuotaExceeded ->` without `is` keyword is a **value comparison** that still compiles but will now require an argument in the data-class constructor on the LHS).

**Files to check:**
- `upload/presentation/UploadErrorToUiText.kt:47` — line `UploadError.StorageQuotaExceeded ->` must become `is UploadError.StorageQuotaExceeded ->`.
- `upload/data/UploadMapper.kt:81` — `UploadError.StorageQuotaExceeded -> "STORAGE_QUOTA_EXCEEDED"` must become `is UploadError.StorageQuotaExceeded ->`.
- `upload/data/UploadMapper.kt:46` — `UploadErrorCode.StorageQuotaExceeded -> UploadError.StorageQuotaExceeded` must now pass `details` through.
- `docs/acceptance/r5-2d-multi-file-batch.md` (AC-R5-2d ERR-002) and `docs/acceptance/r5-2a-file-picker-upload.md` (AC-R5-2a-023) assert specific equality — verify the test fixtures construct the value correctly after the change.

**Guard:** Compile both platforms (`./gradlew :composeApp:compileAndroidMain :composeApp:compileTestKotlinIosSimulatorArm64`) and run `UploadErrorToUiTextTest` — it currently constructs `UploadError.StorageQuotaExceeded` as a bare singleton. After the change it must construct `UploadError.StorageQuotaExceeded(details = null)` (or similar) for the test to compile.

**Severity:** HIGH — compile break in `UploadErrorToUiText.kt` + `UploadMapper.kt` guaranteed without edits. The test `UploadErrorToUiTextTest.kt:86` will also fail to compile.

---

### REG-002 — `UploadError.toErrorCode()` persistence string in `UploadMapper.kt:81`

**What breaks:** `UploadError.toErrorCode()` currently contains `UploadError.StorageQuotaExceeded -> "STORAGE_QUOTA_EXCEEDED"`. After the class change the branch pattern must use `is`. The persistence string `"STORAGE_QUOTA_EXCEEDED"` itself must NOT change (it is a persistence contract per the `toErrorCode()` KDoc: "DO NOT rename an existing code"). The sync-feed failure-row restore path in ADR-017 reads back this string to reconstruct the UI text; changing it silently breaks existing durable rows.

**File to check:** `upload/data/UploadMapper.kt:75–93`

**Guard:** Grep for `"STORAGE_QUOTA_EXCEEDED"` in any Room entity, database migration, or test fixture and verify the string is unchanged after the pattern-branch update.

**Severity:** HIGH — persistence contract break if string is renamed; compile break if branch syntax is not updated.

---

### REG-003 — `SyncEventDispatcher.handle()` when exhaustiveness

**What breaks:** `SyncEventDispatcher.handle()` has an exhaustive `when (event)` over `SyncEvent`. Adding `SyncEvent.UploadCancelled` to the sealed interface will cause a **compile error** in `handle()` until a branch is added. This is intentional — the compiler enforces it — but it means the change to `SyncEvent.kt` and `SyncEventType.kt` cannot be merged without simultaneously updating `SyncEventDispatcher.kt`.

**File to check:** `sync/data/SyncEventDispatcher.kt:154–271` — the `when (event)` block.

**Guard:** Compile immediately after adding `SyncEvent.UploadCancelled` — expect a compile failure until `SyncEventDispatcher` is updated. The plan mandates Slice 2 handles both files in the same PR/slice.

**Severity:** HIGH — guaranteed compile break across two files if committed as separate PRs without the dispatcher update.

---

### REG-004 — `UploadApiService.cancel()` vs `cancelRemote()` confusion

**What breaks:** The existing `UploadApiService.cancel(uploadId)` at `:282` tears down the **local** WorkManager upload as well as issuing the `DELETE`. The plan proposes a `cancelRemote(uploadId)` that skips local teardown (for cancelling OTHER devices' sessions). If `cancelRemote` is accidentally wired to the same code path as `cancel`, it will try to find and cancel a local Worker that doesn't exist for the remote-device upload ID, causing a spurious WorkManager lookup with no crash but incorrect semantics.

**File to check:** `upload/data/UploadRepositoryImpl.kt` — confirm `cancelRemote` does not call any WorkManager API (only `apiService.cancel()`). Distinguish from the existing `cancel()` which does call WorkManager.

**Guard:** Code review must confirm `cancelRemote` has zero WorkManager imports in its call tree.

**Severity:** MEDIUM — no crash; incorrect semantics would not affect the remote cancel but would log misleading "no Worker found" warnings.

---

### REG-005 — `InitiateUploadRequest.build()` factory signature change

**What breaks:** Adding `deviceName: String? = null` to `InitiateUploadRequest.build()` does not break existing callers (Kotlin defaults), BUT if any caller uses positional (not named) arguments after the last non-default parameter, the new parameter may shift positions. The current last two params are `keepBothToken: String? = null, overwrite: Boolean? = null`.

**File to check:** All call sites of `InitiateUploadRequest.build()` in `UploadRepositoryImpl.kt` and any test fixtures. Grep: `InitiateUploadRequest.build(`.

**Guard:** Since `deviceName` is added as a named optional at the end of the factory, it is safe as long as it is appended AFTER `overwrite`. Confirm final param ordering in the updated `build()`.

**Severity:** LOW — only a risk if positional argument calls exist; a grep for `build(` without named arguments at that call site is sufficient.

---

### REG-006 — Existing `UPLOAD_CANCELLED` SSE already arriving (PARENT_DELETED)

**What breaks:** The backend already emits `UPLOAD_CANCELLED` with `reason: PARENT_DELETED` for folder-delete races (per `05-sse-events.md`). The current client code has `UPLOAD_CANCELLED` absent from `SyncEventType`, so `SyncEventType.fromWire("UPLOAD_CANCELLED")` returns `null` and it falls through to `SyncEvent.Unknown`. After this change, `UPLOAD_CANCELLED` will be dispatched to the new handler. The new handler must therefore handle `reason: PARENT_DELETED` correctly (stop the local upload for that `uploadId` if present), which is a behaviour change for the existing `PARENT_DELETED` path.

**File to check:** `sync/domain/SyncEvent.kt` — verify `UploadCancelled` models both `PARENT_DELETED` and `USER_CANCELLED` from day one.

**Guard:** Include a test for `reason: PARENT_DELETED` as well as `USER_CANCELLED`. The plan's Slice 2 verification mandates both reason values are tested.

**Severity:** MEDIUM — behaviour change for existing PARENT_DELETED SSE events; now they will actively cancel local uploads instead of being silently ignored. This is the correct behaviour but must be deliberate.

---

## 3. Backend-Doc Cross-Check Table

| # | Backend Change (plan) | Status in `docs/backend-api/*` | Detail |
|---|---|---|---|
| 1 | `409 STORAGE_QUOTA_EXCEEDED` carries `details: { quotaBytes, storedBytes, reservedBytes, requestedBytes, reclaimableBytes }` | **ABSENT / MISMATCH** | `docs/backend-api/09-errors.md` upload errors table shows `409 STORAGE_QUOTA_EXCEEDED` with `details: —` (em-dash = no details). The structured details object is NOT documented. The plan states this was a server-side update; the docs were NOT updated alongside the backend. **Request a doc update before wiring** — the field names cannot be validated against the doc as-is. |
| 2 | `GET /uploads` → `[{ uploadId, fileName, deviceName, plaintextSize, reservedBytes, status, parentId, lastSuccessfulChunk, totalChunks, createdAt, expiresAt }]` | **ABSENT** | `GET /uploads` does not appear anywhere in `docs/backend-api/04-upload-flow.md` or `docs/backend-api/index.md`. The index Quick Reference table lists exactly 5 upload endpoints (`POST /uploads/initiate`, `PUT /uploads/{uploadId}/chunks/{chunkIndex}`, `GET /uploads/{uploadId}/status`, `POST /uploads/{uploadId}/complete`, `DELETE /uploads/{uploadId}`) — there is no `GET /uploads` (collection endpoint). The 12-field response shape from the plan cannot be validated. **This is a BLOCKER — the endpoint field list must be confirmed in a doc update before `ActiveUploadDto` fields are finalised.** |
| 3 | `DELETE /uploads/{id}` frees reserved quota + emits SSE | **PARTIALLY PRESENT** | `DELETE /uploads/{uploadId}` is documented in `04-upload-flow.md §Step 5` as cancelling the S3 multipart upload (204 No Content). The doc does NOT mention quota release or SSE emission for a user-initiated cancel. The `UPLOAD_CANCELLED` SSE section in `05-sse-events.md` only documents emission for folder-delete-triggered cancellation (`PARENT_DELETED`). The `USER_CANCELLED` reason value for a direct `DELETE` call is not documented. Partial coverage; the doc needs updating to confirm the SSE emission + quota-release behaviour for the direct `DELETE` path. |
| 4 | `UPLOAD_CANCELLED` SSE adds `USER_CANCELLED` reason | **PARTIALLY PRESENT** | `05-sse-events.md` documents `UPLOAD_CANCELLED` with `reason: "PARENT_DELETED"` only, noting "The field is an enum, so additional causes (e.g. `SESSION_EXPIRED`) can be added later without breaking the wire contract." `USER_CANCELLED` is not listed as a current value. The plan treats it as live; the doc does not confirm this. Treat `USER_CANCELLED` as a forward-compat value and ensure the parser is lenient (unknown reason → `SyncEvent.Unknown` or a `UNKNOWN` enum fallback). |
| 5 | `POST /uploads/initiate` accepts optional `deviceName` | **ABSENT** | The `04-upload-flow.md` request body and field table for `POST /uploads/initiate` do NOT include `deviceName`. The field IS documented on `POST /uploads/{uploadId}/complete` (optional, stored on the resulting `FileVersion`). The initiate variant is undocumented. If the server does accept it on initiate, the doc needs updating. Until the doc is updated, the `deviceName` field on `InitiateUploadRequest` should be added defensively (`@EncodeDefault` elided via `= null`) and its purpose confirmed server-side. |

---

## Out-of-Scope Guards

The following items are explicitly out of scope for #299 and must not be included in any slice:

- [ ] [OOS-001] No changes to `FileManagementError.StorageQuotaExceeded` (the file-copy quota path) — plan §"Out of scope: file-copy quota path".
- [ ] [OOS-002] No preservation of the temp cipher blob after a quota 409 at initiate — plan §"quota 409 stays terminal".
- [ ] [OOS-003] No offline write queue or retry scheduling for quota-failed uploads — CLAUDE.md "no offline write queue in v1".
- [ ] [OOS-004] No breadcrumb-on-files adoption changes — plan §"Out of scope: breadcrumb-on-files adoption (already shipped via #106/#300–#302)".
- [ ] [OOS-005] No background-Worker dialog presentation for quota 409 (deferred to follow-up per plan §Flagged "quota 409 in a background Worker upload can't show a dialog").
- [ ] [OOS-006] No bulk `DELETE /uploads` endpoint — the plan explicitly notes there is no bulk endpoint and the loop must iterate per `uploadId`.
- [ ] [OOS-007] No automatic retry of the upload after quota is freed — the user must manually re-pick the file.
