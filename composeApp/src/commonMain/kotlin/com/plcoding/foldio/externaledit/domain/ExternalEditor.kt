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
     * Opens [fileId]'s [versionId] in an external **viewer** (read-only). Same
     * `FoldioDocumentsProvider` decrypt-on-open path as [edit], but the intent
     * is `ACTION_VIEW`, only `FLAG_GRANT_READ_URI_PERMISSION` is granted, and
     * no close-listener is attached — closing the viewer never mints a new
     * version (W5' preview pivot; closes issue #165).
     *
     * @param fileId stable vault entry id; doubles as the SAF document id.
     * @param versionId the version to view; encoded into the SAF doc id so past
     *   versions resolve correctly (the provider already keys on versionId).
     * @param displayName file name surfaced to the viewer.
     * @param mimeType MIME type used to resolve the viewer + tag the grant.
     * @param plaintextSize cleartext byte count, needed for ciphertext-envelope
     *   chunk math when the provider decrypts on `openDocument`.
     * @return how the launch resolved — [ViewLaunchResult].
     */
    suspend fun view(
        fileId: String,
        versionId: String,
        displayName: String,
        mimeType: String,
        plaintextSize: Long,
    ): ViewLaunchResult

    /**
     * Saves [fileId]'s [versionId] to a user-picked destination via SAF
     * `ACTION_CREATE_DOCUMENT`. The decrypted plaintext is copied to the chosen
     * destination URI; the source temp plaintext is wiped immediately after the
     * copy completes (no plaintext left behind, per spec-015 §15.2).
     *
     * Unlike [view] / [edit], this does NOT route through
     * `FoldioDocumentsProvider` for the destination — it writes directly to the
     * user-selected SAF URI. The source side still uses the existing cache-hit
     * decrypt path (closes issue #172).
     *
     * @return how the launch resolved — [DownloadLaunchResult].
     */
    suspend fun download(
        fileId: String,
        versionId: String,
        displayName: String,
        mimeType: String,
        plaintextSize: Long,
    ): DownloadLaunchResult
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

/**
 * Outcome of an [ExternalEditor.view] launch (W5' preview pivot).
 *
 *  - [LAUNCHED] — an external viewer accepted `ACTION_VIEW`.
 *  - [NO_APP] — no installed app can view this MIME type; call site shows
 *    "no app to view".
 *  - [FAILED] — any other launch failure (no foreground Activity, decrypt
 *    failure, or the iOS no-op which cannot launch a viewer).
 */
enum class ViewLaunchResult { LAUNCHED, NO_APP, FAILED }

/**
 * Outcome of an [ExternalEditor.download] launch (W5' preview pivot).
 *
 *  - [LAUNCHED] — the SAF picker opened and the copy is in flight (or
 *    completed). The call site does not block on the actual copy.
 *  - [CANCELLED] — the user dismissed the SAF picker before choosing a
 *    destination. No bytes were written. Optional terminal — Android may
 *    surface this as [FAILED] depending on the SAF flow chosen.
 *  - [FAILED] — any other launch / copy failure (no foreground Activity,
 *    decrypt failure, write error, or the iOS no-op).
 */
enum class DownloadLaunchResult { LAUNCHED, CANCELLED, FAILED }
