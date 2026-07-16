package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.util.Result as DomainResult
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.upload.data.WorkerMasterKeyProvider
import com.plcoding.foldio.upload.domain.SourceFile
import com.plcoding.foldio.upload.domain.UploadRepository
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIApplicationDidBecomeActiveNotification

/**
 * Drains the App-Group `edit_exchange` of items the `FoldioFileProvider`
 * extension marked DIRTY (ADR-030 Track B). For each DIRTY item it mints a new
 * Foldio version from the edited bytes via the SAME pipeline the QuickLook
 * (Track A) path uses — [UploadRepository.uploadExternalEdit] with the staged
 * `baseVersionId` as the OCC base.
 *
 * Runs on two triggers:
 *  - **App foreground** — `createdAtStart` Koin singleton kicks [drainAll] off
 *    once at launch (mirrors `DownloadRefreshReconciler`).
 *  - **Background** — [IosEditCaptureBGTaskHandler] calls [drainAll] from the
 *    `com.plcoding.foldio.fileProviderCapture` BGProcessingTask.
 *
 * Cleanup is **success-gated**: the exchange dir is wiped only after the new
 * version uploads, so a transient failure (offline / conflict) leaves the edited
 * bytes staged for the next pass instead of losing the user's edit. The master
 * key is read from [WorkerMasterKeyProvider] (ADR-011) so this works whether the
 * trigger is foreground or a background task.
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosEditCaptureReconciler(
    private val exchangeStore: IosEditExchangeStore,
    private val uploadRepository: UploadRepository,
    private val fileRepository: FileRepository,
    private val workerMasterKeyProvider: WorkerMasterKeyProvider,
    private val applicationScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
) {
    init {
        // Drain once at launch …
        applicationScope.launch(dispatchers.io) { drainAll() }
        // … and every time the app returns to the foreground — the primary
        // trigger for "user edited in another app, then came back to Foldio".
        NSNotificationCenter.defaultCenter.addObserverForName(
            name = UIApplicationDidBecomeActiveNotification,
            `object` = null,
            queue = NSOperationQueue.mainQueue,
        ) { _ ->
            applicationScope.launch(dispatchers.io) { drainAll() }
        }
    }

    /** Captures every DIRTY exchange item; safe to call repeatedly. */
    suspend fun drainAll() {
        val dirty = exchangeStore.listDirty()
        if (dirty.isEmpty()) return
        logger.info(tag = TAG, message = "edit-capture: draining ${dirty.size} dirty item(s)")
        dirty.forEach { meta ->
            try {
                drainOne(meta)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                logger.warn(tag = TAG, message = "edit-capture: failed for ${meta.itemId}", throwable = e)
            }
        }
    }

    private suspend fun drainOne(meta: EditExchangeMeta) {
        val item = fileRepository.getCachedItem(meta.fileId)
        if (item?.currentVersionId == null) {
            logger.warn(tag = TAG, message = "edit-capture: item ${meta.fileId} gone — discarding ${meta.itemId}")
            exchangeStore.wipe(meta.itemId)
            return
        }
        val masterKey = workerMasterKeyProvider.unwrapWorkerKey()
        if (masterKey == null) {
            // Not logged in / vault slot empty — leave staged for a later pass.
            logger.info(tag = TAG, message = "edit-capture: master key unavailable — deferring ${meta.itemId}")
            return
        }
        val payload = exchangeStore.readPayload(meta.itemId)
        if (payload == null) {
            logger.warn(tag = TAG, message = "edit-capture: payload missing — discarding ${meta.itemId}")
            exchangeStore.wipe(meta.itemId)
            return
        }

        val source: SourceFile = ExchangePayloadSourceFile(
            bytes = payload,
            displayName = item.name,
            mimeType = item.mimeType ?: DEFAULT_MIME,
        )
        when (
            val r = uploadRepository.uploadExternalEdit(
                source = source,
                parentId = item.parentId,
                baseVersionId = meta.baseVersionId,
                existingFileId = item.id,
                masterKey = masterKey,
            )
        ) {
            is DomainResult.Success -> {
                logger.info(
                    tag = TAG,
                    message = "edit-capture: new version enqueued for ${meta.fileId} (uploadId=${r.data})",
                )
                exchangeStore.wipe(meta.itemId) // success-gated cleanup
            }
            is DomainResult.Failure -> {
                // Keep staged for retry (next foreground / BGTask). No data loss.
                logger.warn(
                    tag = TAG,
                    message = "edit-capture: upload failed for ${meta.fileId} (${r.error}) — keeping staged",
                )
            }
        }
    }

    private companion object {
        const val TAG = "EditCapture"
        const val DEFAULT_MIME = "application/octet-stream"
    }
}

/** In-memory [SourceFile] over the edited bytes pulled from the App Group. */
private class ExchangePayloadSourceFile(
    private val bytes: ByteArray,
    override val displayName: String,
    override val mimeType: String,
) : SourceFile {
    override val length: Long = bytes.size.toLong()

    override suspend fun readChunk(offset: Long, length: Int): ByteArray {
        if (offset >= bytes.size) return ByteArray(0)
        val start = offset.toInt()
        val end = minOf(start + length, bytes.size)
        return bytes.copyOfRange(start, end)
    }

    override fun close() = Unit
}
