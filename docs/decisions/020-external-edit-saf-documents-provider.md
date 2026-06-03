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

### `AndroidExternalEditor` — the app-facing Android entry point

`AndroidExternalEditor` (`externaledit/domain/AndroidExternalEditor.kt`) is the Android `actual` for the commonMain `ExternalEditor` interface. Feature ViewModels (`FileBrowserViewModel`, `HomeViewModel`, `RecentsViewModel`, `FileVersionsViewModel`) inject `ExternalEditor` — on Android, Koin resolves to this class; on iOS, to `IosExternalEditor` (currently FAILED stubs per ADR-020's parity gap).

```kotlin
internal class AndroidExternalEditor(
    private val context: Context,
    private val activityHolder: BiometricActivityHolder,
    private val saveAsPicker: SaveAsPicker,
    private val applicationScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
) : ExternalEditor
```

**Why `internal class` in `externaledit/domain/`:** the commonMain `ExternalEditor` interface is the only callable surface for the app. `AndroidExternalEditor` is the platform-specific implementation — features should depend on the interface, not the impl. Marking it `internal` keeps it scoped to the `externaledit` module on Android.

**Three suspend entry points** — each fires a distinct SAF intent over the same `FoldioDocumentsProvider`:

| Method | Intent | Grant | Doc-id shape | Close semantics |
|---|---|---|---|---|
| `edit(fileId, versionId, …)` | `ACTION_EDIT` | `FLAG_GRANT_READ_URI_PERMISSION \| FLAG_GRANT_WRITE_URI_PERMISSION` | `fileId` (legacy, current-version) | Editor close → provider's close-listener mints new version (writable close-with-no-error branch) |
| `view(fileId, versionId, …)` | `ACTION_VIEW` | `FLAG_GRANT_READ_URI_PERMISSION` only | `"$fileId#$versionId"` (composite, past-version) | Read-only open → provider's close-listener runs the `discard` branch unconditionally. **The R-only grant is the load-bearing security contract for the preview pivot** — even if the editor app tried to mutate, the OS refuses write through the URI permission alone. |
| `download(fileId, versionId, …)` | `ACTION_CREATE_DOCUMENT` (via `SaveAsPicker`) | N/A — user picks a destination URI directly | `"$fileId#$versionId"` for reading the source via the provider | No close-listener involvement — the editor doesn't open our document. We stream plaintext from the provider's read-only fd straight into the user-picked destination via `ContentResolver.openOutputStream`. |

**Shared `launchFromForegroundOrAppContext` helper** (used by `edit` + `view`, NOT `download`):

```kotlin
private fun launchFromForegroundOrAppContext(intent: Intent): LaunchOutcome {
    val activity = activityHolder.current()           // BiometricActivityHolder
    return try {
        if (activity != null) activity.startActivity(intent)
        else context.startActivity(intent)            // FLAG_ACTIVITY_NEW_TASK enabled
        LaunchOutcome.LAUNCHED
    } catch (e: ActivityNotFoundException) { LaunchOutcome.NO_APP }
    catch (e: Exception) { LaunchOutcome.FAILED }
}
```

The Activity-or-context dance reuses `BiometricActivityHolder` (the same `WeakReference<FragmentActivity>` holder `MasterKeyStore` uses — see the `SafSaveAsBridge` section below for the same pattern variant). Preferring the foregrounded Activity keeps the chooser as a clean task; the context fallback only fires if the app is backgrounded between the user's tap and the launch.

**`download` does NOT use the helper** because `ACTION_CREATE_DOCUMENT` needs an `ActivityResultLauncher` (Activity-lifecycle-scoped), which is exactly what `SaveAsPicker` (and its `SafSaveAsBridge` impl below) handles. The save-as flow is fundamentally different — it doesn't fire-and-forget an intent; it suspends until the user picks a destination, then streams.

**MIME consistency — the chooser/provider/grant must agree:**

```kotlin
private fun resolveMimeFor(providedMime: String, displayName: String): String {
    val ext = displayName.substringAfterLast('.', "").lowercase()
    val derivedFromExt = ext.takeIf { it.isNotEmpty() }
        ?.let { MimeTypeMap.getSingleton().getMimeTypeFromExtension(it) }
    return providedMime
        .takeIf { it.isNotBlank() && it != GENERIC_MIME }   // application/octet-stream is too vague
        ?: derivedFromExt
        ?: WILDCARD_MIME                                      // */* — OS offers every app
}
```

The same resolution is duplicated inside `FoldioDocumentsProvider.resolveMime` so the editor app sees the same content type it was picked for. If the two ever drift, the chooser would show editors that the provider then refuses to open under that MIME (silent mismatch). Worth a future consolidation into a shared helper.

**Up-front `NO_APP` detection:**

```kotlin
val handlers = context.packageManager.queryIntentActivities(intent, 0)
if (handlers.isEmpty()) {
    logger.warn("no external editor for effectiveMime=$effectiveMime …")
    return EditLaunchResult.NO_APP
}
```

`queryIntentActivities` runs BEFORE `startActivity`. An empty handler list returns `NO_APP` synchronously instead of dead-ending the user at an empty chooser. The list is also logged with package names so a confused user report ("no app found") is debuggable from logcat without device reproduction.

**Doc-id builder variants:**

```kotlin
private fun buildDocumentUri(fileId: String): Uri =
    DocumentsContract.buildDocumentUri("${context.packageName}.edithub", fileId)

private fun buildDocumentUri(fileId: String, versionId: String): Uri =
    DocumentsContract.buildDocumentUri("${context.packageName}.edithub", composeDocId(fileId, versionId))
```

The `composeDocId` helper (EXT-006 / EXT-017 promotion) is the single canonical encoder; the provider's `parseDocId` is its inverse. Both live in `externaledit/domain/` so the encode/parse pair stays in one place — the Edit flow uses the fileId-only form for back-compat with the original ADR-020 docId shape, while View/Download use the composite form for past-version semantics.

**Download stream pipeline:**

```kotlin
private fun copyDecryptedTo(resolver: ContentResolver, source: Uri, destination: Uri) {
    resolver.openInputStream(source).use { reader ->         // provider decrypts on the fly
        resolver.openOutputStream(destination).use { writer -> // user's chosen URI
            reader.copyTo(writer, bufferSize = COPY_BUFFER_SIZE)
            writer.flush()
        }
    }
}
```

The provider's `openDocument(MODE_READ_ONLY)` decrypts on the fly (cache-first via `DownloadCacheStore`, network fallback via `FileContentResolver`); the InputStream we read from is the plaintext, never ciphertext. `dispatchers.io` wraps the copy. Plaintext bytes are streamed (64 KiB buffer) — never logged, never held in memory beyond the buffer, never landed in any shared location besides the user's explicit destination.

**Diagnostic logging — every launch:**

```kotlin
logger.info("external-edit ext=$ext providedMime=$mime effectiveMime=$resolved handlers=$count [$packages]")
```

Same shape for `edit`/`view`/`download`. Tag is `"ExternalEdit"`. Makes per-flow regressions visible in `adb logcat -s ExternalEdit:*` without needing to attach a debugger or rerun.

### `FoldioDocumentsProvider` — the OS-facing entry point

`FoldioDocumentsProvider` (`externaledit/data/FoldioDocumentsProvider.kt`) is the Android-side surface — the one class the OS actually constructs and binds. Everything else in `externaledit/` is reached *through* this provider via the coordinator-as-delegate pattern below.

**Bootstrap (why dependencies arrive via `KoinComponent`):**

The OS instantiates `DocumentsProvider` subclasses itself via the manifest registration — there is no constructor we own, and Hilt/Koin cannot inject into an OS-instantiated class. The provider extends `KoinComponent` and resolves its deps from the global Koin context with `by inject()`:

```kotlin
internal class FoldioDocumentsProvider : DocumentsProvider(), KoinComponent {
    private val coordinator: ExternalEditCoordinator by inject()
    private val logger: FoldioLogger by inject()
    private val dispatchers: DispatcherProvider by inject()
    private val applicationScope: CoroutineScope by inject(qualifier = ApplicationScopeQualifier)
    …
}
```

Same precedent as `UploadWorker` (WorkManager also OS-instantiates). The `internal` visibility is deliberate — nothing in the app should reference the provider directly; the OS is the only intended caller via the manifest binding.

**Why `applicationScope` and not a per-call scope:**

The `ParcelFileDescriptor.OnCloseListener` mints a new version on close (step 5 of the mechanics). The mint kicks off the chunked-upload pipeline, which takes much longer than the SAF call frame the listener fires in. Tying it to a per-call scope would cancel the upload when the close callback returns; tying it to a binder-thread scope would block the next SAF call. The `applicationScope` (the same Koin single used by `AuthRepositoryImpl`, `SessionManagerImpl`, the sync dispatcher, `EditTempSweeper`) is the only correct lifetime — it survives the SAF call return and only dies on process death. Captured as a Phase 6c review finding on PR #127.

**Threading model — three threads, each with one job:**

| Thread | Used by | Why |
|---|---|---|
| Binder thread (OS-controlled) | `queryRoots`, `queryDocument`, `queryChildDocuments`, `openDocument` | SAF callbacks are synchronous — the OS expects a `Cursor` or `ParcelFileDescriptor` from the same call frame. The `coordinator.*Blocking()` entry points let the provider call into suspend code without violating that contract. |
| `callbackThread: HandlerThread("foldio-edit-close")` | `ParcelFileDescriptor.open(temp, mode, callbackHandler) { onClose(...) }` | The close-listener must NOT run on the binder thread that's still holding the editor's fd (deadlock risk + binder-pool exhaustion under load). Dedicated thread is the documented Android pattern. |
| `applicationScope` (Koin single) | `coordinator.captureNewVersion(...)` / `discard(...)` after close | Fire-and-forget. Survives the SAF call frame return. Cancelled only on process death. |

**Contract split — metadata sync vs. open async:**

- **`query*` callbacks** return metadata only. Sourced from the Room-backed cache via `coordinator.cachedItemBlocking(fileId)` + (for past-version requests) `coordinator.cachedVersionBlocking(fileId, versionId)`. **No decryption** here — `plaintextSize` is the item's stored size or the version's `plaintextSize`. A cursor miss returns an empty `MatrixCursor`, which SAF reports to the editor as "file not found" (the rename-race defence in `cachedItem` is what mostly prevents that misfire — see the coordinator's method table).
- **`queryRoots`** returns an empty cursor deliberately. The provider is app-initiated only (`ACTION_EDIT` / `ACTION_VIEW` with a known doc id) — there is no browsable root, so a generic SAF picker shows nothing. That's the contract that justifies the `MANAGE_DOCUMENTS` system-only binding.
- **`openDocument`** decrypts to an app-private no-backup temp via the coordinator and returns a `ParcelFileDescriptor` with a close-listener. The mode the editor requested (`"r"`, `"rw"`, `"rwt"`, …) drives the `writable` branch.

**Document-id shape (W5' preview pivot — #165, #172):**

Two shapes parsed by the same `parseDocId` (in `externaledit/domain/ExternalEditDocId.kt` after EXT-006):

| Doc-id form | Semantics | Where it comes from |
|---|---|---|
| `"$fileId"` | Current-version Edit. Uses `decryptToTempBlocking(docId)` → opens the current `currentVersionId`. Sets `FLAG_SUPPORTS_WRITE` so editors can choose `"rw"`/`"rwt"`. | `AndroidExternalEditor.edit(fileId)` — the original Edit flow. |
| `"$fileId#$versionId"` | Past-version View / Download. Uses `decryptToTempForVersionBlocking(fileId, versionId)`. **Does NOT set `FLAG_SUPPORTS_WRITE`** — viewers can't trigger the close-listener's write-capture branch. | `AndroidExternalEditor.view(fileId, versionId)` / `download(...)` — W5' surfaces. |

`parseDocId` normalises `""` → `null` so a caller that passes an empty version string lands on the current-version path, not a 404 (EXT-002 defense — round-1 external review finding).

**Why no `FLAG_SUPPORTS_WRITE` on past versions matters:**

If a viewer received a past-version doc id with `SUPPORTS_WRITE`, it could open `"rw"`, mutate the temp, and the close-listener's `writable && error == null` branch would mint a NEW version of the file *based on the historical version's contents* — silently overwriting the current version with old bytes. Stripping the flag forces a `"r"` open; the close-listener's read-only branch wipes the temp and never enqueues an upload.

**`*Blocking()` calls into the coordinator (the EXT-013 contract):**

Every coordinator call site in the provider uses the non-suspend variant: `cachedItemBlocking`, `cachedVersionBlocking`, `decryptToTempBlocking`, `decryptToTempForVersionBlocking`. The provider itself contains zero `runBlocking { … }` calls. The unavoidable blocking is concentrated in the coordinator's API surface (one place, one lint suppression) per `docs/deviations/005-saf-binder-thread-blocking.md`. This was the round-5 external review's P0 finding — the original implementation had three `runBlocking` sites in the provider; they were lifted into the coordinator as a deliberate, observable API.

**Manifest registration (the binding contract):**

```xml
<provider
    android:name=".externaledit.data.FoldioDocumentsProvider"
    android:authorities="${applicationId}.edithub"
    android:permission="android.permission.MANAGE_DOCUMENTS"
    android:exported="true"
    android:grantUriPermissions="true">
    <intent-filter>
        <action android:name="android.content.action.DOCUMENTS_PROVIDER" />
    </intent-filter>
</provider>
```

The `MANAGE_DOCUMENTS` gate is what makes the provider system-only — arbitrary apps can NOT bind it; only the platform's DocumentsUI / SAF resolver can. The system then mediates scoped, temporary URI grants to the editor via the intent's `FLAG_GRANT_*` flags. The editor never reaches the provider directly — it always goes through `contentResolver.openFileDescriptor(uri, mode)`, which the OS routes back into our `openDocument(docId, mode, signal)`.

### `ExternalEditCoordinator` — the Koin-resolved orchestrator

`ExternalEditCoordinator` (`externaledit/data/ExternalEditCoordinator.kt`) is the architectural heart of every Edit / View / Download flow. It exists because of one Android constraint: **`DocumentsProvider` is OS-instantiated** — Android constructs `FoldioDocumentsProvider` itself, so it cannot use Koin constructor injection. The coordinator is the indirection that lets the provider reach domain dependencies.

**What it owns:**

- **All domain deps the provider needs** — `FileRepository`, `VersionRepository`, `DownloadCacheStore`, `FileContentResolver`, `FileDecryptor`, `BackgroundUploadScheduler`, `EditTempStore`, `DispatcherProvider`, `FoldioLogger`. Bound as a Koin `single` in `PlatformModule.android.kt`; the OS-built provider resolves it via the global Koin context in its `onCreate`.
- **Two process-scoped state maps**, both `ConcurrentHashMap<String, _>`, both intentionally never-cleared:
  - `docLocks: Map<docId, Mutex>` — one mutex per edited document. Removing on completion would race a concurrent `lockFor(docId)` (race window between release and remove could mint a fresh `Mutex` while another flow still holds the old one). Footprint grows by one entry per distinct file ever edited in a process lifetime — negligible for an interactive action, and reset on process death. Correctness beats reclaiming a few `Mutex` objects.
  - `pinnedVersionIds: Map<docId, versionId>` — captured at `decryptToTemp` (open time), read back at `captureNewVersion` (close time) as the **OCC `baseVersionId`**. Re-reading `currentVersionId` from the cache at close would silently mask a between-open-and-close conflict (e.g., another device's SSE-driven version mutation mid-edit) — the server's OCC check would pass on a stale base and overwrite the other device's version. See spec 007.

**The public surface (and why each method is shaped the way it is):**

| Method | Purpose | Why it's not the others |
|---|---|---|
| `cachedItem(docId)` | Metadata for SAF `queryDocument`. Cache-first; ONE network refetch on miss. | High-frequency path — trusts a cache hit. Refetches only when the row is absent (defends #14 rename → Edit "not found" race). |
| `freshItemForOpen(docId)` | Open-time metadata for `decryptToTemp` ONLY. ALWAYS revalidates against the server before reading `currentVersionId`. | Refetch-on-hit defends a different race class: #178 restore → Edit. Restore mints a new `currentVersionId` while the row still exists locally, so a cache hit returns a stale current. This is the only call site that pays the round-trip; the rest of the app uses `cachedItem`. |
| `decryptToTemp(docId)` | Edit open — decrypt current version to app-private no-backup temp. | Pins the open-time `versionId` for the OCC at close. Per-document lock wraps **only** the temp-file write + map mutation (the true critical section); the network refresh + plaintext resolution run **outside** the lock so a concurrent `captureNewVersion` for the same doc isn't blocked by the full server RTT. Precedent: `VersionRepositoryImpl:111-113`. |
| `decryptToTempForVersion(fileId, versionId)` | View / Download open for past versions (W5' preview pivot — #165, #172). | Past versions are immutable — no `freshItemForOpen` revalidation needed, no `pinnedVersionIds` write (no close-side OCC), no lock contention with concurrent Edits (different key shape). Single explicit `versionId` argument; uses `versionRepository.getCachedVersions(fileId)` for plaintext-size lookup. |
| `resolvePlaintext(docId, versionId)` | The cache-or-network plaintext routing helper. Cache-first via `DownloadCacheStore.read`; on miss, `FileContentResolver.loadPlaintext` (15-min presigned S3 fetch). | The single decrypt-on-access path — Edit, View, Download all funnel through here. Cache-first because Edit is download-gated upstream; View / Download skip the gate but still hit the cache on most opens (user already viewed the file). |
| `captureNewVersion(docId)` | Edit close-listener happy path: read temp, hand to `BackgroundUploadScheduler.enqueueExternalEditUpload(existingFileId, tempFilePath, baseVersionId = pinned)`. | The pinned-base is the whole point — see `pinnedVersionIds` above. On scheduler failure or cancellation **before** the enqueue lands, the coordinator wipes the temp itself (no Worker will own the wipe); the Worker owns the wipe on the happy path. `CancellationException` is rethrown; other throws are logged + wiped. |
| `discard(docId)` | Read-only / close-with-error: just wipe the temp. | No version. No upload. No log of plaintext. |
| `cachedItemBlocking`, `cachedVersionBlocking`, `decryptToTempBlocking`, `decryptToTempForVersionBlocking` | Non-suspend variants. Each uses `runBlocking(dispatchers.io) { suspendCallSite() }`. | EXT-013 fix loop. SAF callbacks (`queryDocument`, `openDocument`) run on binder threads and need synchronous returns — Android's SAF API has no suspend variant. Concentrating the unavoidable `runBlocking` into ONE deliberate API surface (with the lint suppression) keeps the provider itself `runBlocking`-free and the suppression observable in code review. See `docs/deviations/005-saf-binder-thread-blocking.md`. |

**Why the coordinator is `internal class`, not `class`:** the provider is the only intended caller in production code; tests and DI cross the boundary via Koin. Marking it `internal` keeps the surface area scoped to `externaledit/data/` and signals "do not consume from other features."

**What the coordinator deliberately does NOT own:**
- **The temp directory + wipe primitives** — those live in `EditTempStore` (a separate Koin single). Coordinator only calls `editTempStore.tempFileFor(docId)` and `editTempStore.wipe(...)`. Splitting concerns means the orphan-temp sweep on process start can run without touching the coordinator's state maps.
- **The decrypt math** — `FileDecryptor` (ADR-019) owns the AES-GCM + per-chunk nonce derivation. Coordinator routes bytes; the cryptographic boundary is in core.
- **Upload chunk pipeline** — `BackgroundUploadScheduler` + the Worker own encrypt + chunk + initiate. Coordinator passes the temp + `baseVersionId` and gets enqueue-and-return semantics.

This shape — Koin single owning thin state + thin orchestration, with all heavy lifting delegated to existing core/domain — is what makes the OS-instantiated `DocumentsProvider` work without breaking Clean Architecture's "no DI in OS-managed code" reality.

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

### Fire-and-forget synthesis helpers — exception policy

`UploadRepositoryImpl` has two fire-and-forget helpers that lift conflicts out of the upload-failure path into the `ConflictRepository` store:

- `maybeSynthesizeDeletedElsewhere(request, error)` — D2 Path II / III: synthesizes a `DeletedElsewhere` conflict on 404 against an update upload.
- `maybeRecordEditEditConflict(error)` — D1: synthesizes an `EditEdit` conflict on 409 `FILE_VERSION_CONFLICT` so the Sync screen lights up off the 409 immediately, without waiting for the SSE round-trip (fix loop 1i, device-test 3.5).

Both share the same contract: synthesize the conflict, log any failure, and **never propagate an error back into the upload-failure path** (which is already returning a typed `UploadError` for the caller). Structurally that's a try/catch with logging-only catches. The exception-handling shape is constrained by two non-negotiables:

1. **`runCatching` is forbidden in these helpers.** It catches `Throwable` (including `CancellationException`) and laundering CE into a `Result.Failure` breaks structured concurrency — the caller's scope can no longer tear down children on a cancel. The `.onFailure { if (it is CancellationException) throw it; … }` rethrow pattern is too late — CE has already been laundered. See memory rule `[[feedback_avoid_runcatching_swallows_cancellation]]`.

2. **The typed catch chain MUST start with `catch (CancellationException) { throw e }`.** `CancellationException` extends `IllegalStateException` → `RuntimeException` → `Exception`. ANY broader catch arm (`Exception`, `Throwable`, `IllegalStateException`) absorbs CE silently. The CE arm must short-circuit FIRST, before any other matching type sees the exception.

The canonical shape for both helpers:

```kotlin
try {
    val r = conflictRepositoryProvider().synthesize…(…)
    if (r is Result.Failure) logger.warn(TAG, "synthesis returned Failure: ${r.error}")
} catch (e: CancellationException) {
    throw e                                  // FIRST
} catch (e: IllegalStateException) {
    logger.warn(TAG, "…", e)                 // Koin / Room internal
} catch (e: Exception) {
    logger.warn(TAG, "…", e)                 // defensive catch-all
}
```

The `IllegalStateException` arm names the realistic source of the throw (Koin resolution edge case in the `conflictRepositoryProvider` lambda, or Room/SQLite internal error). The `Exception` arm is the defensive catch-all for any other infra failure; both arms log + swallow because the helper is fire-and-forget and the upload-error propagation continues regardless.

This pattern applies to any future fire-and-forget conflict synthesis we add (e.g., if we ever synthesize from a `/uploads/chunks` 409, or from a server-pushed reconcile event).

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
