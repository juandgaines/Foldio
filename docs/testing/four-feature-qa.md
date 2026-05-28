# QA & Test Plan — Transfers/Settings/External-Edit program

> Covers the four features merged in the parallel-worktree program (main @ `c24ea37`):
> **A** W5a-5 ops pill · **B** Settings · **C** Downloads (unified transfers + Offline Files) · **D** External-Edit.
> Use this as the manual-QA checklist and the map of what's already automated. Each scenario lists **Steps → Expected**, and whether an automated test backs it.

---

## 0. How to run the automated tests

This is a `com.android.kotlin.multiplatform.library` module — there is **no JVM host unit-test task**. Test surfaces:

| Surface | Command | Notes |
|---|---|---|
| commonTest **compile** (VM/unit tests type-check against real prod) | `./gradlew :composeApp:compileTestKotlinIosSimulatorArm64` | The cheap gate. commonTest **execution** runs only on `iosSimulatorArm64Test`, which currently fails at LINK (`Clibsodium not found`) — a known infra limit, not a test failure. |
| Instrumented / integration (real Room, WorkManager, SAF, DataStore) | `./gradlew :composeApp:connectedAndroidDeviceTest` (emulator/device attached) | The only **executable** integration surface. `compileAndroidDeviceTest` is the compile gate. |
| Screenshot goldens | `./gradlew :androidApp:validateDebugScreenshotTest` (record: `updateDebugScreenshotTest`) | Compose Preview Screenshot Testing; dark-mode. |
| Build | `./gradlew :androidApp:assembleDebug` | |

> **Reading the coverage tables:** ✅ = automated test exists · 📷 = golden · 🤚 = manual-only (see the steps).

---

## 1. Feature A — Ops pill (W5a-5)

Retires the batch-upload bottom sheet; a compact `FoldioOperationsPill` summarises in-flight uploads and taps through to the Sync screen.

**Automated:** `SyncActivityAggregatorTest` (counts) ✅ · `FoldioOperationsPill` golden (ACTIVE / HAS_FAILURES / PARTIAL_FAILURE) 📷.

### Manual
| # | Steps | Expected |
|---|---|---|
| A1 | Upload several files (FAB → pick multiple) | A pill docks above the bottom bar reading "Syncing N of M items"; no full bottom sheet appears. |
| A2 | Tap the pill | Navigates to the **Sync** tab (single-top — no duplicate Sync in the back stack). |
| A3 | Let an upload fail (kill network mid-upload) | Pill flips to a failure variant ("… · K failed"). |
| A4 | Let all uploads finish | Pill disappears once nothing is in-flight/failed (not stuck at 100%). |

---

## 2. Feature B — Settings

Figma `1658:10525`. Five sections, adaptive tablet 2-col.

**Automated:** `SettingsViewModelTest` (account load/error, wifi + bg-sync toggles, theme/auto-lock select, sign-out→logout event, clear-cache dialog→clear→size refresh, biometric-derived-from-enrolledKind, change-password nav) ✅ · `DataStoreSettingsPreferencesTest` (prefs round-trip) ✅ · `AccountApiServiceTest` + `AccountMapperTest` ✅ · Settings + `FoldioRadioOptions` + storage-card goldens 📷.

### Manual
| # | Steps | Expected |
|---|---|---|
| B1 | Open Settings | Account (avatar initial + email — **no name**, backend has none), Sync, Storage, Security, Appearance sections render; single top bar, no double bottom bar. |
| B2 | Toggle **Sync on Wi-Fi only** | Persists; the Sync header reflects Wi-Fi-only pausing on cellular. |
| B3 | Toggle **Background sync** | Persists across app restart. |
| B4 | **Appearance → Theme → Light** | App re-themes to light **immediately**; choosing **System** follows the OS; **Dark** back to dark. Persists across restart. *(light-mode polish is a tracked follow-up — flag any egregious contrast issue.)* |
| B5 | **Security → Unlock with biometrics** ON | Triggers the biometric enrolment dialog; after enrolling, the toggle **settles ON** (does not snap back). Toggle OFF re-enrols device-credential silently. |
| B6 | **Security → Auto-lock → 1 minute** | Selection persists (picker dialog). |
| B7 | **Storage** | Usage bar shows real "X of Y GB" (from `/storage/usage`); **Clear cache** shows a confirmation dialog → clears the decrypt-cache only (NOT offline downloads). |
| B8 | **Manage offline files** | Navigates to the Offline Files screen (feature C). |
| B9 | **Change master password** | Navigates to the existing password-change flow. **Sign out** → returns to login; session not restored on relaunch. |
| B10 | 🤚 Rotate to landscape / open on a tablet | Settings uses a 2-column layout (Account/Security/Appearance left, Sync/Storage right). *(Known follow-up B-1: this is a single wide column, not master-detail — acceptable for v1.)* |

---

## 3. Feature C — Downloads (unified transfers + Offline Files)

Custom downloader, ciphertext-at-rest, decrypt-on-access. Download progress lives in the **Sync** feed (ADR-018); completed files in **Offline Files** (Figma `1650:10319`).

**Automated:** `DownloadRepositoryImplTest` (queue→COMPLETED, idempotent, evict, fetch-fail→FAILED) ✅ · `MigrationFiveToSixTest` (v5→v6 SQL pin) ✅ · `OfflineFilesViewModelTest` ✅ · `SyncViewModelTest` (download-row projection, combined counts, completed-filter, cancel/retry) ✅ · unified-transfers + offline-files + failed-download goldens 📷. **+ integration test added in this PR (see §6).**

### Manual
| # | Steps | Expected |
|---|---|---|
| C1 | File actions sheet → **Download** on a file | Row appears in the **Sync** feed as a ⬇ download (Downloading → progress bar). |
| C2 | Watch it complete | Row leaves the Sync feed (COMPLETED filtered out) and appears in **Offline Files** with "{size} · Available offline" + green cloud-check. |
| C3 | Open the file (preview/edit) **offline** (airplane mode) | Decrypts from the at-rest cache — **no network fetch**, file opens. |
| C4 | Offline Files → per-row **evict** (the affordance the Figma was missing) | Row disappears; cached bytes freed (re-downloading works again). |
| C5 | Download, kill the app, relaunch | The downloads state is durable (Room v6) — completed files still in Offline Files. |
| C6 | Trigger a download with a dead network | Surfaces a FAILED download row in the Sync feed (not a silent drop). |
| C7 | 🤚 Verify at-rest encryption | `adb exec-out run-as com.plcoding.foldio cat files/download_cipher_cache/<id>` → first 16 bytes are **ciphertext**, not plaintext (spec 015). |

---

## 4. Feature D — External-Edit (SAF DocumentsProvider)

Edit a vault file with an external app; the edited result returns as a **new encrypted version** captured on file **close**. ADR-020. Android-only.

**Automated (real on-device):** `ExternalEditInstrumentedTest` — `queryDocument` returns metadata **without decrypting**; read-only close → no version; error close → no version; clean write-close → **exactly one** new version + temp wiped; **decrypt-from-cache without network when cached**; **fallback to network on cache miss** ✅✅✅✅✅. `FileDecryptorTest` (round-trip/tamper/truncation) ✅. VM tests: edit-when-downloaded → straight to editor; not-downloaded → queue+await then edit; folder/no-version/offline → disabled; no-app/failed → snackbar ✅.

### Manual
| # | Steps | Expected |
|---|---|---|
| D1 | File actions sheet → **Edit** on a downloaded file | Opens the OS editor chooser; the file opens in the chosen app as an ordinary file. |
| D2 | **Edit** on a NOT-downloaded file | Downloads first (progress in the Sync feed), then opens the editor once complete. |
| D3 | Modify + save + **close** in the editor | A **new version** of the SAME file is created (check version history); the file's `currentVersion` advances. |
| D4 | Open read-only / close without editing | **No** new version is created. |
| D5 | Edit a file type no app handles | A snackbar ("No app can edit this file") fires — no silent failure. |
| D6 | **Edit while offline** | Blocked with a snackbar (a new version can't be uploaded offline). |
| D7 | 🤚 Security — during an edit session | `adb … run-as` the app's `no_backup/edit_temp/` shows the decrypted temp ONLY while the editor holds it; after close it is **wiped**. The provider is system-only (`MANAGE_DOCUMENTS`) — other apps can't enumerate the vault. |
| D8 | 🤚 Crash recovery | Force-stop the editor mid-edit, relaunch the app → the orphan temp is swept (24h TTL); no version written. |

---

## 5. Cross-feature flow (the full round-trip)

| # | Steps | Expected |
|---|---|---|
| X1 | Upload a file → it commits → **Download** it → it lands in Offline Files → **Edit** it → close → new version → the new version is **uploaded** (pill/Sync feed shows the upload) → it appears with the advanced version. | The whole encrypt → download(decrypt-on-access) → edit → re-encrypt-as-new-version loop works end-to-end with one master key, all ciphertext at rest. |

---

## 6. Integration tests added in this PR

All `androidDeviceTest` (real Room / real DataStore, only the network seam faked) — **11/11 pass on emulator**. Run: `./gradlew :composeApp:connectedAndroidDeviceTest`.

| Test | What it exercises end-to-end |
|---|---|
| **`DownloadRepositoryIntegrationTest`** (5) | Real in-memory `FoldioDatabase` (BundledSQLite) + real `DownloadRepositoryImpl` + real `DownloadDao` + on-disk temp-dir `DownloadCacheStore`; fake `DownloadApiService`. Asserts: `queueDownload` → COMPLETED Room row + ciphertext byte-for-byte on disk (one getUrl + one fetch, no spurious refresh); `observeDownloads()` emits COMPLETED; `evictDownload` → row + cache file gone; fetch-fail → retained FAILED row + reason, no cache; re-queue of COMPLETED is a no-op. |
| **`DownloadMigrationOnDeviceTest`** | REAL on-device v5→v6 migration via `MigrationTestHelper` against the exported `6.json`: seeds a v5 row, runs `MIGRATION_5_6`, asserts the `downloads` table + `index_downloads_fileId` exist and the v5 row survives. (Closes the gap the commonTest SQL-pin test's KDoc flagged.) |
| **`SettingsPreferencesIntegrationTest`** (5) | Real `PreferenceDataStore` file IO (mirrors `PlatformModule.android`): themeMode / autoLockTimeout / backgroundSync round-trip, documented defaults when unwritten, and **values survive a store re-open** (process-restart analogue). |

Test-infra deps added to the `androidDeviceTest` source set only (not prod): `room-testing`, `sqlite-bundled`, `datastore-preferences-core`.

---

## 7. Known gaps / not-automatable here
- commonTest **execution** is blocked by the `Clibsodium` iOS-sim link issue — VM/unit tests are **compile-verified**; executed logic is covered by the instrumented mirror where it matters.
- **FileBrowser file-actions Compose-robot e2e** — NOT wired: the Compose UI-test artifacts aren't in the `androidDeviceTest` source set, and `FileContextMenu` is a `private` composable reachable only through the paging-backed screen (first-frames as `LoadState.Loading`). The Download/Edit dispatch + enablement gating (`type != FOLDER && currentVersionId != null` for Download; `+ !isOffline && !isEditGating` for Edit) is covered at the **ViewModel/action level** + manually (A1, C1, D1–D6). Wiring `ui-test-junit4`/`ui-test-manifest` into the source set is a possible follow-up.
- Live download/edit round-trips (C1–C6, D1–D8, X1) fake the network seam → need an **authenticated session + real backend file** (manual, or a future authenticated instrumented suite).
- **True process death** — the Settings store-reopen test is the closest analogue; a genuine app-kill/restart persistence check (C5) stays manual.
- Backlog (`docs/pending/figma-impl-gaps.md`): Settings tablet master-detail, External-Edit UX Figma, light-mode visual QA, the pill representing downloads.
