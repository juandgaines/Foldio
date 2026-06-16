# Feature: Settings / Storage / Offline / Change-Password Redesign
## Primary Plan: /Users/juandroiddev/.claude/plans/one-important-change-to-piped-bear.md
## Related Specs: 009-storage-management-spec.md, 008-offline-access-spec.md, 011-user-settings-spec.md, 015-security-spec.md
## Related Backend: docs/backend-api/08-storage.md, 06-versions.md, 01-authentication.md
## Related Issues: #162, #71, #145, #247

---

## Conflicts and Ambiguities Flagged

**[CONFLICT-1] Change-password backend is 2-phase with email confirmation; design shows immediate success snackbar.**
`POST /auth/password-change` returns `202 Accepted` and sends a confirmation email. The live credential is NOT changed until the user clicks the email link at `POST /auth/password-change/confirm`. The snackbar "Master password changed" is therefore PREMATURE — the password has only been *staged*, not changed.
Wording MUST be `"Check your email to confirm the change"` or similar. Do NOT display `"Master password changed"` on the 202 response. The current `Stage.Pending` screen was accurate; the restyle replaces its visual container with a snackbar, but the semantic content must remain "staged / check email", not "done".
The `Stage.Pending` UI code and `password_change_pending_*` strings may be removed, but the success-snackbar string must not over-promise.

**[CONFLICT-2] Issue #247 — deep-link host/path mismatch — means the confirm link from email currently does NOT work.**
The acceptance criterion for "password actually changes" is blocked by #247 landing separately. Unit 6 only reshyles the *staging* UX. Note this explicitly in the PR scope comment.

**[AMBIGUOUS-1] Which dirs constitute "Foldio cache" in `DeviceStorageReport`.**
The plan says: warm edit-envelope cache + edit_temp + decrypt temp. The current `AndroidCacheManager.clearCache()` touches: (1) `cacheDir/decrypt_cache`, (2) `EditEnvelopeCacheStore` (warm edit-envelope). It does NOT currently touch `noBackupFilesDir/edit_temp`. Unit 5 adds edit_temp to clearCache; Unit 2's "Foldio cache" size must sum the same three sources on both platforms. Confirm the exact dirs with the platform devs before implementation to prevent double-counting.

**[AMBIGUOUS-2] `DeviceStorageReport.otherAppsBytes` derivation on Android.**
`StorageStatsManager.queryStatsForUid` gives only the calling app's stats. "Other apps" = `total - free - foldio` (inferred). Make this derivation explicit in the spec and `DeviceStorageProvider` KDoc to prevent any dev from accidentally calling a cross-uid API that requires `QUERY_ALL_PACKAGES`.

**[AMBIGUOUS-3] Segmented bar color assignment for extended colors.**
The plan references `warning/amber` for Foldio cache and "light-neutral" for Free. Extended colors (success, warning, offline) currently lack light-theme Figma values (pending designer task in `docs/design-cache/extended-colors-pending-task.md`). Unit 2 may ship dark-only first with a TODO; designer must provide light values before the bar can be marked visually complete.

---

## Unit 1 — Grouped "Settings Card" Container + Row Icons + Section Reorder

### Functional Requirements
- [ ] [U1-FUNC-001] Settings portrait layout renders sections in order: Account → Security → Sync → Appearance → Storage — confirmed by visual inspection and by checking the composable order in `SettingsBody`. — plan §Unit 1
- [ ] [U1-FUNC-002] Each section renders as a rounded grouped card (`surfaceElevated` background, internal hairline dividers between rows) — not a flat list with `FoldioListSectionHeader` only. — plan §Unit 1
- [ ] [U1-FUNC-003] Account card contains exactly three rows: account row (avatar + name + email), "Change master password" (key icon + chevron), "Sign out" (logout icon + chevron). No separate trailing destructive sign-out row remains in the body. — plan §Unit 1
- [ ] [U1-FUNC-004] The "Sign out" row inside the Account card triggers the existing sign-out confirmation dialog, which on confirm clears the local session and routes to Login. — spec 011-user-settings §Logout; plan §Unit 1
- [ ] [U1-FUNC-005] The old trailing destructive sign-out row at the bottom of `SettingsBody` is removed. No Delete-account row exists anywhere. — plan §Unit 1
- [ ] [U1-FUNC-006] Security card contains: "Unlock with biometrics" toggle (shield icon) — conditionally rendered when `state.biometricAvailable` — plus "Auto-lock" picker row (clock icon, shows current value). — plan §Unit 1
- [ ] [U1-FUNC-007] The biometric toggle label string reads "Unlock with biometrics" (was "Enable biometric unlock"). The `settings_biometric_unlock` resource key is updated. — plan §Unit 1
- [ ] [U1-FUNC-008] Sync card contains: "Sync on Wi-Fi only" toggle (wifi icon) + "Background sync" toggle (clock icon, subtitle "Foldio decides the cadence to save your battery"). — plan §Unit 1, §Unit 3
- [ ] [U1-FUNC-009] Appearance card contains: "Theme" row (brush icon, shows current theme label, chevron). — plan §Unit 1
- [ ] [U1-FUNC-010] Storage card renders the device storage breakdown (see Unit 2 ACs) plus "Manage offline files" and "Clear cache" rows. The old `StorageIndicator` (server-quota bar) is removed from the Storage section. — plan §Unit 1

### Landscape Layout
- [ ] [U1-LAND-001] On `isWide = true`, the screen renders a two-column adaptive layout: left column contains Account, Security, Appearance cards; right column contains Sync, Storage cards. — plan §Unit 1; Figma node `1658:10551`
- [ ] [U1-LAND-002] Landscape layout is exercised by the golden test with `isWide = true` parameter to `SettingsScreenContent`. No window-context required in the test. — plan §Unit 1

### Preserved Regressions (must not break)
- [ ] [U1-REG-001] Tapping "Change master password" still navigates to the PasswordChange screen (SettingsEvent.NavigateToChangePassword). — spec 011; existing SettingsViewModel
- [ ] [U1-REG-002] Sign-out confirmation dialog (FoldioDialog DESTRUCTIVE kind) is still shown before sign-out fires. — spec 011
- [ ] [U1-REG-003] Biometric toggle still only renders when `state.biometricAvailable` is true. — existing AC UPG-001-034
- [ ] [U1-REG-004] Auto-lock picker dialog still functions (opens on row tap, radio selection persists via SettingsPreferences, picker closes on confirm/cancel). — existing SettingsViewModel
- [ ] [U1-REG-005] Theme picker dialog still functions (opens, radio selection persists, closes). — existing SettingsViewModel
- [ ] [U1-REG-006] Wi-Fi-only toggle still writes to `SyncPreferences.setSyncWifiOnly` and the state reflects the DataStore value reactively (no optimistic local copy). — existing SettingsViewModel

### Platform-Specific Requirements
#### Android
- [ ] [U1-AND-001] Grouped card uses `MaterialTheme.colorScheme.surfaceContainerHigh` or the project's `surfaceElevated` extended token — confirm exact mapping with designer cache before implementation. — plan §Unit 1

#### iOS
- [ ] [U1-IOS-001] `currentDeviceConfiguration()` returns `isWideScreen = true` on iPads/landscape, triggering two-column layout — same expect/actual used today. No new platform code required. — plan §Unit 1

### Edge Cases
- [ ] [U1-ERR-001] Account loading state: while `state.isAccountLoading`, the Account card's account row renders a `FoldioSkeletonRow` (no layout shift). — existing SettingsScreen
- [ ] [U1-ERR-002] Account error state: when `state.accountError`, the account row shows the error/retry row; retry fires `SettingsAction.OnRetryAccount`. — existing SettingsScreen

---

## Unit 2 — Device Storage Breakdown (#162)

### Functional Requirements
- [ ] [U2-FUNC-001] A new `expect` interface `DeviceStorageProvider` compiles in commonMain with a single suspend function returning `DeviceStorageReport(totalBytes, freeBytes, otherAppsBytes, foldioBytes, foldioCacheBytes)`. — plan §Unit 2
- [ ] [U2-FUNC-002] Android `actual` reads physical total via `StatFs(Environment.getDataDirectory().path).totalBytes` and free via `StatFs.availableBytes`. App+cache bytes via `StorageStatsManager.queryStatsForUid(storageVolumeUuid, uid, userHandle)`. `foldioBytes = appBytes - foldioCacheBytes`. `otherAppsBytes = totalBytes - freeBytes - foldioBytes - foldioCacheBytes`. — plan §Unit 2
- [ ] [U2-FUNC-003] iOS `actual` reads total via `NSFileManager.default.attributesOfFileSystem(forPath:)[.systemSize]` and free via `[.systemFreeSize]`. App bytes via directory-size enumeration of the app container. — plan §Unit 2
- [ ] [U2-FUNC-004] `DeviceStorageReport.foldioCacheBytes` is the sum of: (a) `cacheDir/decrypt_cache` size, (b) `EditEnvelopeCacheStore` on-disk warm cache size, (c) `noBackupFilesDir/edit_temp` size (added in Unit 5). "Foldio bytes" = total app bytes minus cache bytes. — plan §Unit 2; [AMBIGUOUS-1]
- [ ] [U2-FUNC-005] `SettingsState` gains `deviceStorageReport: DeviceStorageReport?` (null while loading). `SettingsViewModel.loadDeviceStorage()` calls `DeviceStorageProvider` on IO dispatcher and populates it; replaces `usedBytes`/`totalBytes` in the Storage section. — plan §Unit 2
- [ ] [U2-FUNC-006] `SettingsState.manageOfflineFilesSize: Long` is the sum of all COMPLETED `DownloadEntity.sizeBytes` rows (from `DownloadRepository` or a dedicated DAO query). This value drives the "Manage offline files" trailing value. — plan §Unit 2
- [ ] [U2-FUNC-007] "Clear cache" trailing value shows `formatStorageBytes(state.cacheSizeBytes)` which must equal `DeviceStorageReport.foldioCacheBytes` (or a fresh `cacheManager.cacheSizeBytes` emission — whichever is the single source of truth). These two must not diverge. — plan §Unit 2, §Unit 5

### DS Component: FoldioSegmentedStorageBar
- [ ] [U2-DS-001] A new `FoldioSegmentedStorageBar` composable accepts four Long byte counts (otherApps, foldio, foldioCache, free) and renders them as proportional segments in a single horizontal bar. — plan §Unit 2; Figma node `2730:14321`
- [ ] [U2-DS-002] Segment colors: otherApps = neutral/`onSurfaceVariant`; foldio = `primary`; foldioCache = warning/amber (extended color); free = `surfaceVariant` (light neutral). — plan §Unit 2; [AMBIGUOUS-3]
- [ ] [U2-DS-003] The device-storage card composable renders: header (layers icon + "Device storage" label + "Physical storage on this device" subtitle), the used/total string (e.g. "43.1 GB of 128 GB used"), the `FoldioSegmentedStorageBar`, and four legend rows (■ colored dot + label + byte value). — plan §Unit 2; Figma node `2730:14321`
- [ ] [U2-DS-004] `formatStorageBytes` from `StorageIndicator.kt` is reused for all byte-to-string conversions. No duplicate formatter. — plan §Unit 2
- [ ] [U2-DS-005] When `deviceStorageReport` is null (loading), the Storage card renders a skeleton state rather than crashing or showing zeros. — plan §Unit 2; CLAUDE.md §Reliability

### Preserved Regressions
- [ ] [U2-REG-001] `StorageRepository.getUsage()` and the `StorageIndicator` DS component are NOT deleted — they may be used by other screens (e.g. upload quota guard, Home breakdown card). Only the Settings Storage section switches away from them. — plan §Unit 2; existing SettingsViewModel
- [ ] [U2-REG-002] "Manage offline files" row still navigates to `SettingsEvent.NavigateToOfflineFiles` on tap. — existing SettingsViewModel
- [ ] [U2-REG-003] "Clear cache" row still shows the confirmation dialog before clearing. — existing SettingsScreen

### Platform-Specific Requirements
#### Android
- [ ] [U2-AND-001] `AndroidDeviceStorageProvider` requires no extra manifest permissions. `StorageStatsManager` is available API 26+ (minSdk 29 — no compat guard needed). `queryStatsForUid` is called with the app's own uid (`Process.myUid()`) — no `QUERY_ALL_PACKAGES`. — plan §Unit 2; [AMBIGUOUS-2]
#### iOS
- [ ] [U2-IOS-001] `IosDeviceStorageProvider` reads `NSFileManager` volume attributes inside `withContext(dispatchers.io)` to avoid blocking the main thread. — plan §Unit 2

### Edge Cases
- [ ] [U2-ERR-001] If `DeviceStorageProvider` throws, `SettingsViewModel` catches it and leaves `deviceStorageReport = null` (skeleton remains); a `SettingsEvent.ShowError` snackbar is shown. The Settings screen does not blank. — CLAUDE.md §Reliability
- [ ] [U2-ERR-002] `otherAppsBytes` is floored at 0 (never negative) in case the computed formula yields a negative value due to OS rounding. — plan §Unit 2; [AMBIGUOUS-2]
- [ ] [U2-ERR-003] `FoldioSegmentedStorageBar` handles the edge case where total is 0 without a divide-by-zero crash — all segments render as equal widths or the bar is hidden. — plan §Unit 2

---

## Unit 3 — Background Sync Toggle Re-add

### Functional Requirements
- [ ] [U3-FUNC-001] The Sync card shows a "Background sync" toggle row with subtitle "Foldio decides the cadence to save your battery". The toggle is wired to `SyncPreferences.autoRefreshOffline`. — plan §Unit 3; `DataStoreSyncPreferences.autoRefreshOffline`
- [ ] [U3-FUNC-002] The toggle default state is ON (default `autoRefreshOffline = true` as already implemented in `DataStoreSyncPreferences` via `!= false` mapping). — plan §Unit 3; `DataStoreSyncPreferences.kt:41`
- [ ] [U3-FUNC-003] Toggling the switch calls `SyncPreferences.setAutoRefreshOffline(enabled)` and the state flows back from DataStore reactively (no optimistic local copy — same pattern as Wi-Fi-only). — plan §Unit 3
- [ ] [U3-FUNC-004] The toggle value persists across app restart: kill the app with the toggle OFF, reopen — `autoRefreshOffline` still reads `false`. — plan §Unit 3 (device-test verification)
- [ ] [U3-FUNC-005] `SettingsState` gains `backgroundSyncEnabled: Boolean` field. `SettingsViewModel` gains `observeBackgroundSync()` job following the same `launchIn(viewModelScope)` pattern as `observeSyncWifiOnly()`. — plan §Unit 3
- [ ] [U3-FUNC-006] When `autoRefreshOffline = false`, `DownloadsAligner` already short-circuits its refresh path (`DownloadsAligner.kt:191`). This existing behavior is NOT changed — the toggle exposure in Unit 3 only makes the existing DataStore key user-visible. — `DownloadsAligner.kt:191`

### Preserved Regressions
- [ ] [U3-REG-001] Wi-Fi-only toggle remains in the Sync card, above the background-sync toggle. Both toggles render in the correct order. — plan §Unit 3
- [ ] [U3-REG-002] Existing `SettingsViewModelTest.FakeSyncPreferences` is updated to also emit `autoRefreshOffline`; tests for the Wi-Fi-only toggle pass unchanged. — `SettingsViewModelTest.kt:305`
- [ ] [U3-REG-003] Issue #145 (Wi-Fi-only toggle not respected) is flagged as a separate functional follow-up and is NOT in scope for Unit 3. The toggle is wired to DataStore only; the scheduler requeue behavior on toggle-off is a dedicated fix. — plan §Related issues

---

## Unit 4 — Offline List Version Label

### Functional Requirements
- [ ] [U4-FUNC-001] `DownloadEntity` gains a nullable `versionNumber: Int?` column. — plan §Unit 4
- [ ] [U4-FUNC-002] Room schema is bumped from version 16 to 17 following the existing migration pattern in `core/database`. The migration SQL: `ALTER TABLE downloads ADD COLUMN versionNumber INTEGER`. Null default is correct (additive, no existing rows carry this). — `FoldioDatabase.kt:24`; plan §Unit 4
- [ ] [U4-FUNC-003] When a download completes, `versionNumber` is populated from the `Version.versionNumber` field (already `Int` on the `FileVersionDto` wire — `06-versions.md`). — plan §Unit 4; `06-versions.md` FileVersionDto.versionNumber
- [ ] [U4-FUNC-004] `OfflineFileRow` gains `versionNumber: Int?`. The mapper from `DownloadEntity` to `OfflineFileRow` propagates the value. — plan §Unit 4
- [ ] [U4-FUNC-005] In `OfflineFileItem`, the metadata line renders as `"{size} · v{N} · Available offline"` when `versionNumber != null`; falls back to `"{size} · Available offline"` when null. — plan §Unit 4; Figma node `1650:10329`
- [ ] [U4-FUNC-006] When `versionNumber == null` AND `sizeBytes == null`, metadata line renders as `"Available offline"` only. — plan §Unit 4
- [ ] [U4-FUNC-007] A11y content description includes the version segment when present: `"<name>, <size> · v<N> · Available offline"`. Screen reader users hear the version. — plan §Unit 4; existing `offline_files_row_a11y`

### Preserved Regressions
- [ ] [U4-REG-001] Existing "Older version" stale chip (`row.isStale` → `FoldioVersionChip`) still renders in addition to (not instead of) the version label. A stale row shows both `"· v2 · Available offline"` in the metadata line AND the "Older version" chip. — plan §Unit 4; `OfflineFilesScreen.kt:231`; Figma node `1650:10329` (check chip is still shown)
- [ ] [U4-REG-002] A11y `a11yMetadata` computation in `OfflineFileItem` is updated to include both `"· vN ·"` and `"Older version"` when applicable. — existing `OfflineFilesScreen.kt:195`
- [ ] [U4-REG-003] `DownloadRepository.observeDownloads()` — all callers that map `DownloadEntity → DownloadStatus` must also propagate (or ignore) `versionNumber`; additive so no breaking change. — `DownloadStatus.kt` (additive field may be added if needed by other consumers)
- [ ] [U4-REG-004] The Room migration does NOT reset or wipe the existing downloads table; existing `DownloadEntity` rows survive with `versionNumber = null`. — plan §Unit 4

### Device-Test Gate (required before merge)
- [ ] [U4-DT-001] On a physical device: pin a file offline, navigate to Offline Files screen, verify the row shows `"<size> · v<N> · Available offline"` with the correct version number sourced from the server. — plan §Verification
- [ ] [U4-DT-002] On a physical device: pre-migration rows (if any) show `"<size> · Available offline"` without crashing (null version renders gracefully). — plan §Verification

---

## Unit 5 — Cache-vs-Download Fix

### Functional Requirements
- [ ] [U5-FUNC-001] `EditTempStore` gains a `deleteAll()` method (Android) that deletes every file under `noBackupFilesDir/edit_temp/` best-effort, using plain delete (not secure wipe — orphan sweep already does plain delete for performance). A corresponding iOS equivalent exists in the iOS `EditTempStore` counterpart. — plan §Unit 5
- [ ] [U5-FUNC-002] `AndroidCacheManager.clearCache()` calls `EditTempStore.deleteAll()` as a third step after the existing (1) decrypt_cache clear and (2) `editEnvelopeCacheStore.deleteAll()`. The call is inside a `try/catch` block (same pattern as the existing two steps), and `anyFailure = true` on exception. — plan §Unit 5; `AndroidCacheManager.kt:55`
- [ ] [U5-FUNC-003] iOS `IosCacheManager.clearCache()` also calls the iOS `EditTempStore.deleteAll()` equivalent as an additional step. — plan §Unit 5
- [ ] [U5-FUNC-004] After a successful `clearCache()`, `cacheManager.cacheSizeBytes` emits `0` (or the accurate post-clear value). The "Clear cache" row value updates reactively to reflect `~0`. — plan §Unit 5; existing `AndroidCacheManager.kt:77-79`
- [ ] [U5-FUNC-005] Viewing/opening a file (via `ExternalEditCoordinator.resolvePlaintext`) only writes to: (a) `cacheDir/decrypt_cache` (transient plaintext/warm cache), (b) `noBackupFilesDir/edit_temp` (edit temp). It does NOT insert or update a `DownloadEntity` row with `state = COMPLETED`. — plan §Unit 5
- [ ] [U5-FUNC-006] A persistent `DownloadEntity` (state=COMPLETED) is only created by the explicit "Available offline" pin flow (`elevateWarmToPersistent` / `queueDownload`). Opening a file never pins it permanently. — plan §Unit 5; `DownloadEntity.kt` KDoc
- [ ] [U5-FUNC-007] `DeviceStorageReport.foldioCacheBytes` (Unit 2) includes `edit_temp` bytes, so after `clearCache()` the "Foldio cache" segment in the bar drops to near-zero (reflecting that `edit_temp` was also cleared). — plan §Unit 2, §Unit 5; [AMBIGUOUS-1]

### Preserved Regressions
- [ ] [U5-REG-001] In-flight upload temp ciphertext (`TempCipherStore` under `filesDir`/`NSDocumentDirectory`) is NOT touched by `clearCache()`. An active upload in progress survives a "Clear cache" tap. — `CacheManager.kt` KDoc; CLAUDE.md §Reliability
- [ ] [U5-REG-002] The encrypted Room database and session tokens are NOT touched by `clearCache()`. — `CacheManager.kt` KDoc; CLAUDE.md §Security
- [ ] [U5-REG-003] Offline downloads (COMPLETED `DownloadEntity` rows, ciphertext at `localCiphertextPath`) are NOT deleted by `clearCache()`. Only the user-initiated evict from the Offline Files screen removes them. — `CacheManager.kt` KDoc; CLAUDE.md §Offline; CLAUDE.md §Data Durability
- [ ] [U5-REG-004] `EditTempStore.wipe(file)` (per-file secure wipe on close) remains unchanged — `deleteAll()` is a separate method and does not interfere with the per-file wipe path. — `EditTempStore.kt:41`
- [ ] [U5-REG-005] `EditTempStore.sweepOrphans()` (24h TTL sweep on launch) remains unchanged. — `EditTempStore.kt:74`
- [ ] [U5-REG-006] The confirmation dialog before clearing cache is preserved (Unit 1 carries the dialog forward). — existing SettingsScreen

### Device-Test Gate (required before merge)
- [ ] [U5-DT-001] On a physical device: open/preview a file. Navigate to Settings → Storage → Clear cache. Confirm. Verify: (a) the "Clear cache" value drops to approximately 0 bytes, (b) the file is NOT pinned in the Offline Files list, (c) reopening the file works (re-downloads and re-decrypts). — plan §Verification
- [ ] [U5-DT-002] On a physical device: verify that an in-flight upload is not interrupted by tapping Clear cache while it runs. — plan §Verification

### Security Cross-Cut
- [ ] [U5-SEC-001] `edit_temp` plaintext files are not included in Android Auto Backup (they live under `noBackupFilesDir`). `clearCache()` deleting them does not change this — it only cleans up what is already excluded from backup. — `EditTempStore.kt:9`; CLAUDE.md §Security
- [ ] [U5-SEC-002] Plaintext bytes in `edit_temp` that are cleared by `deleteAll()` are removed via plain `file.delete()`. This is acceptable because the per-file `wipe()` (secure overwrite) runs during normal close; `deleteAll()` is only for cleanup of orphans where the editing session is already gone. Documented in KDoc. — plan §Unit 5

---

## Unit 6 — Change Password Visual Restyle

**NOTE ON [CONFLICT-1]:** The backend change-password flow is two-phase. `POST /auth/password-change` → `202 Accepted` only STAGES the new credential. The credential is live only after the user clicks the email link (`POST /auth/password-change/confirm`). The success snackbar MUST read something like "Check your email to confirm the change" — NOT "Master password changed". This is a hard constraint from the backend API. Confirm wording with product before implementation.

### Functional Requirements: Normal State
- [ ] [U6-FUNC-001] `PasswordChangeScreen` intro paragraph is shown above the CURRENT password field at all times while in Form state. The existing `password_change_body` string is used or replaced with a Figma-matching variant. — plan §Unit 6; Figma node `1614:9737`
- [ ] [U6-FUNC-002] The existing `FoldioPasswordRulesChecklist` moves to between the NEW and CONFIRM fields (current position) and gains a dynamic header string: "Partially met" (typing but rules not all met) / "All rules met ✓" (all rules satisfied). — plan §Unit 6; Figma node `1614:9737`
- [ ] [U6-FUNC-003] The rules shown in `FoldioPasswordRulesChecklist` match `AuthValidator`'s canonical rule set (existing). If the Figma shows 4 rules but `AuthValidator` has a different count, the count discrepancy is surfaced to the user before changing the validator — changing validation rules affects registration. — plan §Unit 6 reconciliation note
- [ ] [U6-FUNC-004] `PasswordChangeState.passwordRules` already drives the checklist. No new validation logic is added; only the header string above the checklist changes. — existing `PasswordChangeScreen.kt:223`

### Functional Requirements: Error State
- [ ] [U6-FUNC-005] When `state.confirmPasswordError != null` (passwords don't match), the CONFIRM field renders with a red border. The CTA (Save button) is disabled while the mismatch persists. — plan §Unit 6; Figma node `1667:10504`
- [ ] [U6-FUNC-006] `state.confirmPasswordError` is already populated by `PasswordChangeViewModel` when new ≠ confirm. The visual red border is the new addition (was previously only a text error below the field). — plan §Unit 6
- [ ] [U6-FUNC-007] Top `FoldioInlineErrorBanner` is shown only for save/network failure (the existing `state.inlineError` path), NOT for field validation errors. Field-level errors use the field's own `error` param. — existing `PasswordChangeScreen.kt:176`; plan §Unit 6; Figma node `1667:10504`

### Functional Requirements: Success State
- [ ] [U6-FUNC-008] On `202 Accepted` from `POST /auth/password-change`, the screen dismisses (`Stage.Form` → event) and shows a snackbar whose text acknowledges the email-confirmation step (e.g. "Check your email to confirm your password change"). — plan §Unit 6; [CONFLICT-1]
- [ ] [U6-FUNC-009] `Stage.Pending` composable and the passphrase-saved dialog (`PassphraseSavedDialog`) are removed from `PasswordChangeScreen.kt`. The `PasswordChangeEvent.NavigateBack` or `NavigateToSettings` event is emitted on success and the snackbar fires in the host. — plan §Unit 6
- [ ] [U6-FUNC-010] `FoldioSnackbar` is used for the success snackbar (same as the rest of the app). The existing `ObserveAsEvents` pattern in `PasswordChangeScreenRoot` handles it — a new `PasswordChangeEvent.ShowSuccess(text)` is emitted. — plan §Unit 6
- [ ] [U6-FUNC-011] The `FoldioAuthAdaptiveLayout` (tablet/landscape split) is preserved for the Form state so the layout still works on wide screens. — existing `PasswordChangeScreen.kt:126`

### Preserved Regressions
- [ ] [U6-REG-001] The existing `changePassword` use-case / repository call is NOT changed. The VM still calls the same `POST /auth/password-change` request with `(oldAuthKey, newAuthKey, newSalt, newWrappedMasterKey)`. — plan §Unit 6 locked decision
- [ ] [U6-REG-002] `INVALID_CURRENT_PASSWORD` (401 from the server) still maps to a field-level error on the CURRENT password field — not a generic snackbar. — spec 011-user-settings §Account; `PasswordChangeViewModel`
- [ ] [U6-REG-003] Offline guard: the CTA remains disabled when `state.isOffline`, and the offline indicator is shown. — existing `PasswordChangeScreen.kt:253`
- [ ] [U6-REG-004] The existing `FoldioPasswordTextField` visibility toggles (eye icon) for CURRENT, NEW, CONFIRM fields are preserved. — existing `PasswordChangeScreen.kt:191,209,232`
- [ ] [U6-REG-005] `PasswordChangeAction.OnBackClick` still fires on the secondary "Back" button, navigating the user away without submitting. — existing `PasswordChangeScreen.kt:278`
- [ ] [U6-REG-006] Rate-limit error from the server (`429 RATE_LIMITED`) surfaces as a snackbar with the existing retry action. — existing `PasswordChangeScreenRoot.kt:93`
- [ ] [U6-REG-007] The `#247` deep-link fix (confirm-via-email host/path mismatch) is NOT in scope for Unit 6. The email confirmation link still does NOT work until #247 lands. This must be noted in the PR description. — plan §Related issues

---

## Cross-Cutting: Reliability
- [ ] [REL-001] Settings screen never shows a blank screen on error — account-load error renders a retry row; device-storage-provider error leaves the Storage card in skeleton state with a snackbar. — CLAUDE.md §Reliability
- [ ] [REL-002] `observeCacheSize()` has an existing `.catch {}` guard; this guard must continue to swallow observable errors without blanking the screen. — `SettingsViewModel.kt:273`
- [ ] [REL-003] Clearing cache is idempotent — clearing an already-empty cache does not return an error or show a spinner indefinitely. — `CacheManager.kt` KDoc
- [ ] [REL-004] Offline Files list never shows a blank screen — if the Room query fails, an empty list + `FoldioEmptyState` renders. — CLAUDE.md §Reliability; existing `OfflineFilesScreen.kt:108`

## Cross-Cutting: Security
- [ ] [SEC-001] `edit_temp` plaintext files are on `noBackupFilesDir` (no Auto Backup). The new `deleteAll()` path does not move them to a backed-up directory. — CLAUDE.md §Security; `EditTempStore.kt:9`
- [ ] [SEC-002] `DeviceStorageProvider` does not log individual file names or content; it only sums byte counts. No PII in logs. — CLAUDE.md §Security
- [ ] [SEC-003] The change-password screen does not log the old or new password (or the derived `authKey`/`wrappedMasterKey`). — CLAUDE.md §Security; spec 015
- [ ] [SEC-004] `DeviceStorageProvider.actual` Android does not call any API requiring `READ_EXTERNAL_STORAGE` or `QUERY_ALL_PACKAGES`. — CLAUDE.md §Security; plan §Unit 2

## Cross-Cutting: Offline
- [ ] [OFF-001] Settings screen is readable while offline (existing DataStore preferences emit from disk). Toggle reads are available offline. — CLAUDE.md §Offline
- [ ] [OFF-002] "Clear cache" action does not require network connectivity. It only deletes local files. — CLAUDE.md §Offline
- [ ] [OFF-003] Change-password CTA is disabled while offline (`state.isOffline`). No network attempt is made. — CLAUDE.md §Offline; existing `PasswordChangeScreen.kt:269`
- [ ] [OFF-004] Offline Files list remains fully visible while offline — the Room query is local. — CLAUDE.md §Offline; spec 008

## Cross-Cutting: Data Durability
- [ ] [DUR-001] "Clear cache" does NOT delete any `DownloadEntity` row. The Offline Files list is unchanged after a cache clear. — CLAUDE.md §Data Durability; `CacheManager.kt` KDoc
- [ ] [DUR-002] "Clear cache" does NOT delete any in-flight upload temp ciphertext (`filesDir`/`NSDocumentDirectory`). — CLAUDE.md §Data Durability
- [ ] [DUR-003] The Room migration from v16 → v17 (Unit 4) preserves all existing `DownloadEntity` rows. No data loss. — CLAUDE.md §Data Durability

## Cross-Cutting: Performance
- [ ] [PERF-001] `DeviceStorageProvider` runs on the IO dispatcher; it does NOT block the main thread. — CLAUDE.md §Performance; plan §Unit 2
- [ ] [PERF-002] Settings screen scroll is jank-free with the new grouped-card layout. No expensive computation in the composition. — CLAUDE.md §Performance
- [ ] [PERF-003] Offline Files list scroll is jank-free with 100+ items — existing `LazyColumn` is preserved. — CLAUDE.md §Performance

---

## Verification Summary

### Compile Check (all units)
Both platforms after each unit:
`./gradlew :composeApp:compileAndroidMain :composeApp:compileTestKotlinIosSimulatorArm64`

### Unit Tests (commonTest = iOS-only runner)
`./gradlew :composeApp:iosSimulatorArm64Test`

Coverage additions:
- `SettingsViewModelTest`: `backgroundSync toggle → DataStore write`, `deviceStorageReport loading/success/error`, `clearCache → cacheSizeBytes emits 0`, `clearCache failure → snackbar event`
- `CacheManagerTest` (new or extend): `clearCache includes edit_temp dir`, `clearCache with empty dirs is idempotent`, `cacheSizeBytes sums all three dirs`
- `OfflineFilesViewModelTest` / `OfflineFileRowMapperTest`: `versionNumber populated from DownloadEntity`, `null versionNumber → no vN segment`, `non-null → vN segment in metadata`
- `PasswordChangeViewModelTest`: `202 success → ShowSuccess event emitted`, `mismatch confirm → confirmPasswordError set`, `INVALID_CURRENT_PASSWORD 401 → currentPasswordError set`

### Visual Gate (mandatory)
For each screen: designer re-fetches Figma node → writes design-cache `.md` → devs capture Compose golden PNGs → `kmp-visual-comparison` three-way gate (Figma↔App, Golden↔App, Figma↔Golden) for portrait AND landscape.
| Screen | Figma Node |
|---|---|
| Settings portrait | `1658:10423` |
| Settings landscape | `1658:10551` |
| Device storage card | `2730:14321` |
| Clear-cache row | `1658:10511` |
| Offline list (with version) | `1650:10329` |
| Change password — normal | `1614:9737` |
| Change password — errors | `1667:10504` |
| Change password — success snackbar | `1642:10311` |

### Device-Test Gate (Units 4 and 5 — block merge until confirmed)
See [U4-DT-001], [U4-DT-002], [U5-DT-001], [U5-DT-002] above.
Manual device verification also required for:
- Settings portrait + landscape on physical device
- Device storage numbers sanity-check (match device Settings → Storage)
- Background sync toggle persists across kill/restart
- Change password normal/error/success snackbar flows on device
