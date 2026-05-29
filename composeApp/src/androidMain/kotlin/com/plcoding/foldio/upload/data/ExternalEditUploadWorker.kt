package com.plcoding.foldio.upload.data

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.util.Result as DomainResult
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.externaledit.data.EditTempStore
import com.plcoding.foldio.externaledit.data.FileSourceFile
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.upload.domain.UploadError
import com.plcoding.foldio.upload.domain.UploadRepository
import kotlinx.coroutines.CancellationException
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.io.File

/**
 * Edit save-back Worker (#10): runs the encrypt+initiate pass for an external
 * editor's new version OFF the SAF callback thread.
 *
 * The previous design ran [UploadRepository.upload] inline inside
 * `ExternalEditCoordinator.captureNewVersion`, which posted the call on
 * `applicationScope.launch(dispatchers.io)` — that scope dies with the host
 * process. If the user backgrounds the app mid-encryption, the upload never
 * reaches `/uploads/initiate` and the `pending_uploads` row never materialises,
 * so the upload is invisible to the Sync feed (which projects
 * `pending_uploads ⨝ work-state`).
 *
 * Moving the encrypt pass into a Worker means:
 *  - The pipeline survives the SAF host process dying.
 *  - As soon as initiate lands, the row appears in the Sync feed.
 *  - The follow-on chunk PUT loop runs in the regular [UploadWorker] enqueued
 *    by [UploadRepository.uploadExternalEdit] (so we reuse all the existing
 *    progress / retry / OCC / terminal-error wiring).
 *
 * ## Master key
 *
 * Reads from [WorkerMasterKeyProvider] (ADR-011). The Worker never touches
 * `MasterKeyVault` — the foreground vault is empty after process death, which
 * is precisely when the Worker is most likely to run.
 *
 * ## Temp file lifecycle
 *
 * The Worker OWNS the wipe: the caller MUST NOT wipe the temp before
 * enqueueing. The wipe runs in `finally` regardless of upload outcome — leaving
 * decrypted plaintext on disk after the editing session is the worse failure
 * mode than a failed upload (which can be retried by re-editing).
 *
 * ## OCC base
 *
 * The open-time versionId pinned by `ExternalEditCoordinator.pinnedVersionIds`
 * is read at edit-close (still in-process) and passed through WorkData as
 * `KEY_BASE_VERSION_ID`. Persisting it on the temp file would also work but
 * adds disk I/O for a value that's already known at enqueue time.
 */
internal class ExternalEditUploadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params), KoinComponent {

    private val workerMasterKeyProvider: WorkerMasterKeyProvider by inject()
    private val uploadRepository: UploadRepository by inject()
    private val fileRepository: FileRepository by inject()
    private val editTempStore: EditTempStore by inject()
    private val dispatchers: DispatcherProvider by inject()
    private val logger: FoldioLogger by inject()

    override suspend fun doWork(): Result {
        val docId = inputData.getString(KEY_DOC_ID)?.takeIf { it.isNotBlank() }
            ?: return Result.failure()
        val tempFilePath = inputData.getString(KEY_TEMP_FILE_PATH)?.takeIf { it.isNotBlank() }
            ?: return Result.failure()
        val baseVersionId = inputData.getString(KEY_BASE_VERSION_ID)?.takeIf { it.isNotBlank() }
            ?: return Result.failure()

        val tempFile = File(tempFilePath)
        try {
            if (!tempFile.exists()) {
                logger.warn(
                    tag = TAG,
                    message = "edit save-back: temp gone for $docId at start of Worker",
                )
                return Result.failure()
            }

            val item = fileRepository.getCachedItem(docId)
            if (item?.currentVersionId == null) {
                logger.warn(
                    tag = TAG,
                    message = "edit save-back: item $docId vanished, discarding edit",
                )
                return Result.failure()
            }

            val masterKey = workerMasterKeyProvider.unwrapWorkerKey()
            if (masterKey == null) {
                logger.warn(
                    tag = TAG,
                    message = "edit save-back: master key slot empty for $docId — terminal",
                )
                return Result.failure()
            }

            val source = FileSourceFile(
                file = tempFile,
                displayName = item.name,
                mimeType = item.mimeType ?: DEFAULT_MIME,
                dispatchers = dispatchers,
            )
            try {
                when (
                    val r = uploadRepository.uploadExternalEdit(
                        source = source,
                        parentId = item.parentId,
                        baseVersionId = baseVersionId,
                        existingFileId = item.id,
                        masterKey = masterKey,
                    )
                ) {
                    is DomainResult.Success -> {
                        logger.info(
                            tag = TAG,
                            message = "edit save-back: enqueued new version for $docId (uploadId=${r.data})",
                        )
                        return Result.success()
                    }
                    is DomainResult.Failure -> {
                        when (r.error) {
                            // Transient — let WorkManager back off and retry. The
                            // temp file is wiped in `finally` regardless, which
                            // means a retry can't re-encrypt the same plaintext.
                            // That's intentional: leaving plaintext on disk past
                            // the editing session is a worse failure mode than a
                            // missed retry. The user can re-edit if needed.
                            is UploadError.Network ->
                                logger.warn(
                                    tag = TAG,
                                    message = "edit save-back: network failure for $docId — wiping temp; user can re-edit",
                                )
                            else ->
                                logger.warn(
                                    tag = TAG,
                                    message = "edit save-back: terminal failure for $docId (${r.error})",
                                )
                        }
                        return Result.failure()
                    }
                }
            } finally {
                source.close()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warn(
                tag = TAG,
                message = "edit save-back: unexpected failure for $docId",
                throwable = e,
            )
            return Result.failure()
        } finally {
            // Worker OWNS the wipe. Runs even on early-return / exception paths
            // so plaintext never lingers past the editing session.
            editTempStore.wipe(tempFile)
        }
    }

    companion object {
        internal const val KEY_DOC_ID = "docId"
        internal const val KEY_TEMP_FILE_PATH = "tempFilePath"
        internal const val KEY_BASE_VERSION_ID = "baseVersionId"
        internal const val TAG = "ExternalEditUpload"
        internal const val WORKER_TAG = "externalEditUpload"

        private const val DEFAULT_MIME = "application/octet-stream"
    }
}
