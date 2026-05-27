package com.plcoding.foldio.externaledit.domain

/**
 * External-Edit entry point (ADR-020, track D). Hands a vault file to whatever
 * third-party Android app handles its MIME type, then captures the edited
 * result as a **new encrypted version** of the same entry when the editor
 * closes the file.
 *
 * Round-trip (Android impl):
 *  1. The caller (FileBrowser "Edit" action) already knows the file id +
 *     current version id and has ensured the ciphertext is locally cached
 *     (download-gating is the caller's responsibility — ADR-020).
 *  2. [edit] fires an `ACTION_EDIT` intent with a single temporary R/W URI
 *     grant keyed on the file's stable document id, backed by the app's
 *     `FoldioDocumentsProvider`.
 *  3. The provider decrypts the cached ciphertext to an app-private, no-backup
 *     temp on `openDocument`, returning a file handle + close-listener.
 *  4. On CLOSE in write mode with no error, the listener reads the modified
 *     temp and mints the next version via the existing upload pipeline
 *     (`UploadRepository.upload(baseVersionId = currentVersionId)`), then wipes
 *     the temp and revokes the grant. Read-only opens / close-with-error write
 *     no version.
 *
 * Modeled as an `interface` (not `expect class`) so platform impls are ordinary
 * classes bound in the platform Koin module and presentation tests can supply a
 * fake. iOS is out of scope for v1 (see ADR-020 Consequences) — its impl is a
 * logged no-op so commonMain consumers can inject this on both targets.
 *
 * Crypto runs off the main thread and plaintext is never logged.
 */
interface ExternalEditor {

    /**
     * Opens [fileId]'s [versionId] in an external editor. The new version is
     * captured asynchronously when the editor closes the file — this call
     * returns once the editor has been launched (or immediately on the iOS
     * no-op), it does NOT block until editing finishes.
     *
     * @param fileId stable vault entry id; doubles as the SAF document id.
     * @param versionId the current version the edit is based on; forwarded as
     *   `baseVersionId` to the upload pipeline for the OCC check (spec 007).
     * @param displayName file name surfaced to the editor + on the new version.
     * @param mimeType MIME type used to resolve the editor and tag the grant.
     * @param plaintextSize cleartext byte count, needed to split the ciphertext
     *   envelope on the upload chunk boundary during decrypt (no decryption
     *   happens until the editor opens the document).
     * @return how the launch resolved — [EditLaunchResult]. The call site reacts
     *   to a non-[EditLaunchResult.LAUNCHED] result with a snackbar (review S2);
     *   a successful launch shows nothing (the new version arrives async).
     */
    suspend fun edit(
        fileId: String,
        versionId: String,
        displayName: String,
        mimeType: String,
        plaintextSize: Long,
    ): EditLaunchResult

    /**
     * Opens [fileId]'s [versionId] in an external app **read-only** ("Open
     * with…"). Mirrors [edit] but grants only a read URI permission — no write
     * — so the document is never modified and NO new version is minted on
     * close (the provider's close-listener writes a version only on a write-mode
     * open with no error; a read-only open is already covered by
     * `ExternalEditInstrumentedTest.readOnly_close_writes_no_version`).
     *
     * The Android impl wraps the launch in an `Intent.createChooser` so the user
     * always picks the viewing app. Returns once the OS has handed the document
     * off (or immediately on the iOS no-op); it does NOT block until the viewer
     * closes.
     *
     * Parameters match [edit]; [versionId] is forwarded to the provider so the
     * right version's ciphertext is decrypted, but it is never used as an upload
     * `baseVersionId` because viewing produces no upload.
     *
     * @return how the launch resolved — [EditLaunchResult]. The call site reacts
     *   to a non-[EditLaunchResult.LAUNCHED] result with a snackbar; a successful
     *   launch shows nothing.
     */
    suspend fun view(
        fileId: String,
        versionId: String,
        displayName: String,
        mimeType: String,
        plaintextSize: Long,
    ): EditLaunchResult
}

/**
 * Outcome of an [ExternalEditor.edit] launch (review S2). The editor running +
 * the new version being minted on close are asynchronous and out of band — this
 * only reports whether the OS handed the document to an editor.
 *
 *  - [LAUNCHED] — an editor accepted the `ACTION_EDIT` intent. No user-facing
 *    message; the new version arrives via the normal Room/SSE refresh on close.
 *  - [NO_APP] — no installed app can edit this MIME type
 *    (`ActivityNotFoundException`). The call site shows "no app to edit".
 *  - [FAILED] — any other launch failure (no foreground Activity, SecurityException,
 *    or the iOS no-op which cannot launch an editor). The call site shows a
 *    generic edit-failed message.
 */
enum class EditLaunchResult { LAUNCHED, NO_APP, FAILED }
