package com.plcoding.foldio.upload.data

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.externaledit.data.EditTempStore
import com.plcoding.foldio.externaledit.data.ExternalEditSaveBack
import com.plcoding.foldio.externaledit.data.FileSourceFile
import com.plcoding.foldio.externaledit.data.SaveBackOutcome
import com.plcoding.foldio.filemanagement.domain.FileRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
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
 *    by [com.plcoding.foldio.upload.domain.UploadRepository.uploadExternalEdit] (so we reuse all the existing
 *    progress / retry / OCC / terminal-error wiring).
 *
 * ## Key (ADR-038 §4)
 *
 * Encrypts under the session DEK prepared at edit-open and stored as an
 * `external_edit_keys` row ([ExternalEditSaveBack] opens its `localDek`). The
 * Worker never touches the master key or `MasterKeyVault`, so the same path
 * runs whether or not the app process (and its vault) survived.
 *
 * ## Temp file lifecycle (ADR-026 §6 — offline-edit conflict trigger)
 *
 * The Worker OWNS the wipe but PRESERVES the plaintext temp across transient
 * network failures so a `WorkManager`-driven retry can re-encrypt + re-issue
 * `/uploads/initiate`. This is the load-bearing invariant for the offline-
 * edit conflict-trigger path (X-1): the user edits offline, the Worker fires,
 * the network call fails with `UnknownHostException`, but the temp survives
 * → on reconnect the retry resolves to either a clean upload OR a 409 →
 * conflict row, never to "your edit is gone".
 *
 * Wipe rules ([SaveBackOutcome.keepsTemp]):
 *  - **Success / terminal failure / cancellation / unexpected throw** → wipe
 *    the temp AND delete its key row. The edit is either applied server-side
 *    OR the failure is non-recoverable (item vanished, terminal upload error)
 *    so further retries are pointless.
 *  - **Transient network failure** → KEEP the temp + return `Result.retry()`.
 *    `WorkManager` will back off + retry on the next network availability
 *    transition. The temp lives in the app-private no-backup edit-temp dir;
 *    storage-pressure reclaim is the only way it disappears between retries.
 *  - **No openable key** (save-back queued before the upgrade, or the key died
 *    at logout) → KEEP the temp + return `Result.retry()`, never `failure()`:
 *    the work must stay unfinished, because both `tryServeUnsyncedOfflineEdit`
 *    (re-serve on the next edit-open, which prepares a fresh key) and
 *    `EditTempStore.sweepOrphans` only preserve a temp whose save-back is still
 *    pending. A FAILED work would let the next open decrypt over the edit.
 *
 * Pre-ADR-026 the Worker wiped on every exit ("user can re-edit") which
 * destroyed offline edits — the original conflict-trigger device test
 * surfaced this exactly: airplane-mode + Edit + save resulted in
 * "edit save-back: network failure — wiping temp" and the conflict path
 * could never be reached. See ADR-026 §6 + issue #199 for the full story.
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

    private val saveBack: ExternalEditSaveBack by inject()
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
        // Wipe gate (ADR-026 §6): default is "wipe on Worker exit". Only an
        // outcome that keeps the temp for a retry ([SaveBackOutcome.keepsTemp])
        // clears it, so a future early return can't accidentally suppress the wipe.
        var shouldWipeTemp = true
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

            val source = FileSourceFile(
                file = tempFile,
                displayName = item.name,
                mimeType = item.mimeType ?: DEFAULT_MIME,
                dispatchers = dispatchers,
            )
            val outcome = try {
                saveBack.upload(
                    docId = docId,
                    source = source,
                    parentId = item.parentId,
                    baseVersionId = baseVersionId,
                    existingFileId = item.id,
                )
            } finally {
                source.close()
            }
            shouldWipeTemp = !outcome.keepsTemp
            when (outcome) {
                is SaveBackOutcome.Enqueued -> {
                    logger.info(
                        tag = TAG,
                        message = "edit save-back: enqueued new version for $docId (uploadId=${outcome.uploadId})",
                    )
                }
                // Transient — KEEP the plaintext temp + let WorkManager back
                // off and retry. This is the load-bearing offline-edit
                // invariant per ADR-026 §6: airplane-mode + Edit + save MUST
                // produce a Queued upload that survives the offline window,
                // NOT "your edit is wiped". On reconnect WorkManager re-fires
                // this Worker and the retry either succeeds OR hits a 409 →
                // conflict surfaces correctly.
                //
                // The constraint at enqueue time (NetworkType.CONNECTED in
                // AndroidBackgroundUploadScheduler) is the FIRST line of
                // defense — but WorkManager 2.10's NetworkRequestConstraint
                // sometimes reports a usable network (captive portal, stale
                // validation) when `/uploads/initiate` still hits
                // UnknownHostException. This retry is the SECOND line.
                SaveBackOutcome.Transient -> {
                    logger.warn(
                        tag = TAG,
                        message = "edit save-back: transient network failure for $docId — " +
                            "preserving temp + scheduling retry (ADR-026 §6)",
                    )
                }
                // Retries (see [SaveBackOutcome.retries]): a FAILED work would let
                // the next open re-decrypt over the temp and the boot sweep reap it.
                SaveBackOutcome.KeyUnavailable -> {
                    logger.warn(
                        tag = TAG,
                        message = "edit save-back: no save-back key for $docId — " +
                            "preserving temp until the next edit-open prepares one (ADR-038)",
                    )
                }
                is SaveBackOutcome.Terminal -> {
                    logger.warn(
                        tag = TAG,
                        message = "edit save-back: terminal failure for $docId (${outcome.error})",
                    )
                }
            }
            return when {
                outcome is SaveBackOutcome.Enqueued -> Result.success()
                outcome.retries -> Result.retry()
                else -> Result.failure()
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
            // Worker OWNS the wipe (temp + key row) on every exit EXCEPT the
            // retry outcomes that cleared the gate. Plaintext never lingers past
            // a successful save-back OR a terminal failure.
            if (shouldWipeTemp) {
                editTempStore.wipe(tempFile)
                withContext(NonCancellable) { saveBack.discardKey(docId) }
            }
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
