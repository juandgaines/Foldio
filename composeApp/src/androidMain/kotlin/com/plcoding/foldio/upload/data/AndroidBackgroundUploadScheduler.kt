package com.plcoding.foldio.upload.data

import com.plcoding.foldio.upload.domain.UploadProgressObserver

import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * WorkManager-backed Android implementation of [BackgroundUploadScheduler].
 *
 * Each upload is enqueued as a unique [androidx.work.OneTimeWorkRequest]
 * keyed on `uploadId` with [ExistingWorkPolicy.KEEP] — re-enqueueing the same
 * upload (e.g. after a transient ViewModel re-binding) is a safe no-op.
 *
 * The Worker is tagged `"upload"` so logout can call [cancelAllUploads]
 * before clearing the worker master key slot (ADR-011).
 */
internal class AndroidBackgroundUploadScheduler(
    private val context: Context,
    private val dispatchers: DispatcherProvider,
) : BackgroundUploadScheduler {

    private val workManager: WorkManager
        get() = WorkManager.getInstance(context)

    override suspend fun enqueueUpload(uploadId: String) = withContext(dispatchers.io) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresStorageNotLow(true)
            .build()

        val request = OneTimeWorkRequestBuilder<UploadWorker>()
            .setInputData(workDataOf(UploadWorker.KEY_UPLOAD_ID to uploadId))
            .addTag(UploadWorker.TAG)
            // Per-upload tag, prefix-namespaced so UploadProgressObserver
            // can recover the uploadId from WorkInfo.tags deterministically.
            // inputData is not exposed on WorkInfo, and the unique-work-name
            // lookup requires knowing the id up front (wrong shape for a
            // "watch all uploads" flow). The bare-uuid variant used in
            // R5.2c–R5.2d was non-deterministic because WorkManager
            // auto-adds the Worker class FQN as a sibling tag — see
            // [UploadWorker.UPLOAD_ID_TAG_PREFIX] for the full story.
            .addTag("${UploadWorker.UPLOAD_ID_TAG_PREFIX}$uploadId")
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_INITIAL_SECONDS, TimeUnit.SECONDS)
            .build()

        workManager.enqueueUniqueWork(
            uploadId,
            ExistingWorkPolicy.KEEP,
            request,
        ).result.get()
        Unit
    }

    override suspend fun cancelUpload(uploadId: String) = withContext(dispatchers.io) {
        workManager.cancelUniqueWork(uploadId).result.get()
        Unit
    }

    override suspend fun cancelAllUploads() = withContext(dispatchers.io) {
        workManager.cancelAllWorkByTag(UploadWorker.TAG).result.get()
        workManager.cancelAllWorkByTag(ExternalEditUploadWorker.WORKER_TAG).result.get()
        Unit
    }

    /**
     * Edit save-back (#10): enqueues [ExternalEditUploadWorker] keyed on
     * [existingFileId] with [ExistingWorkPolicy.KEEP] so a double-close on the
     * same document doesn't fire two encrypt passes against the same temp.
     *
     * Network constraint matches the regular [UploadWorker] so the Worker
     * doesn't wake offline and immediately retry.
     */
    override suspend fun enqueueExternalEditUpload(
        existingFileId: String,
        tempFilePath: String,
        baseVersionId: String,
    ) = withContext(dispatchers.io) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresStorageNotLow(true)
            .build()

        val request = OneTimeWorkRequestBuilder<ExternalEditUploadWorker>()
            .setInputData(
                workDataOf(
                    ExternalEditUploadWorker.KEY_DOC_ID to existingFileId,
                    ExternalEditUploadWorker.KEY_TEMP_FILE_PATH to tempFilePath,
                    ExternalEditUploadWorker.KEY_BASE_VERSION_ID to baseVersionId,
                )
            )
            .addTag(ExternalEditUploadWorker.WORKER_TAG)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_INITIAL_SECONDS, TimeUnit.SECONDS)
            .build()

        // Unique-work name prefixed so it can't collide with a regular upload
        // Worker keyed on a server-issued uploadId for the same file — the
        // two namespaces stay disjoint.
        workManager.enqueueUniqueWork(
            "$EXTERNAL_EDIT_WORK_PREFIX$existingFileId",
            ExistingWorkPolicy.KEEP,
            request,
        ).result.get()
        Unit
    }

    companion object {
        private const val BACKOFF_INITIAL_SECONDS = 30L
        private const val EXTERNAL_EDIT_WORK_PREFIX = "externalEdit:"
    }
}
