package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.downloads.data.FileContentResolver
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.upload.domain.UploadRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Holds the domain dependencies the [FoldioDocumentsProvider] needs and owns the
 * decrypt-out / encrypt-back-in logic (ADR-020). Bound as a Koin `single` in
 * `platformModule.android` and resolved from the global Koin context by the
 * OS-instantiated provider (a [android.provider.DocumentsProvider] cannot use
 * constructor injection).
 *
 * Crypto runs off the main thread; plaintext is never logged. A
 * **per-document lock** serialises concurrent edits of the same entry so two
 * editors can't race the same temp / mint two versions off the same base.
 */
internal class ExternalEditCoordinator(
    private val fileRepository: FileRepository,
    private val fileContentResolver: FileContentResolver,
    private val uploadRepository: UploadRepository,
    private val editTempStore: EditTempStore,
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
) {

    private val docLocks = ConcurrentHashMap<String, Mutex>()

    private fun lockFor(docId: String): Mutex =
        docLocks.getOrPut(docId) { Mutex() }

    /** Cache-only metadata lookup for the provider's query* methods. No decryption. */
    suspend fun cachedItem(docId: String): Item? = fileRepository.getCachedItem(docId)

    /**
     * Decrypts [docId]'s current version to its app-private no-backup edit temp
     * and returns the [File]. Held under the per-document lock for the whole
     * decrypt so a second open can't observe a half-written temp. The lock is
     * released when this returns — the file handle's lifetime is owned by the
     * caller's [ParcelFileDescriptor]; re-locking on CLOSE serialises the
     * version mint.
     *
     * @return the decrypted temp file, or `null` if the item is missing from the
     *   cache or decryption/fetch failed (provider then reports the open as
     *   failed — no version is written).
     */
    suspend fun decryptToTemp(docId: String): File? = lockFor(docId).withLock {
        val item = fileRepository.getCachedItem(docId)
        if (item == null) {
            logger.warn(tag = TAG, message = "edit open: no cached item for $docId")
            return null
        }
        val versionId = item.currentVersionId
        if (versionId == null) {
            logger.warn(tag = TAG, message = "edit open: item $docId has no currentVersionId")
            return null
        }
        val plaintextSize = item.sizeBytes ?: 0L

        val plaintext = when (val r = fileContentResolver.loadPlaintext(docId, versionId, plaintextSize)) {
            is Result.Success -> r.data
            is Result.Failure -> {
                logger.warn(tag = TAG, message = "edit open: decrypt/fetch failed for $docId (${r.error})")
                return null
            }
        }

        val temp = editTempStore.tempFileFor(docId)
        try {
            withContext(dispatchers.io) {
                temp.parentFile?.mkdirs()
                temp.outputStream().use { it.write(plaintext) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(tag = TAG, message = "edit open: writing edit temp failed for $docId", throwable = e)
            editTempStore.wipe(temp)
            return null
        }
        temp
    }

    /**
     * CLOSE handler (write mode, no error): read the modified temp and mint the
     * next version of [docId] via the existing upload pipeline
     * (`upload(baseVersionId = currentVersionId)` — ADR-020), then securely wipe
     * the temp regardless of outcome. Serialised under the per-document lock.
     *
     * The temp is ALWAYS wiped here even on upload failure — leaving decrypted
     * plaintext on disk after the editing session is the worse outcome; a failed
     * upload can be retried by re-editing.
     */
    suspend fun captureNewVersion(docId: String) {
        lockFor(docId).withLock {
            val temp = editTempStore.tempFileFor(docId)
            if (!temp.exists()) {
                logger.warn(tag = TAG, message = "edit close: temp gone for $docId, no version written")
                return
            }
            try {
                val item = fileRepository.getCachedItem(docId)
                if (item?.currentVersionId == null) {
                    logger.warn(tag = TAG, message = "edit close: item $docId vanished, discarding edit")
                    return
                }
                val source = FileSourceFile(
                    file = temp,
                    displayName = item.name,
                    mimeType = item.mimeType ?: DEFAULT_MIME,
                    dispatchers = dispatchers,
                )
                try {
                    when (
                        val r = uploadRepository.upload(
                            source = source,
                            parentId = item.parentId,
                            baseVersionId = item.currentVersionId,
                        )
                    ) {
                        is Result.Success ->
                            logger.info(tag = TAG, message = "edit close: new version enqueued for $docId")
                        is Result.Failure ->
                            logger.warn(tag = TAG, message = "edit close: new-version upload failed for $docId (${r.error})")
                    }
                } finally {
                    source.close()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.warn(tag = TAG, message = "edit close: capture failed for $docId", throwable = e)
            } finally {
                editTempStore.wipe(temp)
                docLocks.remove(docId)
            }
        }
    }

    /** Read-only / error CLOSE: no version, just wipe + drop the lock. */
    fun discard(docId: String) {
        editTempStore.wipe(editTempStore.tempFileFor(docId))
        docLocks.remove(docId)
    }

    private companion object {
        const val DEFAULT_MIME = "application/octet-stream"
        const val TAG = "ExternalEdit"
    }
}
