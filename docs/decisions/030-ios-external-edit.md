# ADR-030: iOS External-Edit — QuickLook view + share-sheet open-with now; File Provider extension for true write-back later

**Status:** Accepted (code-complete for view/share; File Provider extension scaffolded + checklisted for the user)
**Date:** 2026-06-11
**Related:** [ADR-020](./020-external-edit-saf-documents-provider.md) (Android SAF impl this supersedes the iOS-out-of-scope clause of), [ADR-019](./019-downloads-custom-downloader-decrypt-on-access.md) (shared `FileContentResolver` decrypt-on-access), [ADR-023](./023-per-version-dek-envelope-encryption.md) (per-version DEK the resolver unwraps), [ADR-026](./026-edit-envelope-cache-and-offline-edit.md) (warm cache the Android path reuses); spec `004-file-preview`, `005-file-versioning`, `007-conflict-resolution`, `010-camera-access` (share patterns), `015-security`. Closes issue #153.

## Context

The Files actions sheet (Edit / View / Open-with-style Download) is rendered from **commonMain** — it is **not** platform-gated. On Android these route through `AndroidExternalEditor` → `FoldioDocumentsProvider` (ADR-020). On iOS the `actual` `IosExternalEditor` was a **logged no-op** returning `FAILED` / unsupported for all three. ADR-020 declared iOS out of scope for v1.

The result: on iOS the user taps Edit/View/Download and **nothing happens** (the snackbar surfaces a generic failure). This violates the Android/iOS parity principle. The user asked for a real iOS implementation.

### The hard constraint

iOS has **no system `ACTION_EDIT`** and **no SAF `DocumentsProvider` analog usable from app code alone**. The faithful mapping splits across three iOS primitives, only two of which are achievable purely in code:

| Foldio action | iOS primitive | Achievable in code now? |
|---|---|---|
| **View** (read-only) | `QLPreviewController` (QuickLook) over decrypted plaintext temp | **Yes** |
| **Open-with / Save-as** | `UIActivityViewController` (system share sheet) | **Yes** |
| **Edit with write-back round-trip** | **File Provider extension** (`NSFileProviderReplicatedExtension`) — a new Xcode target with its own bundle, app group, and entitlements, so an external editor can open our document and **write the edited bytes back** for us to mint a new version | **No** — requires Xcode target + entitlement setup that cannot be created from Kotlin/Gradle |

## Decision

Implement `IosExternalEditor` to do the achievable-now work faithfully, and route `edit()` to a best-effort hand-off (never a silent FAILED) while the File Provider extension is scaffolded for the user to complete.

- **`view(...)`** → decrypt the requested `(fileId, versionId)` to a plaintext temp file → present **read-only** via `QLPreviewController`. Closing the preview never mints a version. Full parity with Android `ACTION_VIEW`.
- **`download(...)`** → decrypt to a temp file → present `UIActivityViewController` (the system share sheet) so the user can save to Files / AirDrop / open in another app. iOS equivalent of SAF `ACTION_CREATE_DOCUMENT` "Save as…". Returns `LAUNCHED` on present (iOS gives no synchronous "user cancelled destination" signal to surface; the Android `CANCELLED` terminal is documented-optional).
- **`edit(...)`** → **best-effort hand-off**: present the same share sheet so a **write-capable** app (Pages, an editor, Files) can take the decrypted document. The edited copy does **not** yet round-trip into a new Foldio version — that needs the File Provider extension. Returns `LAUNCHED` (the OS *did* hand the document to another app), not `FAILED`, so the user gets a working hand-off rather than a dead end.

### Shared decrypt path (parity, no re-implemented crypto)

All three reuse the **same cross-platform** decrypt-on-access path the Android coordinator uses: `FileContentResolver.loadPlaintext(fileId, versionId)` — resolve presigned URL → fetch ciphertext envelope → unwrap the per-version DEK (ADR-023) → decrypt. `FileContentResolver` is a commonMain `single` bound on both targets. iOS does **not** re-implement any crypto; it materialises the resolver's plaintext to a temp file and hands that file to QuickLook / the share sheet.

The Android path additionally consults `DownloadCacheStore` + the warm `EditEnvelopeCacheStore` before the network leg (ADR-026). The iOS impl uses the network-or-cache-transparent `loadPlaintext` directly for v1 simplicity; a follow-up can add the cache-first legs to skip a redundant fetch for already-downloaded files (the resolver already handles the URL-refresh + decrypt; only the local cache short-circuit is missing).

### Encrypted-at-rest discipline (spec-015 §15.2)

The plaintext temp is the unavoidable cleartext the OS viewer/editor reads. It is:
- written under `NSDocumentDirectory/external_edit_plaintext/<uuid>_<name>` (covered by iOS Data Protection — `NSFileProtectionComplete` by default; readable only while the device is unlocked),
- namespaced per-call with an `NSUUID` token (preserving the display name's extension so QuickLook/UTType resolution works),
- **wiped** as soon as the QuickLook preview is dismissed (`QLPreviewControllerDelegate.previewControllerDidDismiss`) or the share sheet completes (`completionWithItemsHandler`), and on any launch failure,
- never logged (only sizes are logged).

### Threading / memory (Kotlin/Native)

- Decrypt + temp write run **off-main** via `DispatcherProvider.io`.
- Presentation hops to the **main thread** (`dispatch_async(dispatch_get_main_queue())`) per the UIKit contract.
- The `QLPreviewController` keeps only **weak** refs to its data source + delegate, so both are held in a process-scoped strong-ref map (`retainedPresentations`) keyed by an opaque token; the delegate's `didDismiss` removes its own entry. Without this, ARC reclaims the data source mid-preview and QuickLook renders blank.
- Top-most presenter resolved via `UIApplication.keyWindow.rootViewController` walk (same pattern as `FilePicker.ios.kt`).

## Consequences

- **View + Open-with reach full parity on iOS today.** A user can preview any vault file and hand it to another app from iOS.
- **Edit is a hand-off, not a round-trip, until the File Provider extension lands.** The user can open the decrypted copy in a write-capable app, but saving there does **not** create a new Foldio version. This is honestly surfaced (the action still works, the document still leaves Foldio) and documented here. It is **not** a silent FAILED.
- **No commonMain changes.** Only `IosExternalEditor` + its iOS Koin binding changed. The Android build is untouched.
- **The plaintext temp lifetime is bounded by presentation dismissal**, not by app lifetime — but it lives under Data-Protection-Complete storage and is namespaced, so a crash mid-preview leaves at most one recoverable-only-while-unlocked temp until the next app launch. A future cold-start sweep of `external_edit_plaintext/` (mirroring `EditEnvelopeSweeper`) would close that window; out of scope for #153.

## Future work — File Provider extension (true edit write-back)

True in-place edit-and-write-back requires a **File Provider extension**. This is an Xcode-target + entitlement task the user must perform — it cannot be created from Kotlin/Gradle. The Kotlin side is ready to consume it (see "Kotlin hook" below).

### User checklist — Xcode steps

1. **Add a File Provider extension target.** In Xcode: *File → New → Target → File Provider Extension*. Name it e.g. `FoldioFileProvider`. This creates a new bundle (`com.plcoding.foldio.FoldioFileProvider`) embedded in the app.
2. **Create an App Group.** *Signing & Capabilities → + Capability → App Groups* on **both** the main app target and the extension target. Use a shared id, e.g. `group.com.plcoding.foldio`. This is the only place the app and the extension can exchange the encrypted envelope + the document-id ↔ `(fileId, versionId)` mapping.
3. **Entitlements.** Confirm both targets' `.entitlements` files now list:
   - `com.apple.security.application-groups` → `group.com.plcoding.foldio`
   - the extension target gets `com.apple.developer.fileprovider.testing-mode` only for debug if you want the Files-app test harness.
4. **Extension `Info.plist`.** The generated `NSExtension` dict should have `NSExtensionPointIdentifier = com.apple.fileprovider-nonui` and `NSExtensionFileProviderDocumentGroup = group.com.plcoding.foldio`. Add `NSExtensionFileProviderSupportsEnumeration = YES` if you want the file browsable in the Files app (optional for edit-in-place).
5. **Implement the extension** (`NSFileProviderReplicatedExtension`, Swift): on `fetchContents` decrypt the envelope (via a shared decrypt entry the app exposes through the app group, or re-call the backend) to plaintext; on `modifyItem` / `itemChanged` (write-back) read the modified plaintext and hand it back to the app to mint a new version.
6. **Register a domain.** The app calls `NSFileProviderManager.add(NSFileProviderDomain(...))` once (e.g. at first launch post-login) so the provider's documents are reachable.
7. **Route `edit()` to the provider.** Once the extension exists, change `IosExternalEditor.edit(...)` to present the document **through the File Provider domain URL** (so the editor's save writes back through `modifyItem`) instead of the share-sheet hand-off. The `view()` / `download()` paths stay as-is.

### Kotlin hook (ready now)

`IosExternalEditor.edit(...)` is the single switch point: it currently materialises plaintext + presents the share sheet. When the extension lands, swap the share-sheet present for a File-Provider-domain present and wire the `modifyItem` write-back callback into the existing `UploadRepository.upload(baseVersionId = …)` pipeline (the same call the Android `ExternalEditCoordinator.captureNewVersion` uses). No commonMain interface change is needed — `edit()` already returns `EditLaunchResult` and the OCC `baseVersionId` is the passed `versionId`.

## Alternatives considered

- **Return FAILED on `edit()` (the old no-op).** Rejected — dead-ends the user when a working hand-off is one share sheet away.
- **`UIDocumentInteractionController` instead of `UIActivityViewController`.** Both can present an open-in menu; `UIActivityViewController` is the modern, broader surface (AirDrop, Save to Files, all share extensions) and is the better fit for both Open-with and Save-as. Chosen.
- **Bundle a built-in editor.** Out of scope (Android doesn't either — ADR-020). The whole feature is "hand to a third-party app".
