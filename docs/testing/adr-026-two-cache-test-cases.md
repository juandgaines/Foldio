# ADR-026 — Two-cache architecture + offline-edit conflict semantics: PR test cases

Manual verification checklist for the ADR-026 PR. Goes alongside the
device-test results when reporting merge readiness.

**Branch:** `feature/w5-prime-preview-pivot-conflict-ui`
**ADR:** [026 — Two-cache architecture + offline-edit conflict semantics](../decisions/026-edit-envelope-cache-and-offline-edit.md)

## ⚠ UI access conventions (don't get tripped up here)

| Gesture / control | Action |
|---|---|
| **Single-tap** on file row | **View** (read-only, opens SAF chooser). Editor accepting writes will 500 on save — that's intentional + tracked as #200. |
| **Long-press** on file row | **Multi-select** (batch mode). NOT the way to reach Edit. |
| **Kebab ⋮** on the file row | **Context menu** — this is where Edit / Download / Rename / etc. live. **Use this for every "Edit" step below.** |
| **"Available offline" toggle** | Lives inside the kebab menu. Enabling = Download (persistent cache). |

**Setup:** Install on Device A + Device B with the same user. APK from
the branch HEAD (`./gradlew :androidApp:installDebug`). Sign in on both.

Recommended logcat filter for device-A side:

```bash
adb -s <device-serial> logcat -c
adb -s <device-serial> logcat | grep -iE \
  "ExternalEdit|UploadWorker|WM-WorkerWrapper|EditEnvelopeAligner|EditEnvelopeSweeper|conflict|ConflictRepository|KtorHttp.*initiate|KtorHttp.*complete|UnknownHost|edit_envelope|edit save-back"
```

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
| **C-1** | **Persistent cache hit (no warm needed).** Pin a file via Download. Tap **⋮** on the row → **Edit**. Observe `adb logcat -s ExternalEdit` during open. | First log line shows `cache-hit decrypt` from persistent cache (`downloads.byFileId` hit before the warm cache leg). No `GET /versions/.../download-url` call. | |
| **C-2** | **Warm-cache hit (no persistent pin).** Tap **⋮** on the row → **Edit** on a **non-downloaded** file while online. Close the editor. Tap **⋮** on the row → **Edit** on the same file again. | First Edit-open: network leg fires, side-effect writes the envelope to `cacheDir/edit_envelope_cache/`. Second Edit-open: no `download-url` call; logcat shows the warm-cache leg deciphering locally. | |
| **C-3** | **Warm cache populates on every successful network fetch.** After C-2, `adb shell run-as com.plcoding.foldio ls cache/edit_envelope_cache/` | Exactly one `.bin` file matching `<fileId>_<versionId>.bin`. | |
| **C-4** | **Offline Edit of warm-cached file.** Airplane-mode after C-2. Tap **⋮** on the row → **Edit** on the same file. | Editor opens with the content. No `UnknownHostException` in logcat. | |
| **C-5** | **VAULT_LOCKED is terminal across legs.** (Requires biometric vault lock simulation.) Force-lock the vault, then tap **⋮** → **Edit** on a warm-cached file. | Edit-open fails fast (one `VAULT_LOCKED` log line); no network fallback fires. | |
| **C-6** | **MALFORMED on warm falls through to network.** `adb shell run-as com.plcoding.foldio` then truncate a warm-cache `.bin` file. Tap **⋮** on the row → **Edit** on that file while online. | Logcat shows MALFORMED on warm leg → fallthrough → successful network fetch. Editor opens with correct content. | |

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
| **E-1** | **Warm → persistent promotion.** Tap **⋮** on the row → **Edit** on a file (online, no prior Download). Close editor. Now tap Download on the same file. Observe `adb logcat -s DownloadRepository` + `adb shell run-as com.plcoding.foldio find files/ cache/ -name "<fileId>_<versionId>.bin"`. | No `GET /versions/.../download-url` call during Download. Bytes appear under `filesDir/download_cipher_cache/` (NOT cacheDir). Warm-cache entry under `cache/edit_envelope_cache/` is gone. Room shows a `downloads` row at COMPLETED. | |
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
| **I-1** | **Online, server ahead → auto-refresh.** Pin a file via Download on Device A. From Device B, upload a new version of that file. On Device A (still online), tap **⋮** → **Edit** on the pinned file. | Logcat shows `pinned … is at <v1> but server currentVersionId=<v2> — refreshing persistent cache` followed by a `download-url` call. After refresh, Edit opens with `v2` content. The download row's `versionId` is now `v2`. | |
| **I-2** | **Online, server equal → no refresh.** Pin a file on Device A. No concurrent device activity. Tap **⋮** on the row → **Edit**. | No `refreshing persistent cache` log line; no `download-url` call. Edit opens immediately. | |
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
conflict resolution path that already shipped in PR #198 fix-loops 1k–1n
PLUS the device-test fix loops 1p (Worker retry on network) + 1q
(EditEnvelopeAligner lifecycle) + 1r (Keep Mine baseVersionId on
`/complete`).

Three different paths produce the same conflict outcome:

- **X-1 / X-2 / X-3** — Pinned file + Device A offline. The most
  deterministic case. Exercises persistent cache hit + fix-loop 1p
  Worker retry across the offline window + fix-loop 1r `/complete`
  baseVersionId.
- **S1** — Neither device pinned, simultaneous online edit. Race-y but
  shippable. Exercises both warm-cache legs + OCC pin-survives-SSE
  invariant.
- **S2** — A pinned, B not, simultaneous online edit. Asymmetric path.
  Exercises persistent cache on A + warm cache on B + Phase I no-op
  check + OCC pin invariant.

All three converge on the same 409 → D1 dialog → CTA flow; the CTA
matrix at the bottom of this section applies to all of them.

### X-1 / X-2 / X-3 — Pinned + offline (deterministic)

| # | Step | Expected | Result |
|---|---|---|---|
| **X-1.1** | Device A: tap **⋮** on the file → **Available offline** ON. Wait for download COMPLETED in Sync screen. | Sync row → COMPLETED. `adb … sqlite3 databases/foldio.db "SELECT length(wrappedDek) FROM downloads;"` > 0. | |
| **X-1.2** | A: **Airplane mode ON** | Airplane icon in status bar. | |
| **X-1.3** | A: tap **⋮** → **Edit**. Modify content → save → exit. | QuickEdit opens with V1 from persistent cache (no `download-url` call). On close: logcat shows `edit close: docId=… pinned=V1 currentAtClose=V1 → baseVersionId=V1` (Phase G), then `enqueued ExternalEditUploadWorker`, then **`edit save-back: transient network failure for … — preserving temp + scheduling retry (ADR-026 §6)`** + `Worker result RETRY` (fix-loop 1p). | |
| **X-1.4** | A: open Sync screen | Upload row visible, state **Queued** or **Retrying** (NOT Failed). | |
| **X-1.5** | B: tap **⋮** → **Edit**. Modify (different text) → save → exit. | Upload completes within ~2-3 s. (on B) `/uploads/initiate` body has `baseVersionId=V1` → `RESPONSE 200`. Server now at V2. | |
| **X-1.6** | A: **Airplane mode OFF** | Connectivity returns. | |
| **X-1.7** | A: wait ~10-30 s | Sync row turns into a Conflict row (amber, "{filename} · Conflict · 2 versions"). Logcat: `KtorHttp REQUEST …/uploads/initiate` body `baseVersionId=V1` → `RESPONSE 409` → `ConflictRepository … D1 conflict synthesized`. | |
| **X-1.8** | A: tap the Conflict row | D1 dialog opens — Your version vs Server version, 3 CTAs vertically stacked. | |
| **X-1 / Keep Mine** | A: tap **Keep Mine** | Loading spinner → snackbar "Keeping your version" → conflict row clears. Logcat (fix-loop 1r): `/uploads/initiate overwrite=true baseVersionId=<V2>` → `200`, then `/uploads/complete` body **has `baseVersionId=<V2>`** → `200`. Server at V3 = A's offline content. Device B refreshes to A's content within ~5-10 s. | |
| **X-2 / Keep Theirs** | (Reset and re-trigger the conflict.) A: tap **Use Server** | Snackbar "Keeping server version" → conflict row clears. NO new upload. A's local cache eventually refreshes to V2 (next Edit-open Phase I, or SSE-driven Phase J once it ships). | |
| **X-3 / Save as new copy** | (Reset and re-trigger.) A: tap **Save as new copy** | New upload appears in Sync → "{filename} (recovered)" → completes. Parent folder now shows **two files** on both devices: original (V2 = B's edit) + recovered sibling (V1 = A's offline edit, new fileId). | |

### S1 — Neither downloaded, simultaneous online edit (race-y)

**Hypothesis:** both warm-cache miss → both pull V1 from network → both
pin V1 at edit-open → second saver hits 409.

**OCC trick:** open BOTH editors before either saves. Otherwise the
second to open will `freshItemForOpen` past the first's commit and pin
V2 instead, eliminating the race.

| # | Step | Expected | Result |
|---|---|---|---|
| **S1-1** | Both: confirm neither device shows the file in Sync's Downloaded section (kebab → "Available offline" toggle is OFF on both) | — | |
| **S1-2** | A: tap **⋮** → **Edit** — **LEAVE EDITOR OPEN** | QuickEdit opens with V1. Persistent miss → warm miss → network leg fetches → `loadPlaintext: fetched envelope=…`. Warm-cache side-effect write after return. | |
| **S1-3** | B: within ~3-5 s, **⋮** → **Edit** — **LEAVE EDITOR OPEN** | Same shape on B: network leg → V1 → warm cache write. | |
| **S1-4** | A: modify content → save → exit | `edit close: … pinned=V1 currentAtClose=V1 → baseVersionId=V1`. `/uploads/initiate baseVersionId=V1` → 200. `/uploads/complete baseVersionId=V1` → 200. Server at V2 (A's edit). | |
| **S1-5** | A: wait for "Up to date" | — | |
| **S1-6** | B: NOW modify B's still-open editor → save → exit | (on B) `edit close: docId=… pinned=V1 currentAtClose=V2 → baseVersionId=V1` — **Phase G log proves OCC pin survived SSE mid-edit**. (on B) `/uploads/initiate baseVersionId=V1` → **409**. Conflict row on B's Sync screen within ~10-20 s. | |
| **S1-7** | B: tap Conflict row → D1 dialog → pick any CTA + verify per CTA matrix below | — | |

**If S1-6 returns 200 not 409:** SSE delivered V2 to B between S1-2 and
S1-3, so B's `freshItemForOpen` returned V2 → B opened V2, no race.
Look for `edit open: docId=… versionId=V2` on B at step S1-3. Retry
with faster timing OR use the **S1-alt** engineered-offline-on-B
variant (see below).

#### S1-alt — Engineered race using B-offline (deterministic)

| # | Device | Action |
|---|---|---|
| **S1'-1** | Both online | Prime B's warm cache: B taps **⋮** → **Edit** → exit without saving (just open + close). |
| **S1'-2** | B | Airplane mode ON |
| **S1'-3** | A | **⋮** → **Edit** → modify → save → wait for upload 200. Server at V2. |
| **S1'-4** | B (offline) | **⋮** → **Edit** → falls back to cached Item (V1) → warm cache hit → opens V1. |
| **S1'-5** | B | Modify → save → exit. Worker queued + retrying (`preserving temp + scheduling retry`). |
| **S1'-6** | B | Airplane mode OFF |
| **S1'-7** | B | Worker re-fires → 409 → conflict row. Same as S1-6 onward. |

### S2 — A downloaded, B not, simultaneous online edit (asymmetric)

**Hypothesis:** A uses persistent cache, B uses warm cache, both open
V1, conflict on B's save. Verifies Phase I no-op when server hasn't
advanced + fix-loop 1q `EditEnvelopeAligner.onItemVersionAdvanced` on B
after A's commit propagates.

| # | Step | Expected | Result |
|---|---|---|---|
| **S2-1** | A: tap **⋮** → **Available offline** ON → wait for COMPLETED | Sync row → COMPLETED. | |
| **S2-2** | B: confirm B does NOT have the file Downloaded | (no row in B's Downloaded section) | |
| **S2-3** | A: **⋮** → **Edit** — **LEAVE EDITOR OPEN** | QuickEdit opens with V1 from persistent cache. **NO** `KtorHttp REQUEST …/download-url` (cache-hit). **NO** `refreshing persistent cache` log line (Phase I no-op because server still at V1). | |
| **S2-4** | B: within ~3-5 s, **⋮** → **Edit** — **LEAVE EDITOR OPEN** | (on B) network leg fetches V1 + warm-cache write. | |
| **S2-5** | A: modify → save → exit | Same as S1-4. Server at V2. (on A) after the upload, SSE echoes back → `EditEnvelopeAligner.onItemVersionAdvanced` runs but is a no-op on A (no warm entries to drop). | |
| **S2-6** | B: wait for B to receive A's ITEM_VERSION_CREATED echo. Verify in logcat (on B): `EditEnvelopeAligner … onItemVersionAdvanced` then `dao.deleteOtherVersions(fileId, V2)` — drops B's warm entry for V1 (fix-loop 1q). | (on B) `cache/edit_envelope_cache/` no longer contains `<fileId>_V1.bin`. | |
| **S2-7** | B: NOW modify B's still-open editor → save → exit | Same as S1-6 — conflict surfaces on B. | |
| **S2-8** | B: tap Conflict row → D1 dialog → pick any CTA | — | |

**Phase I no-op assertion at S2-3 is critical:** if you see `refreshing
persistent cache` on A at S2-3, server is already at V2 (something
upstream advanced it). Abort + re-upload `file.txt` fresh and retry.

### CTA matrix — applies to X-1, S1, S2 alike

| CTA | Verification on conflicted device | Verification on the other device |
|---|---|---|
| **Keep Mine** | Loading spinner → snackbar "Keeping your version" → conflict row clears. Logcat (**fix-loop 1r assertion**): `/uploads/initiate overwrite=true baseVersionId=<theirsVersionId>` → 200 → `/uploads/complete` body **has `baseVersionId`** → 200. Server now at V3 = conflicted-device's content. | Within ~5-10 s, file shows V3 content. |
| **Use Server** | Snackbar "Keeping server version" → conflict row clears. NO new upload. Conflicted device's local cache updates to V2 content. | No change (was already V2). |
| **Save as new copy** | New upload row in Sync → "{filename} (recovered)" → completes. Parent folder shows **two files**: original (V2) + recovered (your edits, new fileId). | Within ~5-10 s, both files visible. |

### X-4 / X-5 — Negative cases (no false conflicts)

| # | Step | Expected | Result |
|---|---|---|---|
| **X-4** | **No false conflicts on single-device online edits.** Pin a file. Tap **⋮** → **Edit** online, no concurrent device activity. | Phase I auto-refreshes (or no-op if equal). Upload succeeds with `baseVersionId == server's current` on both `/initiate` AND `/complete`. NO conflict surfaces. | |
| **X-5** | **No conflict on edit of warm-cached file with no concurrent device activity.** Tap **⋮** → **Edit** on a non-pinned file online (no concurrent device activity). | Warm cache populates on open; upload succeeds normally. No 409. | |

### Lifecycle alignment cross-check (fix-loop 1q)

After any conflict resolution (any CTA), verify on the conflicted
device:

```bash
adb -s <device-serial> shell run-as com.plcoding.foldio \
  ls cache/edit_envelope_cache/
```

- **Keep Mine / Use Server:** warm-cache `.bin` files for the OLD
  versionId (V1) should be gone (the resolution-triggered SSE fired
  `EditEnvelopeAligner.onItemVersionAdvanced`).
- **Save as new copy:** original fileId's warm cache may or may not be
  there (file wasn't deleted, just version-advanced); the new sibling
  file has no warm cache yet (never opened in Edit).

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

Don't merge until all C, D, E, F, G, I, K, X-1..X-5, S1, S2 cases are
✅ or ⏭️ with explicit justification, **and** the regression block R is
fully ✅. The Keep Mine CTA assertion (`/uploads/complete` body has
`baseVersionId`) is load-bearing for fix-loop 1r — if it's missing,
the Worker silently retry-storms.

The acceptance-verifier and code-reviewer reports should reference this
file by name; phase 6c external review will get a link to it in the PR
description.
