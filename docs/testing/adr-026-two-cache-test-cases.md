# ADR-026 — Two-cache architecture + offline-edit conflict semantics: PR test cases

Manual verification checklist for the ADR-026 PR. Goes alongside the
device-test results when reporting merge readiness.

**Branch:** `feature/w5-prime-preview-pivot-conflict-ui`
**ADR:** [026 — Two-cache architecture + offline-edit conflict semantics](../decisions/026-edit-envelope-cache-and-offline-edit.md)

**Setup:** Install on Device A + Device B with the same user. APK from
the branch HEAD (`./gradlew :androidApp:installDebug`). Sign in on both.

## Pre-flight

| # | Step | Expected | Result |
|---|---|---|---|
| **P-1** | First launch after install — observe logcat with `Room\|MIGRATION_12_13\|edit_envelope` filter | Room reports `MIGRATION 12 → 13` applied without error. `edit_envelope_cache` table exists. | |
| **P-2** | `adb shell run-as com.plcoding.foldio ls files/databases/` | `foldio.db` present; no `.bak` / `.tmp` leftovers from migration. | |
| **P-3** | `adb shell run-as com.plcoding.foldio ls cache/` | After at least one file Edit-open: `edit_envelope_cache/` directory exists. Before: directory may or may not exist (sweeper-on-boot is fine either way). | |
| **P-4** | Settings → Storage row visible with the cache-size knob | Existing row, no new label changes. | |

---

## Phase A + B — Foundation (warm-cache schema + interface)

| # | Step | Expected | Result |
|---|---|---|---|
| **A-1** | (Already shipped in foundation commits) v12→v13 migration runs cleanly on **upgrade** from a pre-foundation build | No data loss in other tables (auth, files, sync, downloads). | |
| **A-2** | `adb shell run-as com.plcoding.foldio sqlite3 files/databases/foldio.db ".schema edit_envelope_cache"` (requires SQLCipher CLI with passphrase — alternatively check Room exception traces) | Composite PK `(fileId, versionId)`, columns `wrappedDek`, `byteSize`, `lastAccessedAt`, `createdAt`. | |

---

## Phase C — Cache-hit precedence in `resolvePlaintext`

| # | Step | Expected | Result |
|---|---|---|---|
| **C-1** | **Persistent cache hit (no warm needed).** Pin a file via Download. Tap Edit. Observe `adb logcat -s ExternalEdit` during open. | First log line shows `cache-hit decrypt` from persistent cache (`downloads.byFileId` hit before the warm cache leg). No `GET /versions/.../download-url` call. | |
| **C-2** | **Warm-cache hit (no persistent pin).** Tap Edit on a **non-downloaded** file while online. Close the editor. Tap Edit on the same file again. | First Edit-open: network leg fires, side-effect writes the envelope to `cacheDir/edit_envelope_cache/`. Second Edit-open: no `download-url` call; logcat shows the warm-cache leg deciphering locally. | |
| **C-3** | **Warm cache populates on every successful network fetch.** After C-2, `adb shell run-as com.plcoding.foldio ls cache/edit_envelope_cache/` | Exactly one `.bin` file matching `<fileId>_<versionId>.bin`. | |
| **C-4** | **Offline Edit of warm-cached file.** Airplane-mode after C-2. Tap Edit on the same file. | Editor opens with the content. No `UnknownHostException` in logcat. | |
| **C-5** | **VAULT_LOCKED is terminal across legs.** (Requires biometric vault lock simulation.) Force-lock the vault, then tap Edit on a warm-cached file. | Edit-open fails fast (one `VAULT_LOCKED` log line); no network fallback fires. | |
| **C-6** | **MALFORMED on warm falls through to network.** `adb shell run-as com.plcoding.foldio` then truncate a warm-cache `.bin` file. Tap Edit on that file while online. | Logcat shows MALFORMED on warm leg → fallthrough → successful network fetch. Editor opens with correct content. | |

---

## Phase D — Three-trigger eviction loop

| # | Step | Expected | Result |
|---|---|---|---|
| **D-1** | **Cold-start sweep.** Force-stop app, re-launch. Filter logcat for `EditEnvelopeSweeper`. | `sweep done` log line emits within ~5 s of boot, with `rows`, `totalSize`, `budget` numbers. | |
| **D-2** | **Opportunistic post-write sweep.** Open many small files for Edit until warm cache total > 200 MB. The next open should trigger an opportunistic sweep. | Logcat shows `opportunistic sweep: total=… > budget=… — running`. After sweep, `dao.count()` is bounded; no row count > previous (or oldest evicted). | |
| **D-3** | **MIN_KEEP_ENTRIES floor.** With <12 warm rows, force a TTL window (advance `Clock` — requires test build, OR wait the actual 15 days). | Sweep does not evict — MIN_KEEP holds the floor at 12. | |
| **D-4** | **Android periodic Worker registered.** `adb shell dumpsys jobscheduler | grep -A 2 com.plcoding.foldio` | A periodic job at 24 h interval, tag `EditEnvelopeSweeperWorker`. | |
| **D-5** | **iOS BGAppRefreshTask registered.** (On a real iPhone) Settings → General → Background App Refresh, confirm Foldio is in the list. | App listed; toggle on. | |
| **D-6** | **Orphan cleanup — file without row.** `adb shell run-as com.plcoding.foldio` then `touch cache/edit_envelope_cache/file-fake_version-fake.bin`. Force-stop + restart. | After cold-start sweep, the dangling file is deleted. | |
| **D-7** | **Orphan cleanup — row without file.** `adb shell run-as com.plcoding.foldio` then delete a warm `.bin` file while a Room row points at it. Force-stop + restart. | After cold-start sweep, the Room row is gone (verify by tapping Edit — falls to network, not warm-cache hit). | |

---

## Phase E — Pin elevation

| # | Step | Expected | Result |
|---|---|---|---|
| **E-1** | **Warm → persistent promotion.** Tap Edit on a file (online, no prior Download). Close editor. Now tap Download on the same file. Observe `adb logcat -s DownloadRepository` + `adb shell run-as com.plcoding.foldio find files/ cache/ -name "<fileId>_<versionId>.bin"`. | No `GET /versions/.../download-url` call during Download. Bytes appear under `filesDir/download_cipher_cache/` (NOT cacheDir). Warm-cache entry under `cache/edit_envelope_cache/` is gone. Room shows a `downloads` row at COMPLETED. | |
| **E-2** | **No warm hit → regular fetch.** Tap Download on a never-opened file. | Logcat shows `download-url` + chunk fetch as normal (no pin-elevation branch fires). | |

---

## Phase F — Settings "Clear cache" affordance

| # | Step | Expected | Result |
|---|---|---|---|
| **F-1** | Settings → Storage → Clear cache (after Edit-opening 3-5 files online). | Cache-size row updates to "0 B". `adb shell run-as com.plcoding.foldio ls cache/edit_envelope_cache/` is empty. | |
| **F-2** | **Persistent downloads untouched by Clear cache.** Pin a file via Download. Tap Clear cache. | The Download row is still visible in Offline Files. `filesDir/download_cipher_cache/<fileId>_<versionId>.bin` still present. | |
| **F-3** | **Clear cache is idempotent.** Tap Clear cache twice in a row. | Both calls succeed; second is a no-op (size stays 0). | |

---

## Phase G — Diagnostic log in `captureNewVersion`

| # | Step | Expected | Result |
|---|---|---|---|
| **G-1** | Edit a file (no concurrent device activity). Close the editor. Filter logcat for `edit close`. | Single log line: `edit close: docId=<id> pinned=<v1> currentAtClose=<v1> → baseVersionId=<v1>`. Pinned == currentAtClose == baseVersionId. | |
| **G-2** | While Device A's editor is open on `v1`, have Device B upload `v2`. Close A's editor. | Log line shows `pinned=<v1> currentAtClose=<v2> → baseVersionId=<v1>` — proves the pin held against the SSE update mid-edit. | |

---

## Phase I — Lazy refresh of pinned files on Edit-open

| # | Step | Expected | Result |
|---|---|---|---|
| **I-1** | **Online, server ahead → auto-refresh.** Pin a file via Download on Device A. From Device B, upload a new version of that file. On Device A (still online), tap Edit on the pinned file. | Logcat shows `pinned … is at <v1> but server currentVersionId=<v2> — refreshing persistent cache` followed by a `download-url` call. After refresh, Edit opens with `v2` content. The download row's `versionId` is now `v2`. | |
| **I-2** | **Online, server equal → no refresh.** Pin a file on Device A. No concurrent device activity. Tap Edit. | No `refreshing persistent cache` log line; no `download-url` call. Edit opens immediately. | |
| **I-3** | **Offline, server ahead → no refresh, fall through to existing pin.** Repeat I-1 setup, but airplane-mode Device A before tapping Edit. | No `refreshing persistent cache` log line (networkObserver.isConnected = false); no `download-url` call. Edit opens with the old (`v1`) content. | |
| **I-4** | **Refresh failure → fall through.** Repeat I-1 but with the server returning 500 for `/download-url`. | `refreshDownload failed … falling through to existing pin` log line. Edit opens with old content (no broken behavior). | |

---

## Phase K — Backup posture

| # | Step | Expected | Result |
|---|---|---|---|
| **K-1** | `adb shell bmgr enabled` and `adb shell bmgr list transports` (debug build). Try `adb shell bmgr backupnow com.plcoding.foldio`. | Backup transport responds with "Package not eligible for backup" (because `android:allowBackup="false"`). | |
| **K-2** | (iOS) Connect device + open Console.app. Trigger an iCloud backup. Filter for the SQLCipher DB path. | DB file does NOT appear in the backup file list. | |

---

## Cross-cutting — Conflict-trigger paths

The whole point of the warm cache + lazy refresh. Verifies the
conflict resolution path that already shipped in PR #198 fix-loops 1k–1n.

| # | Step | Expected | Result |
|---|---|---|---|
| **X-1** | **Offline edit of pinned file → reconnect → 409 → Keep Mine.** Device A: pin a file. Airplane-mode A. Edit on A → save → close. Online Device B: edit + save the same file → wait for upload `200`. Re-enable A's network. | Within ~30 s of re-connect: A's `ExternalEditUploadWorker` fires `/uploads/initiate` with A's pinned base → server returns 409 → conflict row appears on Sync screen. Tap → 3-CTA dialog. Tap **Keep Mine** → A's bytes become current server-side. Device B refreshes to A's content. | |
| **X-2** | **Same as X-1 but Keep Theirs.** | Server stays at B's bytes. A's pending row clears. Device A's local persistent cache eventually refreshes to B's version (via SSE → Phase I on next Edit, OR Phase J once it lands). | |
| **X-3** | **Same as X-1 but Save as new copy.** | A's bytes upload as a new sibling file; B's version stays at the original path. | |
| **X-4** | **No false conflicts on single-device online edits.** Pin a file. Edit it online (no concurrent device activity). | Phase I auto-refreshes (or no-op if equal). Upload succeeds with `baseVersionId == server's current`. NO conflict surfaces. | |
| **X-5** | **No conflict on edit of warm-cached file with no concurrent device activity.** Tap Edit on a non-pinned file online. Edit + save. | Warm cache populates on open; upload succeeds normally. No 409. | |

---

## Regression — Existing flows unaffected by ADR-026

| # | Step | Expected | Result |
|---|---|---|---|
| **R-1** | Login + onboarding | Unchanged. | |
| **R-2** | Upload a new file from gallery | Unchanged (no `pending_uploads` regression). | |
| **R-3** | Download a file (no prior Edit) | Unchanged. Phase E pin-elevation branch is skipped (no warm row), normal fetch path runs. | |
| **R-4** | View past version (Read-only `#versionId` SAF docId) | Unchanged. `decryptToTempForVersion` still uses `resolvePlaintext` → may populate warm cache for the past version, which is fine. | |
| **R-5** | Sync feed | Unchanged (warm cache has no Sync feed projection). | |
| **R-6** | Settings → Sign out → re-login | Warm cache + persistent cache wiped on sign-out (uses existing logout pipeline). | |
| **R-7** | App version downgrade prevention | Room migration is one-way `v12 → v13`. Downgrade would refuse to open (Room's default — no `fallbackToDestructiveMigrationOnDowngrade`). Confirm by attempting install of the prior APK. | |

---

## How to record results

For each row above:
- ✅ Pass — write the relevant log snippet or screenshot reference in the
  "Result" column.
- ❌ Fail — capture the log + post in the PR thread with the row number.
- ⏭️  Skipped — note why (e.g. "no iOS device available for K-2").

Don't merge until all C, D, E, F, G, I, K, X cases are ✅ or ⏭️ with
explicit justification, **and** the regression block R is fully ✅.

The acceptance-verifier and code-reviewer reports should reference this
file by name; phase 6c external review will get a link to it in the PR
description.
