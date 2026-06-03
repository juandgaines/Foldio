# ADR-020: External-Edit — SAF DocumentsProvider; edit captured on CLOSE as a new version

**Status:** Accepted (4-feature program; Phase 0.0) — **mechanics verified on device 2026-05-27**
**Date:** 2026-05-27
**Related:** [ADR-019](./019-downloads-custom-downloader-decrypt-on-access.md) (shared `FileDecryptor`; download-gating), [ADR-021](./021-client-owned-file-and-version-ids.md) (the `existingFileId` a new version is sealed against), [ADR-011](./011-worker-accessible-master-key.md) (key access), [ADR-013](./013-persistent-temp-cipher-store.md) (app-private cipher store); spec `005-file-versioning`, `007-conflict-resolution`, `015-security`

## Context
The app has no built-in editor. Users must edit vault files with whatever third-party Android app handles the type, and every edit must return as a **new encrypted version**. The existing SAF **client** role (ingestion: user picks a file → stored as the first version, `FilePicker.android.kt`) is a one-time snapshot and **stays unchanged**. Editing is the opposite, **provider** role (data out → back in) over the same vault.

The user settled the crypto model: **use the current implementation** — content sealed AES-256-GCM directly under the master key with `versionId` in the nonce derivation (`ChunkCipher.kt`). Versions are already cryptographically independent because `versionId` salts every nonce. **Per-file/per-version DEK envelope is explicitly NOT v1** (future hardening). A new version is minted by the existing upload pipeline: `UploadRepository.upload(modifiedBytes, baseVersionId = currentVersionId)` → `/uploads/initiate` OCC → server `ContentVersion` (409 on conflict, spec 007).

## Decision
Implement an Android **`DocumentsProvider`** (androidMain), registered in the manifest with `android:permission="android.permission.MANAGE_DOCUMENTS"` + a `DOCUMENTS_PROVIDER` intent-filter so **only the system binds**; the system mediates scoped, temporary URI grants to editors.

- **Metadata only on query.** The provider exposes vault entries as documents (name, mime, size, `FLAG_SUPPORTS_WRITE`). Plaintext size comes from `ItemEntity` — **no decryption during metadata queries.**
- **Entry point = "Edit" in the file actions bottom sheet** (`FileBrowserScreen.kt`), app-initiated (file id known), not the system picker. **Download-gating:** if the file is offline-available (ADR-019 cache) → edit directly; else `queueDownload` first (progress shows in the Sync feed, ADR-018), then edit on completion.
- **Edit round-trip:** app fires `ACTION_EDIT` with a single temp R/W grant keyed by the stable document id → editor opens via the content resolver → `openDocument` decrypts the cached ciphertext to an **app-private no-backup temp** via the shared `FileDecryptor` (ADR-019) and returns a file handle + close-listener.
- **Version is created on CLOSE, not save.** When the editor closes the handle, the listener reads the modified temp plaintext, encrypts it as the **next version of the same entry** via `upload(baseVersionId = currentVersionId)`, calls `notifyChange`, then **securely wipes the temp and revokes the grant.**

## Implementation mechanics (verified on device, 2026-05-27)

This is the actual handshake — how a foreign app receives, edits, and returns our encrypted content. Five OS-mediated steps:

1. **Share (grant a scoped URL).** The app builds a `content://<pkg>.edithub/document/<fileId>` URI (`DocumentsContract.buildDocumentUri`) and fires `Intent.ACTION_EDIT` carrying `FLAG_GRANT_READ_URI_PERMISSION | FLAG_GRANT_WRITE_URI_PERMISSION`, wrapped in `Intent.createChooser` so the user picks the target app. The grant is **single, temporary, non-persistable** and dies with the editor task. The provider is `MANAGE_DOCUMENTS`-gated, so only the system binds it; the editor reaches the document only through the resolver via this grant, never the provider directly.

2. **Receive (the editor opens the document).** The editor calls `contentResolver.openFileDescriptor(uri, mode)`, routed to `DocumentsProvider.openDocument(documentId, mode, signal)`. **The editor — not us — chooses the mode.** A write-capable editor opens `"rwt"`/`"rw"`/`"w"`; a viewer opens `"r"`. We capture `writable = mode.contains('w')`.

3. **Decrypt-to-temp (how the foreign app gets plaintext).** On open we decrypt the at-rest ciphertext envelope (cache-first via `DownloadCacheStore`; network fallback via `FileContentResolver.loadPlaintext` → 15-min presigned fetch) with the shared `FileDecryptor` (ADR-019), write the plaintext to an **app-private no-backup temp** (`no_backup/edit_temp/<docId>`), and return `ParcelFileDescriptor.open(temp, parseMode(mode), callbackHandler) { … }`. The editor reads/writes that fd as an ordinary file — it **never sees ciphertext and never holds the master key.** Decryption runs on a binder thread (SAF is synchronous; bridged with `runBlocking`), off the main thread.

4. **Edit (entirely in the foreign app).** The editor mutates the temp through the fd. A write-capable editor opening `"rwt"` truncates and rewrites; on `Save` it flushes to the same fd, so the bytes change in *our* temp because the fd points at it. (A read-only editor opens `"r"`, so its `Save` can only Save-As elsewhere — see editor compatibility.)

5. **Capture a new version on CLOSE (not on save).** When the editor closes the fd, the `ParcelFileDescriptor.OnCloseListener` fires on a dedicated `HandlerThread` (never the binder thread holding the fd). It branches on `writable && error == null`:
   - **clean write-close** → `ExternalEditCoordinator.captureNewVersion(docId)` reads the modified temp and re-encrypts it as the **next version of the same entry** via `upload(baseVersionId = currentVersionId, existingFileId = item.id)` (the `existingFileId` is the ZK §10 fix — ADR-021), then `notifyChange`.
   - **read-only or close-with-error** → `discard(docId)`, no version.
   - Either branch **securely wipes the temp** in a `finally`, so plaintext never outlives the session.

   `tempSizeOnClose` (logged) vs the decrypted size is the diagnostic that the editor wrote back to *our* fd rather than to a copy.

### Verified device cases (2026-05-27 / 2026-05-28)
- **Text edit, write-capable editor** (`file.txt`, QuickEdit `com.rhmsoft.edit`, 2026-05-27): `ACTION_EDIT` → `openDocument mode='rwt' writable=true` → decrypted 31 B → editor wrote back (`tempSizeOnClose=55`) → `new version enqueued`. Round-trip ✅.
- **Binary/image, network path** (`*.png`, view, 2026-05-27): cache MISS → `loadPlaintext` fetched a 115174-B envelope → decrypted 115146 B → opened `writable=false` (view-only) → no version. Confirms decrypt-on-access works for binary + the network leg ✅.
- **Acode device re-verification** (`file.txt`, `com.foxdebug.acodefree`, 2026-05-28): `ACTION_EDIT` → `openDocument mode='r' writable=false` → decrypted 66 B → close with `writable=false`, no version. **Acode is read-only for ACTION_EDIT content URIs** — same behaviour as Markdown Editor. (The user re-verified with QuickEdit in the same session, which still opens `mode='rwt'` and rounds the edit through cleanly — `tempSizeOnClose=76`.)

### Download (save-as) — why `SafSaveAsBridge` exists (W5' preview pivot — #172)

W5' added a second SAF surface to the same module: `ExternalEditor.download(...)` (`AndroidExternalEditor.kt`). The user picks a destination via the system's `ACTION_CREATE_DOCUMENT` save-as picker, and the file's decrypted plaintext is copied to that destination URI. Unlike Edit (which goes *out* through our `DocumentsProvider`), Download goes *in* through `ActivityResultContracts.CreateDocument` registered by the host Activity.

That introduces a structural tension:

- **`AndroidExternalEditor` is a Koin `single`** — process lifetime, no Activity reference. It exists so any feature ViewModel can call `view()` / `download()` without coupling to the navigation host.
- **`ActivityResultLauncher` for `CreateDocument` must be registered during the Activity's `STARTED` lifecycle** (AndroidX lifecycle rule; lint enforces). A process-lifetime singleton cannot own a launcher — registration would either skip the lifecycle gate or leak the Activity.

The fix is the same indirection pattern Wave-1 introduced for biometric prompt: **`BiometricActivityHolder`** (`composeApp/src/androidMain/.../auth/platform/BiometricActivityHolder.kt`) — a process-scoped service that stores a `WeakReference<FragmentActivity>` so `MasterKeyStore` can drive `BiometricPrompt` without compile-time coupling to `FragmentActivity`. `MainActivity.onResume` binds itself; `onPause` clears the slot; biometric calls that arrive while no Activity is foregrounded fail closed with `UNAVAILABLE`.

`SafSaveAsBridge` (`externaledit/data/SafSaveAsBridge.kt`) is the same shape adapted for save-as:

| Concern | `BiometricActivityHolder` | `SafSaveAsBridge` |
|---|---|---|
| Held reference shape | `WeakReference<FragmentActivity>` | `@Volatile` lambda `(displayName, mimeType) -> Unit` (captures the registered launcher) |
| Bind / unbind site | `MainActivity.onResume` / `onPause` | `MainActivity.onCreate` (after `registerForActivityResult`) / `onDestroy` |
| Reentrancy contract | One outstanding prompt at a time — Activity ownership | One outstanding save at a time — explicit `Mutex.withLock` |
| Behaviour when no Activity is bound | `BiometricUnwrapFailure.UNAVAILABLE` | `requestSave` returns `null` (treated as user-cancelled — safer than silently dropping) |
| Result delivery | Async via `BiometricPrompt.AuthenticationCallback` | Async via `CreateDocument` launcher callback → `deliverResult(uri)` → `CompletableDeferred.complete(uri)` |

The W5'-era refactor (EXT-005) tightened this further by introducing the **`SaveAsPicker` domain interface** in `externaledit/domain/`. `AndroidExternalEditor` depends on the interface, not the concrete `SafSaveAsBridge` — `Module.android.kt` binds the concrete impl to the interface. The provider class stays internal to `data/`; the domain class has zero data-layer imports. This satisfies the project's clean-arch rule that domain code never reaches into data-layer concrete types (caught by the external claude-review CI on PR #198, round 2).

**Cancellation safety.** The `requestSave` body wraps `deferred.await()` in a `try/catch (CancellationException) { pending = null; throw }` block so a late `ActivityResult` arriving after the caller scope was cancelled cannot complete a stale deferred. The `pending` slot is also cleared in `finally` if the deferred completed normally. Deduplicated against race conditions where the result lands after the Activity was destroyed: `deliverResult` is tolerant of a null `pending` (logs + returns).

**Why not `WeakReference<MainActivity>` directly (per `BiometricActivityHolder`)?** The launcher lambda is the unit of work the bridge needs to invoke — capturing the Activity by reference would require the bridge to look up the launcher each call, AND would expose Activity-typed code into `externaledit/data` (currently the bridge has zero Android Activity types in its signature surface beyond `Uri`). Storing the launcher lambda is the smaller, less-coupled choice. The bind/unbind discipline of `MainActivity.onCreate` / `onDestroy` provides equivalent safety to a `WeakReference` GC sweep — provided the Activity is well-behaved, which we control.

**Future evolution.** If a second screen ever needs to drive a save-as picker (e.g., a non-Main host activity), the bridge generalises trivially — `bindLauncher` accepts the new lambda, the new Activity owns the launcher registration. The bridge itself is host-agnostic.

### Editor compatibility (the real constraint)
In-place write-back over a handed `ACTION_EDIT` content URI is **editor-dependent and outside our control** — we grant write and advertise `FLAG_SUPPORTS_WRITE`, but the editor decides whether to open for write. The table below lists ONLY editors that have been **device-verified** in this session; assumptions about other editors are explicitly out — when someone tests a new one, add a row with the date.

| Editor | Open mode | Save behaviour | Verified |
|---|---|---|---|
| `com.rhmsoft.edit` (QuickEdit) | `rwt` (write) | Writes back to our fd → **new version minted** ✅ | 2026-05-27, 2026-05-28 |
| `com.foxdebug.acodefree` (Acode) | `r` (read-only) | Never requests write → "Save a copy" only ❌ | 2026-05-28 |
| `com.adeeteya.markdown_editor` (Markdown Editor) | `r` (read-only) | Never requests write → "Save a copy" only ❌ | 2026-05-27 |

**Currently QuickEdit is the only verified-write-capable editor.** Acode was previously assumed to be write-capable on the strength of its reputation as a code editor; that assumption did not survive device testing — it opens `mode='r'` for handed `ACTION_EDIT` content URIs, just like Markdown Editor.

Conclusion: the round-trip is correct and proven; the user-facing answer is **"use the Edit action + a write-capable editor (currently QuickEdit)."** A read-only `ACTION_VIEW` launch ("Open with…" / Offline Files tap) grants read only — a write-capable editor opening *that* then fails its own save with `IOException: permission denied`, which is expected. **Backlog (`docs/pending/figma-impl-gaps.md`):** detect a read-only open of an Edit-intent and surface a "this editor can't save changes back" hint / recommend QuickEdit.

## Invariants / security
- Decryption targets **app-private storage only** (internal/no-backup) — never shared/external.
- Exactly one editor per decrypted file via a single temporary grant, revoked on completion.
- All crypto off the main thread. Plaintext window minimised (wipe immediately after sealing; flash erasure is best-effort, so short lifetime is the real protection). **Plaintext never in logs.**
- **Per-document lock** serialises concurrent edits. **Read-only** opens produce no version. **Close-with-error** produces no version. **Orphaned temps** (editor crash / never-close) are swept on next launch (directory sweep + TTL).
- Accepted limitation: while the editor holds the file, plaintext exists in the app cache and the editor's process — the OS provides no cryptographic control once handed off.

## Consequences
- **Common code:** reuse the existing entry/version model (`ItemEntity` + server `ContentVersion` + `currentVersionId`), `ChunkCipher`, and the upload pipeline. **No new DEK storage** (settled model).
- **Android-only.** iOS (File Provider extension) + desktop (temp file + default-app launch + filesystem watcher) are separate future implementations, not shared logic.
- **Future hardening:** a proxy file descriptor serving reads/writes on demand (decrypt/re-encrypt in memory, no full plaintext on disk) — requires a chunked seekable layout. Per-version DEKs would make per-version revocation/sharing feasible. Both tracked, out of v1.

## References (official Android documentation)
Each mechanic above maps to a documented Android API/contract (all links verified `200 OK`, 2026-05-27):

| Mechanic (step) | Official documentation |
|---|---|
| Custom `DocumentsProvider` exposing documents (steps 1–3) | [Build a custom document provider](https://developer.android.com/guide/topics/providers/document-provider) · [`DocumentsProvider` reference](https://developer.android.com/reference/android/provider/DocumentsProvider) |
| `MANAGE_DOCUMENTS` so only the system binds the provider (step 1) | [`Manifest.permission.MANAGE_DOCUMENTS`](https://developer.android.com/reference/android/Manifest.permission#MANAGE_DOCUMENTS) |
| Building the document `content://` URI (step 1) | [`DocumentsContract`](https://developer.android.com/reference/android/provider/DocumentsContract) |
| `ACTION_EDIT` + temporary URI permission grants (`FLAG_GRANT_READ/WRITE_URI_PERMISSION`) (step 1) | [Intents and intent filters — granting URI permissions](https://developer.android.com/guide/components/intents-filters) · [`Intent` reference](https://developer.android.com/reference/android/content/Intent) · [Share a file / grant access to content URIs](https://developer.android.com/training/secure-file-sharing/share-file) |
| Editor opens the document; provider receives `openDocument(id, mode, signal)` (steps 2–3) | [`DocumentsProvider.openDocument`](https://developer.android.com/reference/android/provider/DocumentsProvider) · [Open files using the Storage Access Framework](https://developer.android.com/training/data-storage/shared/documents-files) |
| Returning a `ParcelFileDescriptor` with an `OnCloseListener` to mint a version on CLOSE (steps 3, 5) | [`ParcelFileDescriptor.open(File, int, Handler, OnCloseListener)`](https://developer.android.com/reference/android/os/ParcelFileDescriptor) · [`ParcelFileDescriptor.OnCloseListener`](https://developer.android.com/reference/android/os/ParcelFileDescriptor.OnCloseListener) |
| `<queries>` package-visibility so the chooser can resolve handler apps (Android 11+) | [Package visibility filtering](https://developer.android.com/training/package-visibility) |
