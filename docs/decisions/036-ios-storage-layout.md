# ADR-036 — iOS storage layout: Documents is for user-visible artifacts only

**Status:** Accepted
**Date:** 2026-07-15
**Supersedes:** the implicit "everything goes in `Documents`" convention established across ADR-013, ADR-019, ADR-028 and ADR-030.

## Context

#298 added `UIFileSharingEnabled` + `LSSupportsOpeningDocumentsInPlace` to `Info.plist` so exports would appear in Files → On My iPhone → Foldio. Those two flags expose the **entire** `Documents` directory — and nearly every Foldio artifact lived there: `foldio.db` (+ `-wal`/`-shm`), `foldio.db.key`, `session.preferences_pb`, `upload_temp_cipher/`, `download_cipher_cache/`, and `external_edit_plaintext/`.

Apple states the precondition as an ordering, not advice ([Tech Talk 204](https://developer.apple.com/videos/play/tech-talks/204/)): *"Once you have verified that your Documents directory only contains files that should be exposed, the Files app can show them…"*. #298 set the flags without doing that verification. Apple DTS ([132021](https://developer.apple.com/forums/thread/132021)) confirms there is no hide-after-the-fact option: *"A better option is to not put those items within the Documents directory."*

This is a confidentiality and integrity problem, not tidiness:

- `external_edit_plaintext/` holds **decrypted plaintext**, was user-browsable, and was not backup-excluded — against "all locally cached files encrypted at rest" (`docs/spec-sections/015-security-spec.md`).
- A user tidying up in Files could delete `foldio.db` or an in-flight upload blob **out from under a running BGTask**.
- The backup posture was **inverted for an E2EE vault**: plaintext exports in `Downloads/` had *no* exclusion at all, while the encrypted DB was excluded.
- `DatabaseFactory` excluded only `foldio.db`, leaving `-wal`/`-shm` backup-eligible. SQLite: *"If a database file is separated from its WAL file, then transactions that were previously committed to the database might be lost, or the database file might become corrupted."* A restored device got an orphan WAL.

Android needed no equivalent change — its app-private dirs (`filesDir`, `cacheDir`, `noBackupFilesDir`) are invisible by construction, and exports go to public `Download/Foldio/` via MediaStore. Android is the reference, not the target.

## Decision

**`Documents/` is reserved for user-visible artifacts.** The mapping to Android's model:

| Role | Android | iOS |
|---|---|---|
| Private durable state | `filesDir` | `Library/Application Support/<bundle-id>/` |
| Evictable warm cache | `cacheDir` | `Library/Caches/` |
| Plaintext staging | `noBackupFilesDir/edit_temp` | `tmp/` |
| User-visible export | MediaStore `Download/Foldio/` | `Documents/Downloads/` |

Resulting layout — **Files shows `Foldio → Downloads` and nothing else**:

| Artifact | Before | After |
|---|---|---|
| `foldio.db` (+ `-wal`/`-shm`), `foldio.db.key` | `Documents/` | `AppSupport/<bundle-id>/` |
| `session.preferences_pb` | `Documents/` | `AppSupport/<bundle-id>/` |
| `upload_temp_cipher/` | `Documents/` | `AppSupport/<bundle-id>/` |
| `download_cipher_cache/` (incl. `.part`, `.resume`) | `Documents/` | `AppSupport/<bundle-id>/` |
| `external_edit_plaintext/` | `Documents/` | `tmp/` |
| `edit_envelope_cache/` (warm) | `Caches/` | unchanged |
| `export_cipher/` | `AppSupport/` | unchanged |
| `Downloads/` (user-visible) | `Documents/` | unchanged — **gains backup exclusion** |

`Library/Application Support` does not exist by default and is created with intermediates. It is named with the bundle identifier per Apple: *"consider naming the directory with the app's bundle identifier to avoid potential conflicts with directories the system may create there."* It is never exposed by file sharing ([QA1699](https://developer.apple.com/library/archive/qa/qa1699/_index.html)).

`core/data/IosAppDirectories.kt` is the single source of truth for these roots. Before it, every call site hand-rolled `NSFileManager.URLForDirectory(...)` — which is exactly how `IosExportEngine` came to carry its own copy of the download-cache path.

### Rules

1. **Purge and backup are orthogonal.** Location decides purging; location + flag decides backup. Apple: *"Don't use these directories [tmp, Caches] to exclude nonpurgeable data from iCloud Backup."* Only `Library/**` + the flag gives "not purged, not backed up".
2. **Pinned ≠ prefetch.** Apple's documented lifecycle: *"store them initially in the Caches directory until they are actually used, at which point you could move them to the Application Support or Documents directory."* A user-pinned offline file **is** "actually used" → App Support + excluded. **Speculative prefetch belongs in Caches.** If this boundary drifts, the placement becomes a real violation.
3. **Mark the directory, not the files.** Apple's sanctioned idiom, and the only approach that can't lose the flag to an atomic replace or race SQLite's creation of the WAL.
4. **Re-apply the flag every launch, idempotently.** `NSURLIsExcludedFromBackupKey` is an xattr on the directory *inode*: delete-and-recreate the directory and it is **silently gone, with no error**. Apple: *"Because certain file operations can reset resource values, make sure you set an excluded file's resource values each time you save it."* This is the load-bearing risk, and `IosAppDirectories.prepare()` runs from `startKoinIfNeeded` on every launch — foreground and background relaunch alike.
5. **Order is mandatory:** create dir → mark dir → create files. `setResourceValue` throws if the node doesn't exist. Hence `prepare()` runs *before* `initKoin`.
6. **The flag is hygiene, not a security boundary.** Apple is explicit that it *"exists only to provide guidance… not a mechanism to guarantee"*. **SQLCipher is the confidentiality boundary.** The flag exists to satisfy Apple's hard must — *"Any file that can be re-created or downloaded must be excluded from the backup"* — and to keep the DB + Keychain key lifecycle local to one device.

### Why plaintext goes to `tmp/`

`tmp/` is **unconditionally** not backed up — there is no xattr to lose, so it is immune to rule 4. Purge-after-hand-off is harmless because **iOS has no save-back path**: all three `IosExternalEditor` entry points are one-way (`view` → QuickLook read-only; `download`/`edit` → `UIActivityViewController`, which takes a **copy** — [NSItemProvider](https://developer.apple.com/documentation/foundation/nsitemprovider) *"writes a copy of the file's data to a temporary file"*). Nothing re-reads the plaintext. A true round-trip needs the File Provider extension tracked in ADR-030; if that lands, this decision must be revisited.

The dismiss-wipe stays, and a **launch sweep** backstops it: `completionWithItemsHandler` does not fire on every cancellation path, and "Save to Files" may copy after dismiss. Cleanup cannot be synchronous — deleting at sheet-presentation time yields an empty share.

### Why `Downloads/` stays in `Documents/`

There is no shared, app-writable public folder on iOS and no MediaStore equivalent. `Documents/` + both flags is Apple's literal recipe for local file sharing, and Firefox iOS ships the identical `Documents/Downloads` path. A File Provider extension is not a rebuttal — it *mounts* a remote tree, and a headless extension can't unlock an E2EE vault.

`Documents/Downloads/` is **created eagerly at launch** (as Firefox does in `Profile.swift`): the target layout leaves `Documents` otherwise empty on a fresh install, and an empty `Documents` may not surface the app in Files at all.

## Consequences

- **No migration — intentional.** `prepare()` runs a one-shot, best-effort **sweeper** that deletes the old `Documents` residue; it does not move it. Upgraders who don't delete the app are logged out and re-download offline pins. The sweeper exists so TestFlight upgraders' private files stop being browsable, not to preserve state. Precedent: Firefox's `AdsClientDocumentsDirectoryMigration.swift`.
- **`IosDeviceStorageProvider.appDataBytes` now sums both persistent roots** (App Support + Documents). Enumerating Documents alone would have silently under-reported to roughly the size of the user's exports.
- **App Support counts toward the user-facing "Documents & Data" total** (Caches/tmp don't). Pinned offline files appearing in Settings → Storage is arguably correct.
- **`IosExportEngine.cachePathFor` now delegates to `IosFileDownloadCacheStore.binPathFor`.** It previously hand-rolled the same layout, which would have silently missed every export cache-hit once the directory moved. Duplicated path builders are the failure mode this ADR's single-source-of-truth rule exists to prevent.
- **A hygiene invariant test** (`IosAppDirectoriesHygieneTest`) asserts that exercising the real stores adds nothing to `Documents` but `Downloads/`, that both roots read back as backup-excluded (treating an unset value as failure, not just `false`), and that `prepare()` re-applies the flag after a delete-and-recreate. Firefox needed a migration *after the fact*; the test is the cheaper version of that lesson.
- **Not justified by App Store rejection risk.** No current normative source exists — App Review §2.5.1/§2.5.2 contain no storage rule, and the "Data Storage Guidelines rejection" lore is iOS 5–6 era. The justification is confidentiality plus Apple's backup "must".

## Alternatives rejected

- **Hide items inside `Documents`.** No such mechanism exists (DTS 132021).
- **Drop `UIFileSharingEnabled`.** Would regress #298 — exports would no longer be reachable in Files, the feature's entire point.
- **File Provider extension.** New target + app group + entitlements, and a poor fit for E2EE (Dropbox's FPE folder vanishes from Files when its passcode is set — a headless extension can't unlock). Apple's own docs say it isn't needed for local files.
- **`.completeFileProtection` on ciphertext.** Background `URLSession` runs while the device is locked and the file becomes unreadable. `.completeUntilFirstUserAuthentication` is the ceiling for anything a background transfer touches.
- **`URL.downloadsDirectory`.** Compiles on iOS but resolves *inside the sandbox* — a false cognate for Android's MediaStore Downloads.
