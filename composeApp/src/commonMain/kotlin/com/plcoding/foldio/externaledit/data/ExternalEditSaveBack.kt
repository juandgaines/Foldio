package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.upload.domain.SourceFile
import com.plcoding.foldio.upload.domain.UploadError
import com.plcoding.foldio.upload.domain.UploadRepository

/** What the save-back Worker does with the edit temp after one attempt. */
internal sealed interface SaveBackOutcome {
    /** True when the plaintext temp (and its key row) must survive this attempt. */
    val keepsTemp: Boolean

    /**
     * True when the Worker must return `Result.retry()`. Every temp-keeping outcome retries:
     * the work must stay unfinished so `tryServeUnsyncedOfflineEdit` re-serves the temp and
     * the orphan sweep preserves it (ADR-026 §6).
     */
    val retries: Boolean get() = keepsTemp

    data class Enqueued(val uploadId: String) : SaveBackOutcome {
        override val keepsTemp = false
    }

    /** No openable key: keep the temp and retry so the next edit-open re-serves it with a fresh key (ADR-038). */
    data object KeyUnavailable : SaveBackOutcome {
        override val keepsTemp = true
    }

    /** Network failure: keep the temp for a WorkManager retry (ADR-026 §6). */
    data object Transient : SaveBackOutcome {
        override val keepsTemp = true
    }

    data class Terminal(val error: UploadError) : SaveBackOutcome {
        override val keepsTemp = false
    }
}

/**
 * Encrypt + initiate step of the external-edit save-back (ADR-038 §4): opens the session's
 * `localDek` and uploads under it, so the background path never touches the master key.
 */
internal class ExternalEditSaveBack(
    private val keyStore: ExternalEditKeyStore,
    private val uploadRepository: UploadRepository,
) {

    suspend fun upload(
        docId: String,
        source: SourceFile,
        parentId: String?,
        baseVersionId: String,
        existingFileId: String,
    ): SaveBackOutcome {
        val key = keyStore.open(docId) ?: return SaveBackOutcome.KeyUnavailable
        try {
            val result = uploadRepository.uploadExternalEdit(
                source = source,
                parentId = parentId,
                baseVersionId = baseVersionId,
                existingFileId = existingFileId,
                dek = key.dek,
                wrappedDek = key.wrappedDek,
            )
            return when (result) {
                is Result.Success -> SaveBackOutcome.Enqueued(result.data)
                is Result.Failure -> when (result.error) {
                    is UploadError.Network -> SaveBackOutcome.Transient
                    else -> SaveBackOutcome.Terminal(result.error)
                }
            }
        } finally {
            key.dek.fill(0)
        }
    }

    /** Drops [docId]'s key; pair with every wipe of its edit temp. */
    suspend fun discardKey(docId: String) = keyStore.delete(docId)
}
