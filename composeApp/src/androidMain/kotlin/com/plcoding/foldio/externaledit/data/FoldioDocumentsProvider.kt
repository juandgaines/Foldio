package com.plcoding.foldio.externaledit.data

import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import android.webkit.MimeTypeMap
import com.plcoding.foldio.auth.di.ApplicationScopeQualifier
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.externaledit.domain.parseDocId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * SAF [DocumentsProvider] exposing vault entries to external editors (ADR-020,
 * track D). Registered in the manifest with `MANAGE_DOCUMENTS` + a
 * `DOCUMENTS_PROVIDER` intent-filter so **only the system binds** — the
 * provider is never reachable by arbitrary apps; the system mediates the
 * scoped, temporary URI grant the editor receives via [ExternalEditor].
 *
 * OS-instantiated, so dependencies are resolved from the global Koin context
 * via [KoinComponent] (same pattern as `UploadWorker`).
 *
 * Contract split:
 *  - `query*` return **metadata only**, sourced from the Room-backed cache via
 *    [ExternalEditCoordinator.cachedItem]. NO decryption here — `plaintextSize`
 *    is the item's stored size.
 *  - [openDocument] decrypts the ciphertext to an app-private no-backup temp and
 *    returns a [ParcelFileDescriptor] with a close-listener that mints a new
 *    version on CLOSE (write mode, no error) — see [ExternalEditCoordinator].
 *
 * The SAF callbacks are synchronous (the OS expects a [Cursor] /
 * [ParcelFileDescriptor] returned from the same call frame); the suspend
 * coordinator work is bridged through the coordinator's `*Blocking()` entry
 * points so this provider itself stays `runBlocking`-free. See
 * `docs/deviations/005-saf-binder-thread-blocking.md` for the architectural
 * justification — SAF calls the provider on a binder thread, never the main
 * thread, and the OS provides no suspend SAF surface to migrate to.
 */
internal class FoldioDocumentsProvider : DocumentsProvider(), KoinComponent {

    private val coordinator: ExternalEditCoordinator by inject()
    private val logger: FoldioLogger by inject()
    private val dispatchers: DispatcherProvider by inject()
    // App-lifetime scope (same one AuthRepositoryImpl, SessionManagerImpl, the
    // sync dispatcher, and EditTempSweeper use). The CLOSE-listener's
    // version-mint is fire-and-forget — launched here so it does NOT block the
    // callbackHandler thread for the duration of the chunked-upload pipeline
    // and never tears down with a caller scope. (Phase 6c review finding on
    // PR #127 — FoldioDocumentsProvider.kt:109.)
    private val applicationScope: CoroutineScope by inject(qualifier = ApplicationScopeQualifier)

    // Dedicated thread for the close-listener so the version-mint dispatch
    // never runs on a binder thread holding the editor's file descriptor.
    private val callbackThread = HandlerThread("foldio-edit-close").apply { start() }
    private val callbackHandler = Handler(callbackThread.looper)

    override fun onCreate(): Boolean = true

    override fun queryRoots(projection: Array<out String>?): Cursor {
        // The provider is app-initiated only (ACTION_EDIT with a known document
        // id) — it deliberately exposes no browsable root, so a generic picker
        // shows nothing. An empty roots cursor satisfies the SAF contract.
        return MatrixCursor(projection ?: DEFAULT_ROOT_PROJECTION)
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        val cursor = MatrixCursor(projection ?: DEFAULT_DOCUMENT_PROJECTION)
        // SAF docIds come in two shapes since the W5' preview pivot:
        //  - legacy `fileId` (Edit's original form) → current-version semantics
        //  - composite `"$fileId#$versionId"` → past-version view/download
        // The Item lookup is file-scope either way (name, mime, parent id).
        val (fileId, versionId) = parseDocId(documentId)
        val item = coordinator.cachedItemBlocking(fileId)
        if (item == null) {
            logger.warn(tag = TAG, message = "queryDocument: no cached item for $documentId")
            return cursor
        }
        // Past-version requests override SIZE with the *version's* plaintext
        // size — the parent Item's `sizeBytes` is the current version's
        // encrypted envelope size, not the historical version's cleartext.
        // Falls back to the Item size on a version cache miss (rare; the
        // FileVersionsScreen hydrated the list before the user tapped).
        val version = if (versionId != null) {
            coordinator.cachedVersionBlocking(fileId, versionId)
        } else {
            null
        }
        val sizeBytes = version?.plaintextSize ?: item.sizeBytes ?: 0L
        // Past-version opens are read-only (no FLAG_SUPPORTS_WRITE) so the
        // viewer can't be coaxed into a write+close that would otherwise
        // trip the edit-capture branch in [openDocument]. The current-version
        // Edit path retains FLAG_SUPPORTS_WRITE.
        val flags = if (versionId != null) 0 else Document.FLAG_SUPPORTS_WRITE
        cursor.newRow()
            // Echo the FULL docId the OS passed us — never the bare fileId
            // — so downstream callbacks (openDocument, notifyChange) keep
            // routing through the same shape.
            .add(Document.COLUMN_DOCUMENT_ID, documentId)
            .add(Document.COLUMN_DISPLAY_NAME, item.name)
            // Resolve the MIME the same way AndroidExternalEditor does so the
            // chooser MIME and the opener's reported MIME agree — generic
            // `application/octet-stream` is too vague to match most editors.
            .add(Document.COLUMN_MIME_TYPE, resolveMime(item.mimeType, item.name))
            .add(Document.COLUMN_SIZE, sizeBytes)
            .add(Document.COLUMN_FLAGS, flags)
            .add(Document.COLUMN_LAST_MODIFIED, item.updatedAt.toEpochMilliseconds())
        return cursor
    }

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        // No browsable hierarchy — edits are always opened by explicit document
        // id, never by navigating children. Empty cursor.
        return MatrixCursor(projection ?: DEFAULT_DOCUMENT_PROJECTION)
    }

    override fun openDocument(
        documentId: String,
        mode: String,
        signal: CancellationSignal?,
    ): ParcelFileDescriptor {
        val writable = mode.contains('w')

        // Route past-version opens through the version-aware decrypt path
        // (W5' preview pivot — #165 / #172). A docId without the version
        // separator preserves Edit's original semantics (current version,
        // OCC pinning, edit-capture on close).
        //
        // EXT-002 defense-in-depth: `parseDocId` normalises an empty version
        // suffix (`"fileId#"`) to `versionId = null`, but we also guard
        // explicitly here with `isNullOrEmpty()` so a future parser regression
        // or a hand-crafted docId can't slip an empty string into the
        // past-version branch — that branch can never cache-hit on an empty
        // versionId and would 404 on the server.
        val (fileId, versionId) = parseDocId(documentId)
        val temp = if (!versionId.isNullOrEmpty()) {
            coordinator.decryptToTempForVersionBlocking(fileId, versionId)
        } else {
            coordinator.decryptToTempBlocking(fileId)
        } ?: throw java.io.FileNotFoundException("cannot open $documentId for edit")

        val pfdMode = ParcelFileDescriptor.parseMode(mode)

        return ParcelFileDescriptor.open(temp, pfdMode, callbackHandler) { error ->
            // CLOSE listener. Past-version opens NEVER mint a new version,
            // even if the editor mode somehow contained 'w': the past
            // version is immutable, so we always run the discard branch.
            // Read-only opens and close-with-error writes on the
            // current-version path likewise mint nothing — only a clean
            // write-mode close on a current-version docId reaches
            // captureNewVersion.
            val isPastVersion = versionId != null
            if (isPastVersion || !writable || error != null) {
                if (error != null) {
                    logger.warn(tag = TAG, message = "openDocument close-with-error for $documentId — no version")
                }
                coordinator.discard(documentId)
            } else {
                // Fire-and-forget: launch on the application scope (IO
                // dispatcher) so the callbackHandler thread is released
                // immediately rather than pinned for the upload pipeline's
                // duration. Cancellation is owned by the app scope — never the
                // SAF callback. notifyChange runs after the launch returns
                // (it just signals observers; the actual mint is in flight).
                // Pass the bare fileId — captureNewVersion is current-version
                // semantics only (no past-version branch ever reaches here).
                applicationScope.launch(dispatchers.io) {
                    coordinator.captureNewVersion(fileId)
                }
                runCatching {
                    context?.contentResolver?.notifyChange(buildDocumentUri(documentId), null)
                }
            }
        }
    }

    private fun buildDocumentUri(documentId: String) =
        android.provider.DocumentsContract.buildDocumentUri(authority(), documentId)

    private fun authority(): String = "${context?.packageName}.edithub"

    /**
     * Resolve the document's reported MIME: use the stored [storedMime] unless
     * it's null/blank/generic, else derive from the filename [name] extension,
     * else fall back to the generic type. Keeps the provider's `getType` in
     * step with the chooser MIME in `AndroidExternalEditor` so the editor app
     * sees the same content type the user picked it for.
     */
    private fun resolveMime(storedMime: String?, name: String): String {
        val nonGeneric = storedMime?.takeIf { it.isNotBlank() && it != DEFAULT_MIME }
        if (nonGeneric != null) return nonGeneric
        val ext = name.substringAfterLast('.', "").lowercase()
        val derived = ext.takeIf { it.isNotEmpty() }
            ?.let { MimeTypeMap.getSingleton().getMimeTypeFromExtension(it) }
        return derived ?: DEFAULT_MIME
    }

    private companion object {
        const val TAG = "ExternalEdit"
        const val DEFAULT_MIME = "application/octet-stream"

        val DEFAULT_ROOT_PROJECTION = arrayOf(
            Root.COLUMN_ROOT_ID,
            Root.COLUMN_FLAGS,
            Root.COLUMN_TITLE,
            Root.COLUMN_DOCUMENT_ID,
        )

        val DEFAULT_DOCUMENT_PROJECTION = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_FLAGS,
            Document.COLUMN_LAST_MODIFIED,
        )
    }
}
