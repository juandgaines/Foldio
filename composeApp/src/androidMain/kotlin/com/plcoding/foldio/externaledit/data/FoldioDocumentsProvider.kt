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
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.coroutines.runBlocking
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
 * The SAF callbacks are synchronous; the suspend coordinator work is bridged
 * with `runBlocking` (Storage Access Framework calls the provider on a binder
 * thread, never the main thread).
 */
internal class FoldioDocumentsProvider : DocumentsProvider(), KoinComponent {

    private val coordinator: ExternalEditCoordinator by inject()
    private val logger: FoldioLogger by inject()

    // Dedicated thread for the close-listener so the version-mint work never
    // runs on a binder thread holding the editor's file descriptor.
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
        val item = runBlocking { coordinator.cachedItem(documentId) }
        if (item == null) {
            logger.warn(tag = TAG, message = "queryDocument: no cached item for $documentId")
            return cursor
        }
        cursor.newRow()
            .add(Document.COLUMN_DOCUMENT_ID, item.id)
            .add(Document.COLUMN_DISPLAY_NAME, item.name)
            // Report a real MIME so the opening app interprets the bytes
            // correctly — derive from the filename extension when the stored
            // type is missing/generic (matches AndroidExternalEditor's chooser
            // MIME so the chosen app and the provider agree).
            .add(Document.COLUMN_MIME_TYPE, resolveMime(item.mimeType, item.name))
            .add(Document.COLUMN_SIZE, item.sizeBytes ?: 0L)
            // FLAG_SUPPORTS_WRITE is what lets the editor open the document R/W
            // and is the signal we capture the edit on CLOSE.
            .add(Document.COLUMN_FLAGS, Document.FLAG_SUPPORTS_WRITE)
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
        logger.info(
            tag = TAG,
            message = "openDocument docId=$documentId mode='$mode' writable=$writable " +
                "(editor requested ${if (writable) "READ-WRITE → may mint a version" else "READ-ONLY → no version"})",
        )

        val temp = runBlocking { coordinator.decryptToTemp(documentId) }
            ?: throw java.io.FileNotFoundException("cannot open $documentId for edit")

        val pfdMode = ParcelFileDescriptor.parseMode(mode)

        return ParcelFileDescriptor.open(temp, pfdMode, callbackHandler) { error ->
            // Diagnostic: did the editor write anything back? tempSizeOnClose vs
            // the decrypted size tells us whether the editor saved to OUR URI
            // (changed) or to a copy elsewhere / read-only (unchanged).
            logger.info(
                tag = TAG,
                message = "openDocument CLOSE docId=$documentId writable=$writable " +
                    "error=${error != null} tempSizeOnClose=${temp.length()}",
            )
            // CLOSE listener. Read-only opens and close-with-error write NO
            // version — just wipe the temp + drop the lock. A clean close in
            // write mode mints the next version.
            if (!writable || error != null) {
                if (error != null) {
                    logger.warn(tag = TAG, message = "openDocument close-with-error for $documentId — no version")
                }
                coordinator.discard(documentId)
            } else {
                runBlocking { coordinator.captureNewVersion(documentId) }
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
     * step with the chooser MIME in `AndroidExternalEditor`.
     */
    private fun resolveMime(storedMime: String?, name: String): String {
        storedMime?.takeIf { it.isNotBlank() && it != DEFAULT_MIME }?.let { return it }
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext.takeIf { it.isNotEmpty() }
            ?.let { MimeTypeMap.getSingleton().getMimeTypeFromExtension(it) }
            ?: DEFAULT_MIME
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
