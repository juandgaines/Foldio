package com.plcoding.foldio.upload.data

import com.plcoding.foldio.core.domain.session.SessionCleanupParticipant
import com.plcoding.foldio.upload.domain.UploadRepository

/** Cancels in-flight upload Workers when the session is cleared. */
internal class UploadSessionCleanup(
    private val uploadRepository: UploadRepository,
) : SessionCleanupParticipant {
    override suspend fun onSessionCleared() = uploadRepository.cancelAllUploads()
}
